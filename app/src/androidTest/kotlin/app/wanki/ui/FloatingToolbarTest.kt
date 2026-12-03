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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.ink.authoring.InProgressStrokesView
import app.wanki.data.NotebookEntity
import app.wanki.data.PageMode
import app.wanki.data.PageObjectEntity
import app.wanki.data.PageObjectKind
import app.wanki.data.PageTemplate
import app.wanki.graph
import app.wanki.input.EraserSettings
import app.wanki.input.InkSection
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
import app.wanki.ui.toolbar.BarSide
import app.wanki.ui.toolbar.BarSpot
import app.wanki.ui.toolbar.QuickColors
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The floating toolbar, the pen's double tap, the focus mode and «Только чтение». */
@OptIn(ExperimentalTestApi::class)
class FloatingToolbarTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val repo get() = rule.activity.graph.repository
    private val settings get() = rule.activity.graph.settings
    private val focus = FocusMode()

    @Before
    @After
    fun reset() {
        settings.setTool(InkSection.NOTEBOOK, ToolSelection())
        settings.setEraser(InkSection.NOTEBOOK, EraserSettings())
        settings.barShown = true
        settings.barSpot = BarSpot.Default
        settings.barConfig = BarConfig()
        settings.quickColors = QuickColors.Default
        settings.penDoubleTap = true
    }

    private fun seed(mode: PageMode = PageMode.FEED): NotebookEntity = runBlocking {
        repo.createNotebook("Bar ${System.nanoTime()}", PageTemplate.GRID, "ja").also { repo.setPageMode(it.id, mode) }
    }

    private fun page(nb: NotebookEntity) = runBlocking { repo.pages(nb.id).first() }
    private fun ink(nb: NotebookEntity) = runBlocking { repo.loadInk(page(nb).id) }
    private fun layer(nb: NotebookEntity) = PageEditorState.openEditorOf(page(nb).id)!!.layer

    private fun open(nb: NotebookEntity) {
        rule.setContent {
            WankiTheme {
                val host = remember { SnackbarHostState() }
                val scope = rememberUiScope()
                val undo = remember { Undo(repo, host, scope) }
                CompositionLocalProvider(LocalUndo provides undo, LocalFocusMode provides focus) { NotebookScreen(nb.id, null, onBack = {}, onGrid = {}) }
            }
        }
        rule.waitUntil(15_000) { canvas() != null }
        rule.waitUntil(15_000) { rule.runOnUiThread { PageEditorState.openEditorOf(page(nb).id)?.loaded == true } }
        rule.waitForIdle()
    }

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

    /** Events of one gesture with a clock of their own: a slow device cannot turn a tap into a long press. */
    private var clock = 0L

    /** A pause after everything before. */
    private fun pause() { clock = maxOf(SystemClock.uptimeMillis(), clock + 1000) }

    private fun send(tool: Int, action: Int, points: List<Offset>, down: Long) {
        val props = Array(points.size) { MotionEvent.PointerProperties().apply { id = it; toolType = tool } }
        val coords = Array(points.size) { i -> MotionEvent.PointerCoords().apply { x = points[i].x; y = points[i].y; pressure = 0.5f; size = 0.05f } }
        val source = if (tool == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN
        val e = MotionEvent.obtain(down, clock, action, points.size, props, coords, 0, 0, 1f, 1f, 0, 0, source, 0)
        canvas()!!.let { v -> rule.runOnUiThread { v.dispatchTouchEvent(e) } }
        e.recycle()
    }

    private fun pen(path: List<Offset>, stepMs: Long = 15) {
        val down = clock
        send(MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.ACTION_DOWN, path.take(1), down)
        for (p in path.drop(1)) { clock += stepMs; send(MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.ACTION_MOVE, listOf(p), down) }
        clock += stepMs
        send(MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.ACTION_UP, listOf(path.last()), down)
    }

    /** A pen tap [gap] ms after whatever was before. */
    private fun penTap(x: Float, y: Float, gap: Long) {
        clock += gap
        pen(listOf(Offset(x, y)), stepMs = 50)
    }

    /** Long enough for a tap to be known not to be half of a double tap. */
    private fun settle() {
        SystemClock.sleep(600)
        rule.waitForIdle()
    }

    private fun doubleTap(x: Float, y: Float) {
        pause()
        penTap(x, y, 0)
        penTap(x + 5 * density, y, 120)
        rule.waitForIdle()
    }

    private fun tap(tool: Int, p: Offset) {
        pause()
        val down = clock
        send(tool, MotionEvent.ACTION_DOWN, listOf(p), down)
        clock += 40
        send(tool, MotionEvent.ACTION_UP, listOf(p), down)
        rule.waitForIdle()
    }

    private fun fourFingers() {
        pause()
        val down = clock
        val f = List(4) { Offset(w * (0.3f + 0.1f * it), h * 0.6f) }
        val finger = MotionEvent.TOOL_TYPE_FINGER
        fun at(action: Int, i: Int) = action or (i shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        send(finger, MotionEvent.ACTION_DOWN, f.take(1), down)
        for (i in 1..3) { clock += 20; send(finger, at(MotionEvent.ACTION_POINTER_DOWN, i), f.take(i + 1), down) }
        for (i in 3 downTo 1) { clock += 20; send(finger, at(MotionEvent.ACTION_POINTER_UP, i), f.take(i + 1), down) }
        clock += 20
        send(finger, MotionEvent.ACTION_UP, f.take(1), down)
        rule.waitForIdle()
    }

    private fun shown(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
    private fun barCentre() = rule.onNodeWithTag("floating-toolbar").fetchSemanticsNode().boundsInRoot.center
    private fun canvasTop() = rule.onNodeWithTag("page-canvas").fetchSemanticsNode().boundsInRoot.topLeft

    @Test
    fun doubleTapCallsTheHiddenBarThereAndLeavesNoDots() {
        val nb = seed()
        open(nb)
        rule.onNodeWithTag("toolbar-hide").performClick()
        rule.waitUntilDoesNotExist(hasTestTag("floating-toolbar"), 5_000)
        doubleTap(w * 0.5f, h * 0.6f)
        rule.waitUntilAtLeastOneExists(hasTestTag("floating-toolbar"), 5_000)
        val c = barCentre() - canvasTop()
        assertEquals(w * 0.5f, c.x, 8 * density)
        assertTrue("just above the point: ${c.y} of ${h * 0.6f}", c.y < h * 0.6f && c.y > h * 0.6f - 120 * density)
        settle()
        assertEquals(0, rule.runOnUiThread { layer(nb).strokes.size })
        assertFalse(rule.runOnUiThread { layer(nb).canUndo })
        assertTrue(ink(nb).isEmpty())
    }

    @Test
    fun oneDotFarDotsAndShortStrokesStay() {
        val nb = seed(PageMode.SINGLE)
        open(nb)
        fun strokes() = rule.runOnUiThread { layer(nb).strokes.size }
        // one dot
        pause()
        penTap(w * 0.4f, h * 0.5f, 0)
        settle()
        rule.waitUntil(5_000) { strokes() == 1 }
        // two dots too far apart
        pause()
        penTap(w * 0.4f, h * 0.6f, 0)
        penTap(w * 0.4f + 60 * density, h * 0.6f, 120)
        settle()
        rule.waitUntil(5_000) { strokes() == 3 }
        // two short strokes side by side
        pause()
        for (i in 0..1) {
            val x = w * 0.4f + i * 10 * density
            pen(listOf(Offset(x, h * 0.7f), Offset(x, h * 0.7f + 8 * density)))
            clock += 100
        }
        settle()
        rule.waitUntil(5_000) { strokes() == 5 }
        assertEquals(BarSpot.Default, settings.barSpot)
        rule.waitUntil(10_000) { ink(nb).size == 5 }
    }

    @Test
    fun aDotThenAStrokeKeepTheirOrder() {
        val nb = seed()
        open(nb)
        pause()
        penTap(w * 0.4f, h * 0.5f, 0)
        clock += 100
        pen(List(8) { Offset(w * 0.4f + it * 8 * density, h * 0.5f) })
        rule.waitUntil(5_000) { rule.runOnUiThread { layer(nb).strokes.size } == 2 }
        assertTrue(rule.runOnUiThread { layer(nb).strokes[0].points.size < layer(nb).strokes[1].points.size })
    }

    @Test
    fun aDoubleTapWithTheEraserErasesNothing() {
        val nb = seed()
        open(nb)
        pause()
        pen(List(10) { Offset(w * (0.4f + 0.02f * it), h * 0.5f) })
        rule.waitUntil(5_000) { rule.runOnUiThread { layer(nb).strokes.size } == 1 }
        rule.onNodeWithTag("tool-ERASER").performClick()
        doubleTap(w * 0.5f, h * 0.5f)
        assertEquals(1, rule.runOnUiThread { layer(nb).strokes.size })
        // one tap does
        pause()
        penTap(w * 0.5f, h * 0.5f, 0)
        settle()
        rule.waitUntil(5_000) { rule.runOnUiThread { layer(nb).strokes.size != 1 && layer(nb).canUndo } }
        rule.onNodeWithTag("undo").performClick()
        rule.waitUntil(5_000) { rule.runOnUiThread { layer(nb).strokes.size } == 1 }
    }

    @Test
    fun doubleTapOffWritesTwoDots() {
        settings.penDoubleTap = false
        val nb = seed()
        open(nb)
        doubleTap(w * 0.5f, h * 0.6f)
        rule.waitUntil(5_000) { rule.runOnUiThread { layer(nb).strokes.size } == 2 }
    }

    @Test
    fun theBarIsDraggedToTheEdgeAndStandsThere() {
        val nb = seed()
        open(nb)
        val grip = rule.onNodeWithTag("toolbar-grip").fetchSemanticsNode().boundsInRoot.center
        val to = canvasTop() + Offset(12 * density, h * 0.5f)
        rule.onRoot().performTouchInput {
            down(grip)
            repeat(12) { i -> moveTo(grip + (to - grip) * ((i + 1) / 12f)) }
            up()
        }
        rule.waitForIdle()
        assertEquals(BarSide.LEFT, settings.barSpot.side)
        val b = rule.onNodeWithTag("floating-toolbar").getUnclippedBoundsInRoot()
        assertTrue("stands", b.bottom - b.top > b.right - b.left)
        // the options open beside it
        rule.onNodeWithTag("tool-PEN").assertIsSelected().performClick()
        rule.waitUntilAtLeastOneExists(hasTestTag("tool-opacity"), 5_000)
    }

    @Test
    fun quickColoursAndTools() {
        settings.barConfig = BarConfig().show(app.wanki.ui.toolbar.BarItem.MARKER, false)
        val nb = seed()
        open(nb)
        assertFalse(shown("tool-MARKER"))
        rule.onNodeWithTag("tool-ERASER").performClick()
        rule.onNodeWithTag("quick-color-2").performClick()
        rule.onNodeWithTag("tool-PEN").assertIsSelected()
        assertEquals(QuickColors.Default[2], settings.tool(InkSection.NOTEBOOK).color)
    }

    @Test
    fun fourFingersLeaveOnlyThePaper() {
        val nb = seed()
        open(nb)
        fourFingers()
        assertTrue(rule.runOnUiThread { focus.on })
        for (tag in listOf("editor-header", "floating-toolbar", "page-next")) assertFalse(tag, shown(tag))
        doubleTap(w * 0.5f, h * 0.6f)
        rule.waitUntilAtLeastOneExists(hasTestTag("floating-toolbar"), 5_000)
        fourFingers()
        assertFalse(rule.runOnUiThread { focus.on })
        rule.waitUntilAtLeastOneExists(hasTestTag("editor-header"), 5_000)
        assertEquals(0, rule.runOnUiThread { layer(nb).strokes.size })
    }

    @Test
    fun readingWritesNothingAndOpensTape() {
        for (mode in listOf(PageMode.FEED)) {
            val nb = seed(mode)
            val p = page(nb)
            runBlocking {
                repo.savePageObjects(p, listOf(PageObjectEntity("m-${p.id}", p.id, PageObjectKind.MASK.name, 100f, 300f, 800f, 300f, 0f, 1, "", 0, 0f, null, 1L)))
            }
            open(nb)
            rule.headerMenu("menu-read-only")
            rule.waitUntilAtLeastOneExists(hasTestTag("header-unlock"), 5_000)
            assertFalse(shown("floating-toolbar"))
            pause()
            pen(List(10) { Offset(w * (0.4f + 0.02f * it), h * 0.5f) })
            rule.waitForIdle()
            assertEquals(0, rule.runOnUiThread { layer(nb).strokes.size })
            val editor = PageEditorState.openEditorOf(p.id)!!
            val (x, y) = rule.runOnUiThread<Pair<Float, Float>> { editor.viewport.let { (500f * it.scale + it.offsetX) to (420f * it.scale + it.offsetY) } }
            tap(MotionEvent.TOOL_TYPE_STYLUS, Offset(x, y))
            assertEquals(1, rule.runOnUiThread { editor.openMasks.size })
            tap(MotionEvent.TOOL_TYPE_FINGER, Offset(x, y))
            assertEquals(0, rule.runOnUiThread { editor.openMasks.size })
            rule.onNodeWithTag("header-unlock").performClick()
            rule.waitUntilAtLeastOneExists(hasTestTag("floating-toolbar"), 5_000)
            pause()
            pen(List(10) { Offset(w * (0.4f + 0.02f * it), h * 0.5f) })
            rule.waitUntil(5_000) { rule.runOnUiThread { layer(nb).strokes.size } == 1 }
        }
    }

    @Test
    fun theTextToolWritesWhereItTaps() {
        val nb = seed()
        open(nb)
        rule.onNodeWithTag("tool-TEXT").performClick()
        tap(MotionEvent.TOOL_TYPE_STYLUS, Offset(w * 0.5f, h * 0.5f))
        settle()
        val editor = PageEditorState.openEditorOf(page(nb).id)!!
        val tap = rule.runOnUiThread { editor.ui.textTap!! }
        rule.waitUntilAtLeastOneExists(hasTestTag("text-block-field"), 5_000)
        rule.runOnUiThread { editor.ui.textTap = null; tap.page.insertTextAt("Лемма", 32f, tap.x, tap.y) }
        val o = rule.runOnUiThread { layer(nb).objects.single() }
        assertEquals("Лемма", o.text)
        assertTrue(o.y < tap.y && o.y + o.h > tap.y)
        assertEquals(ToolKind.TEXT, settings.tool(InkSection.NOTEBOOK).kind)
    }
}
