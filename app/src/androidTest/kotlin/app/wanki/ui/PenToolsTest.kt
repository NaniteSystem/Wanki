package app.wanki.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.ink.authoring.InProgressStrokesView
import app.wanki.data.NotebookEntity
import app.wanki.data.PageMode
import app.wanki.data.PageTemplate
import app.wanki.graph
import app.wanki.ink.BrushKind
import app.wanki.ink.LineStyle
import app.wanki.ink.Smoothing
import app.wanki.input.EraserSettings
import app.wanki.input.FavoritePens
import app.wanki.input.InkSection
import app.wanki.input.PenButton
import app.wanki.input.PenKeys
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
import app.wanki.ui.toolbar.QuickColors
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Pens, favourites, the eraser's ways, the pen's button, fingers and the hand, the pipette. */
class PenToolsTest {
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
        settings.penButton = PenButton.ERASER
        settings.fingerWrites = true
        settings.favoritePens = emptyList()
        settings.palettes = emptyList()
        settings.palette = 0
        settings.leftHanded = false
        StylusTracker.onScreenChanged()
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

    private fun send(tool: Int, action: Int, points: List<Offset>, down: Long, buttons: Int = 0) {
        val props = Array(points.size) { MotionEvent.PointerProperties().apply { id = it; toolType = tool } }
        val coords = Array(points.size) { i -> MotionEvent.PointerCoords().apply { x = points[i].x; y = points[i].y; pressure = 0.5f; size = 0.05f } }
        val source = if (tool == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN
        val e = MotionEvent.obtain(down, clock, action, points.size, props, coords, 0, buttons, 1f, 1f, 0, 0, source, 0)
        canvas()!!.let { v -> rule.runOnUiThread { v.dispatchTouchEvent(e) } }
        e.recycle()
    }

    private fun draw(tool: Int, path: List<Offset>, buttons: Int = 0) {
        pause()
        val down = clock
        send(tool, MotionEvent.ACTION_DOWN, path.take(1), down, buttons)
        for (p in path.drop(1)) { clock += 15; send(tool, MotionEvent.ACTION_MOVE, listOf(p), down, buttons) }
        clock += 15
        send(tool, MotionEvent.ACTION_UP, path.takeLast(1), down)
        rule.waitForIdle()
    }

    private val stylus = MotionEvent.TOOL_TYPE_STYLUS
    private val finger = MotionEvent.TOOL_TYPE_FINGER
    private val button = MotionEvent.BUTTON_STYLUS_PRIMARY

    private fun row(y: Float, from: Float = 0.2f, to: Float = 0.6f) = List(20) { Offset(w * (from + (to - from) * it / 19), h * y) }
    private fun column(x: Float, from: Float, to: Float) = List(12) { Offset(w * x, h * (from + (to - from) * it / 11)) }
    private fun loop(y: Float) = List(40) { val a = it * 2 * Math.PI / 39; Offset(w * (0.4f + 0.3f * Math.cos(a).toFloat()), h * (y + 0.06f * Math.sin(a).toFloat())) }

    private fun strokes(nb: NotebookEntity) = rule.runOnUiThread { layer(nb).strokes.toList() }
    private fun tool() = settings.tool(InkSection.NOTEBOOK)
    private fun click(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
    private fun scrollClick(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    private fun shown(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()


    @Test
    fun aPenIsChosenSetAndKeptAsAFavourite() {
        val nb = seed()
        open(nb)
        click("tool-PEN")
        scrollClick("pen-2") // the brush
        scrollClick("line-1") // dashed
        scrollClick("color-3")
        repeat(3) { scrollClick("size-more") }
        scrollClick("pen-feel")
        scrollClick("smoothing-2")
        scrollClick("pen-favorite")
        val t = tool()
        assertEquals(BrushKind.BRUSH, t.pen)
        assertEquals(LineStyle.DASHED, t.traits.style)
        assertEquals(Smoothing.MEDIUM, t.traits.smoothing)
        assertEquals(4.3f, t.size)
        assertEquals(1, settings.favoritePens.size)
        settings.setTool(InkSection.NOTEBOOK, t)
        scrollClick("pen-1")
        assertEquals(BrushKind.BALLPOINT, tool().pen)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        draw(stylus, row(0.5f))
        rule.waitUntil(5_000) { strokes(nb).size == 1 }
        assertEquals(BrushKind.BALLPOINT, strokes(nb)[0].brush.kind)
    }

    @Test
    fun aFavouriteIsTakenWithATap() {
        val brush = ToolSelection(pen = BrushKind.PENCIL, size = 1.7f, color = 0xFF2E9E5B.toInt())
        settings.favoritePens = listOf(FavoritePens.of(brush))
        val nb = seed()
        open(nb)
        click("favorites-button")
        click("favorite-0")
        assertTrue(FavoritePens.of(brush).isIn(tool()))
        draw(stylus, row(0.5f))
        rule.waitUntil(5_000) { strokes(nb).size == 1 }
        val b = strokes(nb)[0].brush
        assertEquals(BrushKind.PENCIL to 1.7f, b.kind to b.size)
        rule.waitUntil(10_000) { ink(nb).size == 1 }
        assertEquals(b, ink(nb)[0].brush)
    }

    @Test
    fun theButtonHeldErasesAndThePenIsBackAfterIt() {
        val nb = seed(PageMode.SINGLE)
        open(nb)
        draw(stylus, row(0.4f))
        draw(stylus, column(0.4f, 0.35f, 0.45f), button)
        rule.waitUntil(5_000) { strokes(nb).size == 2 } // cut in two
        assertEquals(ToolKind.PEN, tool().kind)
        draw(stylus, row(0.6f))
        rule.waitUntil(5_000) { strokes(nb).size == 3 }
        // the other end erases too
        draw(MotionEvent.TOOL_TYPE_ERASER, row(0.6f))
        rule.waitUntil(5_000) { strokes(nb).size == 2 }
    }

    @Test
    fun theButtonSentAsAKeyDoesNotStickWhenTheWindowLosesTheFocus() {
        val nb = seed(PageMode.SINGLE)
        open(nb)
        draw(stylus, row(0.4f))
        rule.waitUntil(5_000) { strokes(nb).size == 1 }
        rule.runOnUiThread { PenKeys.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY)) }
        draw(stylus, column(0.4f, 0.35f, 0.45f))
        rule.waitUntil(5_000) { strokes(nb).size == 2 } // cut in two
        // the release went to another window
        rule.runOnUiThread { PenKeys.release() }
        draw(stylus, row(0.6f))
        rule.waitUntil(5_000) { strokes(nb).size == 3 }
    }

    @Test
    fun theButtonCircles() {
        settings.penButton = PenButton.LASSO
        val nb = seed()
        open(nb)
        draw(stylus, row(0.5f, 0.3f, 0.5f))
        draw(stylus, loop(0.5f), button)
        rule.waitUntil(5_000) { rule.runOnUiThread { layer(nb).selection.size } == 1 }
        assertEquals(ToolKind.PEN, tool().kind)
    }

    @Test
    fun theButtonUndoesOnce() {
        settings.penButton = PenButton.UNDO
        val nb = seed()
        open(nb)
        draw(stylus, row(0.4f))
        draw(stylus, row(0.6f))
        rule.waitUntil(5_000) { strokes(nb).size == 2 }
        draw(stylus, row(0.5f), button)
        rule.waitUntil(5_000) { strokes(nb).size == 1 }
        draw(stylus, row(0.6f))
        rule.waitUntil(5_000) { strokes(nb).size == 2 }
    }

    @Test
    fun theEraserGivesWayToThePen() {
        val nb = seed()
        open(nb)
        draw(stylus, row(0.4f))
        click("tool-ERASER")
        click("tool-ERASER")
        scrollClick("eraser-AREA")
        scrollClick("eraser-back")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        draw(stylus, loop(0.8f)) // nothing there: the eraser stays
        assertEquals(ToolKind.ERASER, tool().kind)
        draw(stylus, loop(0.4f))
        rule.waitUntil(5_000) { strokes(nb).isEmpty() }
        rule.waitUntil(5_000) { tool().kind == ToolKind.PEN }
    }

    @Test
    fun thePageIsClearedAndPutBack() {
        val nb = seed()
        open(nb)
        draw(stylus, row(0.4f))
        draw(stylus, row(0.5f))
        click("tool-ERASER")
        click("tool-ERASER")
        scrollClick("eraser-clear")
        rule.waitUntil(5_000) { strokes(nb).isEmpty() }
        rule.runOnUiThread { layer(nb).undo() }
        rule.waitUntil(5_000) { strokes(nb).size == 2 }
        rule.waitUntil(10_000) { ink(nb).size == 2 }
    }

    @Test
    fun aFingerOnlyMovesThePageUnlessToldTo() {
        settings.fingerWrites = false
        val nb = seed()
        open(nb)
        draw(finger, column(0.5f, 0.7f, 0.4f))
        assertTrue(strokes(nb).isEmpty())
        rule.runOnUiThread { settings.fingerWrites = true }
        rule.waitForIdle()
        draw(finger, row(0.5f))
        rule.waitUntil(5_000) { strokes(nb).size == 1 }
    }

    @Test
    fun theHandBesideThePenDoesNotMoveThePage() {
        val nb = seed(PageMode.SINGLE)
        open(nb)
        val scale = rule.runOnUiThread { PageEditorState.openEditorOf(page(nb).id)!!.viewport.scale }
        pause()
        val down = clock
        val tip = Offset(w * 0.3f, h * 0.3f)
        // the pen is down, two contacts of the palm land below it and slide apart
        fun at(action: Int, i: Int) = action or (i shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        val hand = listOf(tip + Offset(60 * density, 90 * density), tip + Offset(120 * density, 150 * density))
        fun mixed(action: Int, points: List<Offset>) {
            val props = Array(points.size) { MotionEvent.PointerProperties().apply { id = it; toolType = if (it == 0) stylus else finger } }
            val coords = Array(points.size) { i -> MotionEvent.PointerCoords().apply { x = points[i].x; y = points[i].y; pressure = 0.5f } }
            val e = MotionEvent.obtain(down, clock, action, points.size, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
            canvas()!!.let { v -> rule.runOnUiThread { v.dispatchTouchEvent(e) } }
            e.recycle()
            clock += 15
        }
        mixed(MotionEvent.ACTION_DOWN, listOf(tip))
        mixed(at(MotionEvent.ACTION_POINTER_DOWN, 1), listOf(tip, hand[0]))
        mixed(at(MotionEvent.ACTION_POINTER_DOWN, 2), listOf(tip) + hand)
        for (i in 1..10) mixed(MotionEvent.ACTION_MOVE, listOf(tip + Offset(8f * i, 0f), hand[0], hand[1] + Offset(0f, 20f * i)))
        mixed(at(MotionEvent.ACTION_POINTER_UP, 2), listOf(tip + Offset(80f, 0f)) + hand)
        mixed(at(MotionEvent.ACTION_POINTER_UP, 1), listOf(tip + Offset(80f, 0f), hand[0]))
        mixed(MotionEvent.ACTION_UP, listOf(tip + Offset(80f, 0f)))
        rule.waitUntil(5_000) { strokes(nb).size == 1 }
        assertEquals(scale, rule.runOnUiThread { PageEditorState.openEditorOf(page(nb).id)!!.viewport.scale })
    }

    @Test
    fun thePipetteTakesATouchAndIsPutAway() {
        val nb = seed()
        open(nb)
        click("tool-PEN")
        scrollClick("color-pipette")
        assertTrue(shown("pipette-hint"))
        click("pipette-cancel")
        assertFalse(shown("pipette-hint"))
        click("tool-PEN")
        scrollClick("color-pipette")
        draw(stylus, listOf(Offset(w * 0.5f, h * 0.5f)))
        rule.waitUntil(5_000) { !shown("pipette-hint") }
        assertTrue(strokes(nb).isEmpty())
    }

    @Test
    fun quickColoursOfOnePen() {
        val nb = seed()
        open(nb)
        click("tool-PEN")
        scrollClick("color-6")
        rule.onNodeWithTag("slot-1").performScrollTo().performTouchInput { longClick() }
        rule.waitForIdle()
        assertEquals(ToolSelection.PALETTE[6], tool().traits.slots!![1])
        assertEquals(QuickColors.Default, settings.quickColors)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        click("quick-color-0")
        click("quick-color-1")
        assertEquals(ToolSelection.PALETTE[6], tool().color)
        click("tool-MARKER")
        assertEquals(null, tool().traits.slots)
    }
}
