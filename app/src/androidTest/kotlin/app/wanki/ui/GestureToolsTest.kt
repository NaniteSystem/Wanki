package app.wanki.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.ink.authoring.InProgressStrokesView
import app.wanki.data.NotebookEntity
import app.wanki.data.PageMode
import app.wanki.data.PageObjectKind
import app.wanki.data.PageTemplate
import app.wanki.graph
import app.wanki.ink.ShapeKind
import app.wanki.input.InkSection
import app.wanki.input.LassoSettings
import app.wanki.input.PageObject
import app.wanki.input.StylusTracker
import app.wanki.input.ToolKind
import app.wanki.input.ToolSelection
import app.wanki.ui.common.FocusMode
import app.wanki.ui.common.LocalFocusMode
import app.wanki.ui.common.LocalUndo
import app.wanki.ui.common.Undo
import app.wanki.ui.common.rememberUiScope
import app.wanki.ui.notebooks.NotebookScreen
import app.wanki.ui.notebooks.PageEditorState
import app.wanki.ui.theme.WankiTheme
import app.wanki.ui.toolbar.BarConfig
import app.wanki.ui.toolbar.BarSpot
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Scratch-out, shapes by holding, «Вставить место», the lasso's ways, snapshots and the zoom box. */
class GestureToolsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val repo get() = rule.activity.graph.repository
    private val settings get() = rule.activity.graph.settings
    private val focus = FocusMode()

    @Before
    @After
    fun reset() {
        settings.setTool(InkSection.NOTEBOOK, ToolSelection())
        settings.setLasso(InkSection.NOTEBOOK, LassoSettings())
        settings.barShown = true
        settings.barSpot = BarSpot.Default
        settings.barConfig = BarConfig()
        settings.penDoubleTap = true
        settings.fingerWrites = true
        settings.scratchOut = true
        settings.heldShapes = true
        StylusTracker.onScreenChanged()
    }

    private fun seed(mode: PageMode = PageMode.SINGLE): NotebookEntity = runBlocking {
        repo.createNotebook("Gestures ${System.nanoTime()}", PageTemplate.LINED, "ja").also { repo.setPageMode(it.id, mode) }
    }

    private fun pages(nb: NotebookEntity) = runBlocking { repo.pages(nb.id) }
    private fun page(nb: NotebookEntity) = pages(nb).first()
    private fun ink(nb: NotebookEntity, page: Int = 0) = runBlocking { repo.loadInk(pages(nb)[page].id) }
    private fun editor(nb: NotebookEntity) = PageEditorState.openEditorOf(page(nb).id)!!
    private fun layer(nb: NotebookEntity) = editor(nb).layer

    private fun open(nb: NotebookEntity) {
        rule.setContent {
            WankiTheme {
                val host = remember { SnackbarHostState() }
                val scope = rememberUiScope()
                val undo = remember { Undo(repo, host, scope) }
                CompositionLocalProvider(LocalUndo provides undo, LocalFocusMode provides focus) {
                    androidx.compose.foundation.layout.Box {
                        NotebookScreen(nb.id, null, onBack = {}, onGrid = {})
                        SnackbarHost(host)
                    }
                }
            }
        }
        rule.waitUntil(15_000) { canvases().isNotEmpty() }
        rule.waitUntil(15_000) { rule.runOnUiThread { PageEditorState.openEditorOf(page(nb).id)?.loaded == true } }
        rule.waitForIdle()
    }

    private fun canvases(): List<View> {
        fun find(v: View): List<View> = when (v) {
            is InProgressStrokesView -> listOf(v)
            is ViewGroup -> (0 until v.childCount).flatMap { find(v.getChildAt(it)) }
            else -> emptyList()
        }
        return rule.runOnUiThread { find(rule.activity.window.decorView) }
    }

    /** The canvas touches go to: the page, or the zoom box. */
    private var zoomed = false
    private fun canvas() = canvases().let { if (zoomed) it.last() else it.first() }
    private val w get() = canvas().width.toFloat()
    private val h get() = canvas().height.toFloat()

    private var clock = 0L
    private fun pause() { clock = maxOf(SystemClock.uptimeMillis(), clock + 1000) }

    private fun send(action: Int, p: Offset, down: Long, tool: Int = MotionEvent.TOOL_TYPE_STYLUS) {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { x = p.x; y = p.y; pressure = 0.5f; size = 0.05f })
        val e = MotionEvent.obtain(down, clock, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
        canvas().let { v -> rule.runOnUiThread { v.dispatchTouchEvent(e) } }
        e.recycle()
    }

    private fun draw(path: List<Offset>) {
        pause()
        val down = clock
        send(MotionEvent.ACTION_DOWN, path.first(), down)
        for (p in path.drop(1)) { clock += 8; send(MotionEvent.ACTION_MOVE, p, down) }
        clock += 8
        send(MotionEvent.ACTION_UP, path.last(), down)
        rule.waitForIdle()
    }

    /** Draws [path] in real time, holds the pen at its end, drags it to [then], lifts it. */
    private fun drawAndHold(path: List<Offset>, then: Offset? = null) {
        pause()
        SystemClock.sleep((clock - SystemClock.uptimeMillis()).coerceAtLeast(0))
        val down = clock
        send(MotionEvent.ACTION_DOWN, path.first(), down)
        for (p in path.drop(1)) { SystemClock.sleep(6); clock = SystemClock.uptimeMillis(); send(MotionEvent.ACTION_MOVE, p, down) }
        SystemClock.sleep(900)
        rule.waitForIdle()
        clock = SystemClock.uptimeMillis()
        if (then != null) send(MotionEvent.ACTION_MOVE, then, down)
        send(MotionEvent.ACTION_UP, then ?: path.last(), down)
        rule.waitForIdle()
    }

    private fun along(p: List<Offset>, n: Int = 14): List<Offset> =
        p.zipWithNext().flatMap { (a, b) -> List(n) { a + (b - a) * (it / n.toFloat()) } } + p.last()

    private fun row(y: Float, from: Float = 0.3f, to: Float = 0.5f) = along(listOf(Offset(w * from, h * y), Offset(w * to, h * y)))
    private fun drag(x: Float, from: Float, to: Float) = along(listOf(Offset(w * x, h * from), Offset(w * x, h * to)))

    private fun strokes(nb: NotebookEntity) = rule.runOnUiThread { layer(nb).strokes.toList() }
    private fun click(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
    private fun scrollClick(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    private fun shown(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
    private fun backPressed() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    /** A zigzag over the [row] at [y]. */
    private fun zigzag(y: Float): List<Offset> =
        along(List(8) { i -> Offset(w * if (i % 2 == 0) 0.28f else 0.52f, h * (y - 0.02f + 0.04f * i / 7)) }, n = 8)

    @Test
    fun aZigzagErasesAndUndoBringsItBack() {
        val nb = seed(PageMode.FEED)
        open(nb)
        draw(row(0.3f))
        draw(row(0.5f))
        rule.waitUntil(5_000) { strokes(nb).size == 2 }
        val kept = strokes(nb)[1]
        draw(zigzag(0.3f))
        rule.waitUntil(5_000) { strokes(nb) == listOf(kept) }
        click("undo")
        rule.waitUntil(5_000) { strokes(nb).size == 2 }
        // beside everything it is drawn
        draw(zigzag(0.7f))
        rule.waitUntil(5_000) { strokes(nb).size == 3 }
        rule.runOnUiThread { settings.scratchOut = false }
        rule.waitForIdle()
        draw(zigzag(0.3f))
        rule.waitUntil(5_000) { strokes(nb).size == 4 }
    }

    @Test
    fun aHeldDrawingBecomesAShapeAndIsResized() {
        val nb = seed()
        open(nb)
        fun frame() = along(listOf(Offset(w * 0.3f, h * 0.3f), Offset(w * 0.6f, h * 0.31f), Offset(w * 0.6f, h * 0.5f), Offset(w * 0.301f, h * 0.5f), Offset(w * 0.3f, h * 0.302f)))
        drawAndHold(frame())
        rule.waitUntil(5_000) { strokes(nb).size == 1 }
        assertTrue("${strokes(nb)[0].shape}", strokes(nb)[0].shape in setOf(ShapeKind.RECTANGLE, ShapeKind.SQUARE))
        rule.waitUntil(10_000) { ink(nb).size == 1 && ink(nb)[0].shape != null }
        val before = strokes(nb)[0].bounds()!!
        click("undo")
        rule.waitUntil(5_000) { strokes(nb).isEmpty() }
        // outwards from the corner it ended in
        drawAndHold(frame(), then = Offset(w * 0.25f, h * 0.25f))
        rule.waitUntil(5_000) { strokes(nb).size == 1 }
        assertTrue(strokes(nb)[0].bounds()!!.width > before.width * 1.1f)
        rule.runOnUiThread { settings.heldShapes = false }
        rule.waitForIdle()
        drawAndHold(row(0.8f))
        rule.waitUntil(5_000) { strokes(nb).size == 2 }
        assertEquals(null, strokes(nb)[1].shape)
    }

    @Test
    fun placeIsInsertedAndTakenAway() {
        val nb = seed(PageMode.FEED)
        open(nb)
        draw(row(0.2f))
        draw(row(0.5f))
        rule.waitUntil(5_000) { strokes(nb).size == 2 }
        val (a, b) = strokes(nb)
        rule.runOnUiThread { layer(nb).addObject(PageObject("pic-${System.nanoTime()}", PageObjectKind.IMAGE, 200f, b.bounds()!!.top, 50f, 50f, 0f, 0, "", 0, 0f, null)) }
        val y = rule.runOnUiThread { layer(nb).objects.single().y }
        click("tool-SPACE")
        draw(drag(0.4f, 0.35f, 0.5f))
        rule.waitUntil(5_000) { strokes(nb)[1] != b }
        val dy = strokes(nb)[1].bounds()!!.top - b.bounds()!!.top
        assertTrue("moved by $dy", dy > 20f)
        assertEquals(a, strokes(nb)[0])
        assertEquals(y + dy, rule.runOnUiThread { layer(nb).objects.single().y }, 0.1f)
        draw(drag(0.4f, 0.35f, 0.1f))
        rule.waitUntil(5_000) { strokes(nb)[1].bounds()!!.top < b.bounds()!!.top }
        click("undo")
        click("undo")
        rule.waitUntil(5_000) { strokes(nb) == listOf(a, b) }
    }

    @Test
    fun whatDoesNotFitGoesToANewPageAndComesBack() = carried(PageMode.SINGLE)

    @Test
    fun whatDoesNotFitGoesToTheNextPageOfTheFeed() = carried(PageMode.FEED)

    private fun carried(mode: PageMode) {
        val nb = seed(mode)
        val low = app.wanki.ink.InkStroke(listOf(app.wanki.ink.InkPoint(200f, 1300f, 0), app.wanki.ink.InkPoint(300f, 1330f, 8)))
        val high = app.wanki.ink.InkAffine.translate(0f, -1200f).apply(low)
        runBlocking {
            repo.appendInk(page(nb), listOf(high, low))
            if (mode == PageMode.FEED) repo.addPage(nb, entryId = page(nb).entryId).let { repo.appendInk(it, listOf(high)) }
        }
        open(nb)
        click("tool-SPACE")
        // the line is above the middle of the page; whatever the zoom, the drag is longer than what is left below
        rule.runOnUiThread {
            val e = editor(nb)
            e.space.begin(600f)
            e.space.move(150f)
            e.space.end()
        }
        rule.waitUntil(10_000) { pages(nb).size == 2 && ink(nb, 1).size == (if (mode == PageMode.FEED) 2 else 1) }
        rule.waitUntil(10_000) { ink(nb).size == 1 }
        assertTrue(ink(nb, 1).last().bounds()!!.bottom < 200f)
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Не поместилось", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        click("undo")
        rule.waitUntil(10_000) { strokes(nb).size == 2 }
        rule.waitUntil(10_000) { ink(nb).size == 2 && ink(nb, 1).size == (if (mode == PageMode.FEED) 1 else 0) }
        assertEquals(1300f, ink(nb).last().bounds()!!.top, 0.1f)
        if (mode == PageMode.FEED) assertEquals(100f, ink(nb, 1).single().bounds()!!.top, 0.1f)
    }

    @Test
    fun theLassoIsARectangleAndTakesWhatIsChosen() {
        val nb = seed()
        open(nb)
        draw(row(0.4f))
        rule.waitUntil(5_000) { strokes(nb).size == 1 }
        rule.runOnUiThread { layer(nb).add(strokes(nb)[0].copy(shape = ShapeKind.LINE)) }
        click("tool-LASSO")
        click("tool-LASSO")
        scrollClick("lasso-RECT")
        scrollClick("lasso-target-WRITING")
        backPressed()
        draw(along(listOf(Offset(w * 0.25f, h * 0.3f), Offset(w * 0.6f, h * 0.5f))))
        rule.waitUntil(5_000) { rule.runOnUiThread { layer(nb).selection.toList() }.map { it.shape } == listOf(ShapeKind.LINE) }
        click("sel-more")
        scrollClick("sel-back")
        assertEquals(listOf(ShapeKind.LINE, null), strokes(nb).map { it.shape })
        click("sel-more")
        scrollClick("sel-front")
        assertEquals(listOf(null, ShapeKind.LINE), strokes(nb).map { it.shape })
    }

    @Test
    fun aSnapshotGoesOntoThePage() {
        val nb = seed(PageMode.FEED)
        open(nb)
        draw(row(0.3f))
        rule.waitUntil(5_000) { strokes(nb).size == 1 }
        click("tool-LASSO")
        draw(along(listOf(Offset(w * 0.25f, h * 0.25f), Offset(w * 0.6f, h * 0.25f), Offset(w * 0.6f, h * 0.4f), Offset(w * 0.25f, h * 0.4f), Offset(w * 0.25f, h * 0.26f))))
        rule.waitUntil(5_000) { rule.runOnUiThread { layer(nb).selection.size } == 1 }
        click("sel-more")
        scrollClick("sel-snapshot")
        click("snapshot-page")
        rule.waitUntil(15_000) { rule.runOnUiThread { layer(nb).objects.size } == 1 }
        val o = rule.runOnUiThread { layer(nb).objects.single() }
        assertEquals(PageObjectKind.IMAGE, o.kind)
        assertTrue(rule.activity.graph.media.file(o.media!!) != null)
        // a free place can be taken too
        draw(along(listOf(Offset(w * 0.25f, h * 0.7f), Offset(w * 0.6f, h * 0.7f), Offset(w * 0.6f, h * 0.85f), Offset(w * 0.25f, h * 0.85f), Offset(w * 0.25f, h * 0.71f))))
        rule.waitUntil(5_000) { shown("area-snapshot") }
        click("area-close")
        rule.waitUntil(5_000) { !shown("area-snapshot") }
    }

    @Test
    fun inTheZoomBoxOneWritesSmall() {
        val nb = seed(PageMode.FEED)
        open(nb)
        click("zoom-button")
        rule.waitUntil(10_000) { canvases().size == 2 }
        zoomed = true
        draw(row(0.5f, 0.1f, 0.4f))
        rule.waitUntil(5_000) { strokes(nb).size == 1 }
        val first = strokes(nb)[0].bounds()!!
        assertTrue("${first.width}", first.width < 320f * 0.35f)
        assertEquals(4f, strokes(nb)[0].brush.size)
        click("zoom-new-line")
        draw(row(0.5f, 0.1f, 0.4f))
        rule.waitUntil(5_000) { strokes(nb).size == 2 }
        assertEquals(56f, strokes(nb)[1].bounds()!!.top - first.top, 0.5f)
        // writing at its end moves the frame on: the same place in the box is further along the line
        draw(row(0.5f, 0.6f, 0.9f))
        rule.waitUntil(5_000) { strokes(nb).size == 3 }
        SystemClock.sleep(1000)
        rule.waitForIdle()
        draw(row(0.5f, 0.1f, 0.4f))
        rule.waitUntil(5_000) { strokes(nb).size == 4 }
        assertTrue(strokes(nb)[3].bounds()!!.left > strokes(nb)[1].bounds()!!.left + 50f)
        rule.waitUntil(10_000) { ink(nb).size == 4 }
        click("zoom-close")
        rule.waitUntil(5_000) { !shown("zoom-box") }
        assertEquals(ToolKind.PEN, settings.tool(InkSection.NOTEBOOK).kind)
    }
}
