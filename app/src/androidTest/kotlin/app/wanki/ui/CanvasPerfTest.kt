package app.wanki.ui

import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.test.platform.app.InstrumentationRegistry
import app.wanki.ui.theme.WankiTheme
import app.wanki.data.PageEntity
import app.wanki.data.PageMode
import app.wanki.data.PageTemplate
import app.wanki.graph
import app.wanki.ink.InkBrush
import app.wanki.ink.InkPoint
import app.wanki.ink.InkStroke
import app.wanki.ink.InkTool
import app.wanki.input.EraserMode
import app.wanki.input.InkTiles
import app.wanki.input.OpenTrace
import app.wanki.ui.common.LocalUndo
import app.wanki.ui.common.Undo
import app.wanki.ui.common.rememberUiScope
import app.wanki.ui.notebooks.NotebookScreen
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Speed of a page with 3000 strokes ([PerfInk.page]), opened in the real notebook screen (the feed, unless a test asks
 * for one page at a time), and of scrolling a feed of written pages.
 * Every number goes to logcat tag `WankiPerf`. Thresholds are the stage П3 targets for wanki-phone.
 */
class CanvasPerfTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val repo get() = instrumentation.targetContext.graph.repository

    private lateinit var page: PageEntity

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun log(msg: String) = Log.i(TAG, msg)

    /** A notebook whose first page holds [PerfInk.page]; returns the notebook id. */
    private fun seed(name: String, strokes: Int = STROKES, mode: PageMode = PageMode.FEED): String = runBlocking {
        val nb = repo.createNotebook("$name ${System.nanoTime()}", PageTemplate.LINED, "ja", pageMode = mode)
        page = repo.pages(nb.id).first()
        if (strokes > 0) repo.saveInk(page, PerfInk.page(strokes))
        page = repo.pages(nb.id).first()
        nb.id
    }

    /** A notebook whose entry has [count] pages, [strokes] strokes on each of those in [written]; [page] is the one at [openAt]. */
    private fun seedEntry(name: String, count: Int, strokes: Int, written: IntRange, openAt: Int = 0): String = runBlocking {
        val nb = repo.createNotebook("$name ${System.nanoTime()}", PageTemplate.LINED, "ja")
        repeat(count - 1) { repo.addPage(nb) }
        repo.pages(nb.id).forEachIndexed { i, p -> if (i in written) repo.saveInk(p, PerfInk.page(strokes, seed = i + 1)) }
        page = repo.pages(nb.id)[openAt]
        nb.id
    }

    private fun open(notebookId: String, pageId: String? = null) {
        rule.setContent {
            WankiTheme {
                val host = remember { SnackbarHostState() }
                val scope = rememberUiScope()
                val undo = remember { Undo(repo, host, scope) }
                CompositionLocalProvider(LocalUndo provides undo) {
                    NotebookScreen(notebookId, pageId, onBack = {}, onGrid = {})
                }
            }
        }
    }

    /** The tiles of the page with the seeded ink, once it is loaded. */
    private fun loadedTiles(strokes: Int): InkTiles? = InkTiles.live().firstOrNull { it.layer.strokes.size == strokes && it.allVisibleReady }

    /**
     * Waits (polling the main thread, without Compose idling, so the open time is not padded) until a page canvas is
     * composed and has registered its tiles. On wanki-phone the first frame of a fresh test activity sometimes stalls
     * for ~30 s (logcat: «Sync transaction timed out waiting for commit callback», then one 30 300 ms frame, no app
     * work in between), which is what the old «visible tiles not ready» with an empty tile list was: a setup delay, not
     * a stuck tile. Its own timeout says what was on screen instead.
     */
    private fun awaitCanvas(timeoutMs: Long = 60_000) {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (onMain { InkTiles.live().isNotEmpty() }) return
            SystemClock.sleep(2)
        }
        val screen = runCatching { rule.onRoot(useUnmergedTree = true).printToString() }.getOrElse { "no screen: $it" }
        throw AssertionError("page canvas not composed within $timeoutMs ms\n$screen")
    }

    /** Waits (polling the main thread) until the loaded page shows every visible tile from its bitmap. */
    private fun awaitAllVisibleReady(timeoutMs: Long = 20_000, strokes: Int = STROKES): InkTiles {
        awaitCanvas()
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            onMain { loadedTiles(strokes) }?.let { return it }
            SystemClock.sleep(2)
        }
        val state = onMain { InkTiles.live().joinToString("\n") { "${it.layer.strokes.size} strokes: ${it.describe()}" } }
        Log.e(TAG, "visible tiles not ready within $timeoutMs ms\n$state")
        throw AssertionError("visible tiles not ready within $timeoutMs ms\n$state")
    }

    /** In the feed. */
    @Test
    fun openPageShowsInkQuickly() = openTraced("feed", seed("Perf open"))

    /** One page at a time: the same limit, the number to compare the feed's with. */
    @Test
    fun openSinglePageShowsInkQuickly() = openTraced("single", seed("Perf open single", mode = PageMode.SINGLE))

    /** The feed of a long entry, opened at a page in the middle: no slower than a notebook of one page. */
    @Test
    fun openInLongEntryShowsInkQuickly() {
        val nb = seedEntry("Perf open long", 100, STROKES, 48..52, openAt = 50)
        openTraced("feed of 100 pages", nb, page.id)
        // the entry's other pages are not in memory: the canvas of the opening page and at most its neighbours'
        SystemClock.sleep(2000)
        val live = onMain { InkTiles.live().size }
        log("open (feed of 100 pages): $live page canvases")
        assertTrue("$live page canvases", live <= 5)
    }

    private fun openTraced(what: String, nb: String, pageId: String? = null) {
        OpenTrace.enabled = true
        OpenTrace.begin()
        val start = SystemClock.uptimeMillis()
        try {
            openAndMeasure(what, nb, pageId, start)
        } finally {
            OpenTrace.enabled = false
        }
    }

    private fun openAndMeasure(what: String, nb: String, pageId: String?, start: Long) {
        open(nb, pageId)
        OpenTrace.mark("setContent returned (harness)")
        // the timeline of an open: canvas composed, strokes loaded into its layer, every visible tile ready
        val composed = run { awaitCanvas(); SystemClock.uptimeMillis() - start }
        var loaded = -1L
        val end = start + 30_000
        while (loaded < 0 && SystemClock.uptimeMillis() < end) {
            if (onMain { InkTiles.live().any { it.layer.strokes.size == STROKES } }) loaded = SystemClock.uptimeMillis() - start
            else SystemClock.sleep(2)
        }
        awaitAllVisibleReady()
        val ms = SystemClock.uptimeMillis() - start
        log("open ($what): all visible ink ready in $ms ms (canvas composed $composed ms, strokes loaded $loaded ms)")
        assertTrue("page open ($what) took $ms ms", ms <= 1500)
    }

    /**
     * Panning one page: the app's own work per frame (input + animation + layout/measure + draw + sync, from FrameMetrics)
     * has p90 ≤ 20 ms and max ≤ 100 ms. The whole-frame times are logged next to the empty-page reference.
     * On wanki-phone the software GPU (swiftshader) dominates whole frames even without ink (Ruling 5), so the
     * whole-frame thresholds (p90 ≤ 20 ms, max ≤ 100 ms) apply on a device with a real GPU.
     */
    @Test
    fun panFramesStayFast() {
        val pan = pan(STROKES)
        assertTrue("pan app work p90 ${pan.appP90} ms", pan.appP90 <= 20.0)
        assertTrue("pan app work max ${pan.appMax} ms", pan.appMax <= 100.0)
    }

    /**
     * Reference without a threshold: the same pan over an empty page, i.e. what a frame of this screen costs
     * without any ink (on wanki-phone mostly the software GPU). Compare with [panFramesStayFast].
     */
    @Test
    fun panEmptyPageReference() {
        pan(0)
    }

    /**
     * Scrolling the feed over several written pages, so pages load, render and unload on the way: the same limits as
     * panning one page. Afterwards only the pages around the view are in memory.
     */
    @Test
    fun feedScrollFramesStayFast() {
        open(seedEntry("Perf feed", 12, FEED_STROKES, 0 until 12))
        val tiles = awaitAllVisibleReady(strokes = FEED_STROKES)
        SystemClock.sleep(1500) // the neighbours
        val vp = onMain { tiles.viewport!! }
        val most = java.util.concurrent.atomic.AtomicInteger()
        val scroll = measureFrames("feed scroll ($FEED_STROKES strokes a page)", FEED_FRAMES) {
            vp.transform(0f, -24f, 1f, 0f, 0f)
            most.set(maxOf(most.get(), InkTiles.live().size))
        }
        log("feed scroll: at most ${most.get()} page canvases")
        assertTrue("feed scroll app work p90 ${scroll.appP90} ms", scroll.appP90 <= 20.0)
        assertTrue("feed scroll app work max ${scroll.appMax} ms", scroll.appMax <= 100.0)
        assertTrue("${most.get()} page canvases", most.get() <= 8)
    }

    /** Reference without a threshold: the same scroll over empty pages. */
    @Test
    fun feedScrollEmptyReference() {
        open(seedEntry("Perf feed empty", 12, 0, IntRange.EMPTY))
        val tiles = awaitAllVisibleReady(strokes = 0)
        SystemClock.sleep(1500)
        val vp = onMain { tiles.viewport!! }
        measureFrames("feed scroll (empty pages)", FEED_FRAMES) { vp.transform(0f, -24f, 1f, 0f, 0f) }
    }

    private class Pan(val appP90: Double, val appMax: Double)

    /** Pans [FRAMES] frames over a page (shown alone) with [strokes] strokes; logs whole-frame and app-work times. */
    private fun pan(strokes: Int): Pan {
        open(seed("Perf pan", strokes, PageMode.SINGLE))
        val tiles = awaitAllVisibleReady(strokes = strokes)
        val vp = onMain { tiles.viewport!! }
        // zoomed a little so 120 × 12 px of panning stays on the page (level 0, like the fitted page)
        onMain { vp.restore(1.4f, vp.offsetX, 600f) }
        awaitAllVisibleReady(strokes = strokes)
        SystemClock.sleep(1500) // margin tiles
        return measureFrames("pan ($strokes strokes)", FRAMES) { vp.transform(0f, -12f, 1f, 0f, 0f) }
    }

    /** Runs [step] (main thread) at the start of each of [count] frames; logs whole-frame and app-work times. */
    private fun measureFrames(what: String, count: Int, step: () -> Unit): Pan {
        val durations = ConcurrentLinkedQueue<Long>()
        val appWork = ConcurrentLinkedQueue<Long>()
        val parts = ConcurrentLinkedQueue<LongArray>()
        val thread = HandlerThread("frame-metrics").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ ->
            durations += m.getMetric(FrameMetrics.TOTAL_DURATION)
            appWork += APP_STAGES.sumOf { m.getMetric(it) }
            parts += LongArray(BREAKDOWN.size) { m.getMetric(BREAKDOWN[it].second) }
        }
        val window = rule.activity.window
        window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper))
        val done = CountDownLatch(1)
        onMain {
            Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
                var n = 0
                override fun doFrame(frameTimeNanos: Long) {
                    step()
                    if (++n < count) Choreographer.getInstance().postFrameCallback(this) else done.countDown()
                }
            })
        }
        assertTrue(done.await(30, TimeUnit.SECONDS))
        SystemClock.sleep(500) // the last frames' metrics
        window.removeOnFrameMetricsAvailableListener(listener)
        thread.quitSafely()
        val frames = durations.toList().drop(5).map { it / 1_000_000.0 }.sorted()
        assertTrue("no frames measured", frames.isNotEmpty())
        val p90 = frames[(frames.size * 0.9).toInt().coerceAtMost(frames.lastIndex)]
        val max = frames.last()
        val app = appWork.toList().drop(5).map { it / 1_000_000.0 }.sorted()
        val appP90 = app[(app.size * 0.9).toInt().coerceAtMost(app.lastIndex)]
        log("$what: ${frames.size} frames; whole frame median %.1f ms, p90 %.1f ms, max %.1f ms; app work median %.1f ms, p90 %.1f ms, max %.1f ms"
            .format(frames[frames.size / 2], p90, max, app[app.size / 2], appP90, app.last()))
        log("$what frames: " + frames.joinToString { "%.1f".format(it) })
        // where a frame's time goes: median of each stage over the measured frames
        val stages = parts.toList().drop(5)
        log("$what frame breakdown (median ms): " + BREAKDOWN.indices.joinToString { i ->
            val v = stages.map { it[i] / 1_000_000.0 }.sorted()
            "${BREAKDOWN[i].first} %.1f".format(v[v.size / 2])
        })
        return Pan(appP90, app.last())
    }

    /**
     * A new stroke: the app's own work in the frame that shows it (input + animation + layout/measure + draw + sync,
     * from FrameMetrics) is ≤ 32 ms (Ruling 9). The time from the add to that frame's start and the whole frame are
     * logged. On wanki-phone the software GPU (swiftshader) stages dominate the whole frame, so the whole-frame
     * limit (on screen within 32 ms) applies on a device with a real GPU.
     */
    @Test
    fun newStrokeShowsWithinOneFrameBudget() {
        open(seed("Perf stroke"))
        val tiles = awaitAllVisibleReady()
        SystemClock.sleep(1000)
        val stroke = InkStroke((0..30).map { InkPoint(400f + it * 6f, 500f + it * 3f, it * 8L, 0.6f, 0.5f, 1.2f) }, InkTool.STYLUS, InkBrush(size = 4f))
        var addedAt = 0L
        var shownAt = 0L
        val done = CountDownLatch(1)
        // frame stages, to tell app work from the emulator's frame composition
        val frames = ConcurrentLinkedQueue<LongArray>()
        val thread = HandlerThread("frame-metrics").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ ->
            frames += LongArray(BREAKDOWN.size + 2) { i ->
                when (i) {
                    0 -> m.getMetric(FrameMetrics.VSYNC_TIMESTAMP)
                    1 -> m.getMetric(FrameMetrics.TOTAL_DURATION)
                    else -> m.getMetric(BREAKDOWN[i - 2].second)
                }
            }
        }
        rule.activity.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper))
        // added from a plain main-thread message, like a touch event
        Handler(instrumentation.targetContext.mainLooper).post {
            addedAt = System.nanoTime()
            tiles.layer.add(stroke)
            Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    if (stroke in tiles.pendingDirect || tiles.isReady(stroke)) {
                        shownAt = frameTimeNanos
                        done.countDown()
                    } else Choreographer.getInstance().postFrameCallback(this)
                }
            })
        }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        SystemClock.sleep(300)
        rule.activity.window.removeOnFrameMetricsAvailableListener(listener)
        thread.quitSafely()
        val ms = (shownAt - addedAt) / 1_000_000.0
        // the frame callback sees the stroke drawn (pendingDirect) only in the frame after the one that drew it, so the
        // frame that shows it is the last one between the add and shownAt
        val f = frames.filter { it[0] > addedAt && it[0] < shownAt }.maxByOrNull { it[0] } ?: frames.firstOrNull { it[0] > addedAt }
        assertTrue("no frame metrics for the new stroke", f != null)
        f!!
        // app stages are BREAKDOWN entries 1..5 (input, animation, layout, draw, sync)
        val app = (1..5).sumOf { f[it + 2] } / 1e6
        log("new stroke: seen drawn at the frame %.1f ms after the add; app work %.1f ms; whole frame %.1f ms, starts %.1f ms after the add"
            .format(ms, app, f[1] / 1e6, (f[0] - addedAt) / 1e6))
        log("new stroke frame: " + BREAKDOWN.indices.joinToString { "${BREAKDOWN[it].first} %.1f".format(f[it + 2] / 1e6) })
        assertTrue("new stroke app work $app ms", app <= 32.0)
    }

    /** One eraser drag along row 10 of the generated page, 100 steps; the time of each step in ms, sorted. */
    private fun eraserSteps(name: String, mode: EraserMode): List<Double> {
        open(seed("Perf erase $name"))
        val tiles = awaitAllVisibleReady()
        return onMain {
            val layer = tiles.layer
            layer.beginErase()
            val y = 30f + 10 * 34f + 17f
            val t = (0 until 100).map { i ->
                val start = SystemClock.elapsedRealtimeNanos()
                layer.eraseAlong(20f + (i - 1) * 9.6f, y, 20f + i * 9.6f, y, 6f, mode)
                SystemClock.elapsedRealtimeNanos() - start
            }
            layer.endErase()
            t
        }.map { it / 1_000_000.0 }.sorted()
    }

    @Test
    fun eraserStepIsCheap() {
        val times = eraserSteps("partial", EraserMode.PARTIAL)
        val median = times[times.size / 2]
        log("eraser (partial): median %.2f ms, max %.2f ms".format(median, times.last()))
        assertTrue("eraser step median $median ms", median <= 4.0)
    }

    @Test
    fun eraserWholeStepIsCheap() {
        val times = eraserSteps("whole", EraserMode.WHOLE)
        val median = times[times.size / 2]
        log("eraser (whole): median %.2f ms, max %.2f ms".format(median, times.last()))
        assertTrue("eraser step median $median ms", median <= 4.0)
    }

    /**
     * Undo and redo of one partial eraser drag across row 10 (on the main thread, like the toolbar's buttons). Logged
     * only: the final review's I-3 asked for the number (incremental [app.wanki.input.InkLayer] reset above 50 ms).
     */
    @Test
    fun undoAfterEraseIsLogged() {
        open(seed("Perf undo"))
        val tiles = awaitAllVisibleReady()
        val (undoMs, redoMs) = onMain {
            val layer = tiles.layer
            layer.beginErase()
            val y = 30f + 10 * 34f + 17f
            for (i in 0 until 100) layer.eraseAlong(20f + (i - 1) * 9.6f, y, 20f + i * 9.6f, y, 6f, EraserMode.PARTIAL)
            assertTrue("the drag erased nothing", layer.endErase())
            val t0 = SystemClock.elapsedRealtimeNanos()
            assertTrue(layer.undo())
            val t1 = SystemClock.elapsedRealtimeNanos()
            assertTrue(layer.redo())
            val t2 = SystemClock.elapsedRealtimeNanos()
            (t1 - t0) / 1_000_000.0 to (t2 - t1) / 1_000_000.0
        }
        log("undo after erase: undo %.1f ms, redo %.1f ms".format(undoMs, redoMs))
    }

    @Test
    fun saveAfterOneStrokeIsCheap() {
        open(seed("Perf save"))
        val tiles = awaitAllVisibleReady()
        onMain { tiles.layer.add(InkStroke((0..30).map { InkPoint(300f + it * 6f, 900f + it * 2f, it * 8L, 0.6f, 0.5f, 1.2f) }, InkTool.STYLUS, InkBrush(size = 4f))) }
        // the editor saves the stroke itself at once: let that write finish so the two do not queue on the database
        SystemClock.sleep(1500)
        val encode = onMain { tiles.layer.snapshotEncoder() }
        // off the main thread, like the editor's saver
        val start = SystemClock.elapsedRealtimeNanos()
        val blob = encode()
        val encoded = SystemClock.elapsedRealtimeNanos()
        runBlocking { repo.saveInkBlob(page, blob) }
        val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
        log("save after one stroke: %.1f ms (encode %.1f ms, %d bytes)".format(ms, (encoded - start) / 1_000_000.0, blob?.size ?: 0))
        assertTrue("save took $ms ms", ms <= 60.0)
    }

    private companion object {
        const val TAG = "WankiPerf"
        const val STROKES = 3000
        const val FRAMES = 120
        /** A densely written page of the feed. */
        const val FEED_STROKES = 1500
        const val FEED_FRAMES = 240
        /** The stages of a frame that are the app's own work on the UI thread (not GPU or composition). */
        val APP_STAGES = listOf(
            FrameMetrics.INPUT_HANDLING_DURATION, FrameMetrics.ANIMATION_DURATION, FrameMetrics.LAYOUT_MEASURE_DURATION,
            FrameMetrics.DRAW_DURATION, FrameMetrics.SYNC_DURATION,
        )
        val BREAKDOWN = listOf(
            "unknownDelay" to FrameMetrics.UNKNOWN_DELAY_DURATION,
            "input" to FrameMetrics.INPUT_HANDLING_DURATION,
            "animation" to FrameMetrics.ANIMATION_DURATION,
            "layout" to FrameMetrics.LAYOUT_MEASURE_DURATION,
            "draw" to FrameMetrics.DRAW_DURATION,
            "sync" to FrameMetrics.SYNC_DURATION,
            "commandIssue" to FrameMetrics.COMMAND_ISSUE_DURATION,
            "swapBuffers" to FrameMetrics.SWAP_BUFFERS_DURATION,
            "gpu" to FrameMetrics.GPU_DURATION,
        )
    }
}
