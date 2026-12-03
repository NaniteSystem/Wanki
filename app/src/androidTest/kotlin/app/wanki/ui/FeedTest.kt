package app.wanki.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.ink.authoring.InProgressStrokesView
import app.wanki.data.NotebookEntity
import app.wanki.data.PageEntity
import app.wanki.data.PageMode
import app.wanki.data.PageSize
import app.wanki.data.PageTemplate
import app.wanki.graph
import app.wanki.ink.InkBrush
import app.wanki.ink.InkPoint
import app.wanki.ink.InkStroke
import app.wanki.ink.InkTool
import app.wanki.input.InkSection
import app.wanki.input.InkTiles
import app.wanki.input.ToolSelection
import app.wanki.ui.common.LocalUndo
import app.wanki.ui.common.Undo
import app.wanki.ui.common.rememberUiScope
import app.wanki.ui.notebooks.NotebookScreen
import app.wanki.ui.theme.WankiTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** «Лента»: the pages of an entry under one another, written on with a pen and scrolled with a finger. */
@OptIn(ExperimentalTestApi::class)
class FeedTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val repo get() = rule.activity.graph.repository

    @Before
    fun resetTool() = rule.activity.graph.settings.setTool(InkSection.NOTEBOOK, ToolSelection())

    private fun seed(n: Int, size: PageSize = PageSize.A4): NotebookEntity = runBlocking {
        val nb = repo.createNotebook("Feed ${System.nanoTime()}", PageTemplate.GRID, "ja", size)
        repeat(n - 1) { repo.addPage(nb) }
        nb
    }

    private fun pages(nb: NotebookEntity) = runBlocking { repo.pages(nb.id).sortedBy { it.pageIndex } }
    private fun ink(p: PageEntity) = runBlocking { repo.loadInk(p.id) }
    private fun line(y: Float) = InkStroke((0..20).map { InkPoint(100f + it * 30, y, it * 8L, 0.5f) }, InkTool.STYLUS, InkBrush(size = 4f))

    private fun open(nb: NotebookEntity, page: String? = null, area: String? = null) {
        rule.setContent {
            WankiTheme {
                val host = remember { SnackbarHostState() }
                val scope = rememberUiScope()
                val undo = remember { Undo(repo, host, scope) }
                CompositionLocalProvider(LocalUndo provides undo) { NotebookScreen(nb.id, page, onBack = {}, onGrid = {}, area = area) }
            }
        }
        rule.waitUntil(15_000) { canvas() != null }
        rule.waitForIdle()
    }

    /** The view that takes the touches. */
    private fun canvas(): View? {
        fun find(v: View): View? = when (v) {
            is InProgressStrokesView -> v
            is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
            else -> null
        }
        return rule.runOnUiThread { find(rule.activity.window.decorView) }
    }

    private val w get() = canvas()!!.width.toFloat()
    private val h get() = canvas()!!.height.toFloat()
    private val density get() = rule.activity.resources.displayMetrics.density

    private fun shows(text: String) = rule.waitUntilAtLeastOneExists(hasText(text), 10_000)

    /** A touch along [path] (the canvas' px); [hold]: it rests at its end, so there is no fling. */
    private fun touch(tool: Int, path: List<Pair<Float, Float>>, hold: Boolean = true) {
        val v = canvas()!!
        val t0 = SystemClock.uptimeMillis()
        fun send(action: Int, p: Pair<Float, Float>) {
            val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool })
            val coords = arrayOf(MotionEvent.PointerCoords().apply { x = p.first; y = p.second; pressure = 0.5f; size = 0.05f })
            val source = if (tool == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN
            val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, source, 0)
            rule.runOnUiThread { v.dispatchTouchEvent(e) }
            e.recycle()
            SystemClock.sleep(10)
        }
        send(MotionEvent.ACTION_DOWN, path.first())
        path.drop(1).forEach { send(MotionEvent.ACTION_MOVE, it) }
        if (hold) {
            SystemClock.sleep(200)
            repeat(3) { send(MotionEvent.ACTION_MOVE, path.last()) }
        }
        send(MotionEvent.ACTION_UP, path.last())
        rule.waitForIdle()
    }

    /** A horizontal pen stroke. It also tells the app a pen is in use: from then on one finger scrolls. */
    private fun pen(y: Float, x: Float = w * 0.25f) =
        touch(MotionEvent.TOOL_TYPE_STYLUS, (0..10).map { x + w * 0.02f * it to y }, hold = false)

    /** One finger scrolls by most of the screen, without a fling. */
    private fun scrollDown(hold: Boolean = true) =
        touch(MotionEvent.TOOL_TYPE_FINGER, (0..10).map { w / 2 to h * (0.95f - 0.09f * it) }, hold)

    /** Scrolls until nothing more moves (an empty last page: the pull past the end adds nothing). */
    private fun toEnd(count: Int) {
        repeat(count * 4) { scrollDown() }
        shows("стр. $count из $count")
    }

    /** Above the end of the last sheet when the feed is scrolled to its end ([app.wanki.input.FeedLimits]: 75 % of the screen). */
    private val endY get() = h * 0.75f - 40 * density

    @Test
    fun penWritesOnTheVisiblePageAndUndoGoesAcrossPages() {
        val nb = seed(3)
        val p = pages(nb)
        open(nb)
        shows("стр. 1 из 3")
        pen(h * 0.2f)
        rule.waitUntil(10_000) { ink(p[0]).size == 1 }
        rule.onNodeWithTag("page-next").performClick()
        shows("стр. 2 из 3")
        pen(h * 0.2f)
        rule.waitUntil(10_000) { ink(p[1]).size == 1 }
        // the same place of the screen, and of both pages (the feed starts with a gap, a page jumped to too)
        val (a, b) = ink(p[0]).single().bounds()!! to ink(p[1]).single().bounds()!!
        assertEquals(a.centerY, b.centerY, 2f)
        assertEquals(1, ink(p[0]).size)
        rule.onNodeWithTag("undo").performClick()
        rule.waitUntil(10_000) { ink(p[1]).isEmpty() }
        rule.onNodeWithTag("undo").performClick()
        rule.waitUntil(10_000) { ink(p[0]).isEmpty() }
        // the page that changed off screen is shown
        shows("стр. 1 из 3")
        rule.onNodeWithTag("redo").performClick()
        rule.waitUntil(10_000) { ink(p[0]).size == 1 }
    }

    @Test
    fun farPagesAreUnloaded() {
        val nb = seed(60)
        open(nb)
        pen(h * 0.2f)
        repeat(25) {
            scrollDown(hold = false)
            val live = rule.runOnUiThread { InkTiles.live().size }
            assertTrue("$live page canvases", live <= 10)
        }
        val last = pages(nb)
        rule.onNodeWithTag("page-number").performClick()
        rule.waitUntilAtLeastOneExists(hasTestTag("page-jump-field"), 5_000)
        rule.onNodeWithTag("page-jump-field").performTextInput("1")
        rule.onNode(hasText("Перейти")).performClick()
        shows("стр. 1 из 60")
        assertEquals(1, ink(last[0]).size)
        assertTrue(last.drop(1).all { ink(it).isEmpty() })
    }

    @Test
    fun writingAtTheBottomAddsOnePage() {
        val nb = seed(2)
        open(nb, pages(nb)[1].id)
        shows("стр. 2 из 2")
        pen(h * 0.2f)
        rule.onNodeWithTag("undo").performClick()
        // the last page is empty: pulling adds nothing
        toEnd(2)
        assertEquals(2, pages(nb).size)
        pen(endY)
        shows("стр. 2 из 3") // the reader stays where they write
        val p = pages(nb)
        assertEquals(p[1].template, p[2].template)
        pen(endY - 20 * density)
        rule.waitUntil(10_000) { ink(p[1]).size == 2 }
        assertEquals(3, pages(nb).size)
    }

    @Test
    fun pullingPastTheEndAddsAPage() {
        val nb = seed(1)
        open(nb)
        pen(h * 0.2f)
        rule.waitUntil(10_000) { ink(pages(nb)[0]).size == 1 }
        repeat(4) { if (pages(nb).size == 1) scrollDown() }
        shows("стр. 2 из 2")
        // the new page is empty: no more come
        repeat(4) { scrollDown() }
        assertEquals(2, pages(nb).size)
    }

    @Test
    fun modeIsKeptForTheNotebook() {
        val nb = seed(3)
        open(nb)
        rule.onNodeWithTag("page-next").performClick()
        shows("стр. 2 из 3")
        for (mode in listOf(PageMode.SINGLE, PageMode.FEED)) {
            rule.onNodeWithTag("menu").performClick()
            rule.waitUntilAtLeastOneExists(hasTestTag("menu-page-mode"), 5_000)
            rule.onNodeWithTag("menu-page-mode").performScrollTo().performClick()
            rule.waitUntil(10_000) { runBlocking { repo.notebook(nb.id)!!.pageMode == mode.name } }
            rule.waitForIdle()
            shows("стр. 2 из 3")
            rule.waitUntil(10_000) { canvas() != null }
        }
    }

    @Test
    fun endlessPageGrows() {
        val nb = seed(1, PageSize.ENDLESS)
        open(nb)
        pen(h * 0.2f)
        repeat(4) { scrollDown() }
        pen(endY)
        rule.waitUntil(10_000) { ink(pages(nb)[0]).size == 2 }
        repeat(4) { scrollDown() }
        pen(endY)
        rule.waitUntil(10_000) { ink(pages(nb)[0]).size == 3 }
        val ys = ink(pages(nb)[0]).map { it.bounds()!!.centerY }
        assertTrue("$ys", ys[2] > ys[1] + 100)
        assertEquals(1, pages(nb).size)
    }

    @Test
    fun anEndlessPageOpensWhereItWasLeft() {
        val nb = seed(1, PageSize.ENDLESS)
        val p = pages(nb)[0]
        runBlocking {
            repo.saveInk(p, listOf(line(200f), line(9000f)))
            repo.setPageView(p.id, 1f, 0f, -8000f)
        }
        open(nb)
        fun top() = rule.runOnUiThread { InkTiles.live().firstOrNull { it.layer.strokes.size == 2 }?.viewport?.offsetY }
        rule.waitUntil(10_000) { top()?.let { kotlin.math.abs(it + 8000f) < 1f } == true }
        // taps only (the pen's makes fingers scroll): the stored view stays what it was
        for (tool in listOf(MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.TOOL_TYPE_FINGER)) touch(tool, listOf(w * 0.5f to h * 0.5f), hold = false)
        SystemClock.sleep(1500)
        assertEquals(-8000f, pages(nb)[0].viewY)
    }

    @Test
    fun sourceAreaIsScrolledTo() {
        val nb = seed(20)
        val p = pages(nb)
        runBlocking { repo.saveInk(p[9], listOf(line(1200f))) }
        open(nb, p[9].id, area = "100,1150,600,100")
        shows("стр. 10 из 20")
        fun tiles() = rule.runOnUiThread { InkTiles.live().firstOrNull { it.layer.strokes.size == 1 && it.viewport != null } }
        rule.waitUntil(10_000) { tiles() != null }
        val v = rule.runOnUiThread { tiles()!!.viewport!!.visibleWorld() }
        assertTrue("$v", v.top < 1150f && v.bottom > 1250f)
    }

    @Test
    fun theThumbScrollsAndOffersTheWayBack() {
        val nb = seed(20)
        open(nb)
        pen(h * 0.2f)
        touch(MotionEvent.TOOL_TYPE_FINGER, (0..10).map { w / 2 to h * 0.5f - 4 * it }, hold = true)
        val top = rule.onNodeWithTag("page-canvas").fetchSemanticsNode().boundsInRoot.top
        val y = rule.onNodeWithTag("feed-scrubber").fetchSemanticsNode().boundsInRoot.center.y - top
        touch(MotionEvent.TOOL_TYPE_FINGER, (0..10).map { w - 8 * density to y + (h / 2 - y) * it / 10 })
        rule.waitUntilAtLeastOneExists(hasTestTag("page-return"), 5_000)
        rule.onNodeWithTag("page-return").performClick()
        shows("стр. 1 из 20")
    }
}
