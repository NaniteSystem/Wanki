package app.wanki.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.ink.authoring.InProgressStrokesView
import app.wanki.data.NotebookEntity
import app.wanki.data.PageMode
import app.wanki.data.PageObjectEntity
import app.wanki.data.PageTemplate
import app.wanki.data.SubjectColor
import app.wanki.data.area
import app.wanki.graph
import app.wanki.ink.InkBrush
import app.wanki.ink.InkPoint
import app.wanki.ink.InkRect
import app.wanki.ink.InkStroke
import app.wanki.ink.InkTool
import app.wanki.input.InkSection
import app.wanki.input.ToolKind
import app.wanki.input.ToolSelection
import app.wanki.ui.common.LocalUndo
import app.wanki.ui.common.Undo
import app.wanki.ui.common.rememberUiScope
import app.wanki.ui.notebooks.NotebookScreen
import app.wanki.ui.notebooks.PageEditorState
import app.wanki.ui.theme.WankiTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The side panel of a notebook: thumbnails, table of contents, bookmarks. */
@OptIn(ExperimentalTestApi::class)
class SidePanelTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val repo get() = rule.activity.graph.repository
    private val pages get() = repo.notebookPages

    @Before
    @After
    fun resetSettings() = rule.activity.graph.settings.run {
        setTool(InkSection.NOTEBOOK, ToolSelection())
        panelPinned = false
        panelOpen = false
        panelTab = ""
    }

    private fun seed(n: Int, mode: PageMode = PageMode.FEED): NotebookEntity = runBlocking {
        val nb = repo.createNotebook("Panel ${System.nanoTime()}", PageTemplate.GRID, "ja", pageMode = mode)
        repeat(n - 1) { repo.addPage(nb) }
        nb
    }

    private fun ids(nb: NotebookEntity) = runBlocking { repo.pages(nb.id).map { it.id } }
    private fun entryOf(page: String) = runBlocking { repo.page(page)!!.entryId!! }
    private fun stroke() = InkStroke((0..20).map { InkPoint(100f + it * 30, 300f, it * 8L, 0.5f) }, InkTool.STYLUS, InkBrush(size = 4f))

    private fun open(nb: NotebookEntity, page: String? = null) {
        rule.setContent {
            WankiTheme {
                val host = remember { SnackbarHostState() }
                val scope = rememberUiScope()
                val undo = remember { Undo(repo, host, scope) }
                var shown by remember { mutableStateOf(page) }
                CompositionLocalProvider(LocalUndo provides undo) {
                    Box(Modifier.fillMaxSize()) {
                        key(shown) { NotebookScreen(nb.id, shown, onBack = {}, onGrid = {}, onOpenPage = { shown = it }) }
                        SnackbarHost(host, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
        rule.waitUntil(15_000) { canvas() != null }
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

    private fun appears(tag: String) = rule.waitUntilAtLeastOneExists(hasTestTag(tag), 10_000)
    private fun gone(tag: String) = rule.waitUntilDoesNotExist(hasTestTag(tag), 10_000)
    private fun shows(text: String) = rule.waitUntilAtLeastOneExists(hasText(text), 10_000)
    private fun click(tag: String) { appears(tag); rule.onNodeWithTag(tag).performClick() }

    private fun openPanel(tab: String) {
        click("side-panel-button")
        click("panel-tab-$tab")
    }

    /** «Отменить» of the snackbar: its message is [message]. */
    private fun undo(message: String) {
        shows(message)
        rule.onNode(hasText("Отменить")).performClick()
    }

    @Test
    fun aThumbnailShowsItsPageAndTheCurrentOneIsMarked() {
        val nb = seed(5)
        open(nb)
        openPanel("PAGES")
        appears("page-thumb-3")
        rule.onNodeWithTag("page-thumb-3").performClick()
        shows("стр. 4 из 5")
        // over the page: it goes away when a page is picked
        gone("side-panel")
    }

    @Test
    fun worksOnePageAtATimeToo() {
        val nb = seed(4, PageMode.SINGLE)
        val all = ids(nb)
        open(nb, all[1])
        openPanel("PAGES")
        click("page-thumb-2")
        shows("стр. 3 из 4")
        // a page put in before the one being read does not turn it
        openPanel("PAGES")
        appears("page-thumb-0")
        rule.onNodeWithTag("page-thumb-0").performTouchInput { longClick() }
        click("pages-more")
        appears("item-insert-before")
        rule.onNodeWithTag("item-insert-before").performScrollTo().performClick()
        shows("стр. 4 из 5")
        undo("Страница добавлена")
        shows("стр. 3 из 4")
        assertEquals(all, ids(nb))
    }

    @Test
    fun aPinnedPanelStays() {
        // only a wide screen can dock it
        if (rule.activity.resources.configuration.screenWidthDp < 720) return
        val nb = seed(3)
        open(nb)
        openPanel("PAGES")
        click("panel-pin")
        gone("panel-scrim")
        click("page-thumb-2")
        shows("стр. 3 из 3")
        rule.onNodeWithTag("side-panel").assertExists()
        assertTrue(rule.activity.graph.settings.panelPinned)
        click("panel-close")
        gone("side-panel")
        click("side-panel-button")
        appears("side-panel")
        rule.onNodeWithTag("panel-scrim").assertDoesNotExist()
        click("panel-pin")
        appears("panel-scrim")
    }

    @Test
    fun swipesFromTheEdgeAndBack() {
        val nb = seed(2)
        open(nb)
        val v = canvas()!!
        val at = IntArray(2).also { rule.runOnUiThread { v.getLocationInWindow(it) } }
        val root = rule.activity.window.decorView
        val density = rule.activity.resources.displayMetrics.density
        fun swipe(tool: Int) {
            val t0 = SystemClock.uptimeMillis()
            val y = at[1] + v.height * 0.5f
            fun send(action: Int, x: Float) {
                val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool })
                val coords = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 0.5f; size = 0.05f })
                val source = if (tool == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN
                val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, source, 0)
                rule.runOnUiThread { root.dispatchTouchEvent(e) }
                e.recycle()
                SystemClock.sleep(10)
            }
            send(MotionEvent.ACTION_DOWN, 6 * density)
            for (i in 1..12) send(MotionEvent.ACTION_MOVE, (6 + 12 * i) * density)
            send(MotionEvent.ACTION_UP, 150 * density)
            rule.waitForIdle()
        }
        // the pen writes there
        swipe(MotionEvent.TOOL_TYPE_STYLUS)
        rule.onNodeWithTag("side-panel").assertDoesNotExist()
        swipe(MotionEvent.TOOL_TYPE_FINGER)
        appears("side-panel")
        rule.onNodeWithTag("side-panel").performTouchInput { swipeLeft() }
        gone("side-panel")
    }

    @Test
    fun bookmarkIsSetShownRemovedAndBack() {
        val nb = seed(2)
        val (a, _) = ids(nb)
        open(nb)
        runBlocking { pages.setBookmark(a, "Начало", SubjectColor.GREEN) }
        appears("header-bookmark")
        appears("page-bookmark")
        openPanel("BOOKMARKS")
        shows("Начало")
        rule.onNode(hasContentDescription("Изменить закладку")).performClick()
        appears("bookmark-title")
        rule.onNodeWithTag("bookmark-title").performTextReplacement("Важное")
        click("bookmark-color-RED")
        click("bookmark-save")
        rule.waitUntil(10_000) { runBlocking { pages.bookmark(a) }?.let { it.title == "Важное" && it.color == "RED" } == true }
        rule.onNode(hasContentDescription("Изменить закладку")).performClick()
        appears("bookmark-remove")
        rule.onNodeWithTag("bookmark-remove").performScrollTo().performClick()
        rule.waitUntil(10_000) { runBlocking { pages.bookmark(a) } == null }
        undo("Закладка убрана")
        rule.waitUntil(10_000) { runBlocking { pages.bookmark(a) }?.title == "Важное" }
    }

    @Test
    fun aBookmarkOpensAnotherEntry() {
        val nb = seed(2)
        val (other, p) = runBlocking { repo.startLesson(nb.id) }
        val last = runBlocking { repo.addPage(nb, entryId = other.id) }
        runBlocking { pages.setBookmark(last.id, "Там", SubjectColor.BLUE) }
        open(nb, ids(nb).first { it != p.id && it != last.id })
        openPanel("BOOKMARKS")
        click("bookmark-${last.id}")
        shows("стр. 2 из 2")
        gone("side-panel")
        rule.waitUntil(10_000) { rule.runOnUiThread { PageEditorState.openEditorOf(last.id) } != null }
    }

    @Test
    fun outlineItemsFoldOpenTheirPlaceAndChange() {
        val nb = seed(4)
        val all = ids(nb)
        val e = entryOf(all[0])
        runBlocking {
            pages.addOutlineItem(all[0], "Глава", 1, null)
            pages.addOutlineItem(all[2], "Параграф", 2, InkRect(100f, 900f, 500f, 960f))
            pages.addOutlineItem(all[3], "Вторая", 1, null)
        }
        fun outline() = runBlocking { pages.outline(e).map { "${it.item.title}${it.item.level}" } }
        open(nb)
        openPanel("OUTLINE")
        shows("Параграф")
        click("outline-fold-0")
        rule.waitUntilDoesNotExist(hasText("Параграф"), 10_000)
        click("outline-fold-0")
        shows("Параграф")
        click("outline-more-2")
        click("item-outline-down")
        rule.waitUntil(10_000) { outline() == listOf("Глава1", "Параграф2", "Вторая2") }
        click("outline-more-0")
        click("item-outline-delete")
        rule.waitUntil(10_000) { outline() == listOf("Параграф1", "Вторая1") }
        undo("Пункт удалён")
        rule.waitUntil(10_000) { outline() == listOf("Глава1", "Параграф2", "Вторая2") }
        click("outline-item-1")
        shows("стр. 3 из 4")
        gone("side-panel")
    }

    @Test
    fun outlineItemsAreDragged() {
        val nb = seed(3)
        val all = ids(nb)
        runBlocking { all.forEachIndexed { i, id -> pages.addOutlineItem(id, "П$i", 1, null) } }
        open(nb)
        openPanel("OUTLINE")
        appears("outline-item-2")
        rule.waitForIdle()
        val from = rule.onNodeWithTag("outline-item-0").fetchSemanticsNode().boundsInRoot.center
        val to = rule.onNodeWithTag("outline-item-2").fetchSemanticsNode().boundsInRoot.center
        rule.onNodeWithTag("outline-drag-0", useUnmergedTree = true).performTouchInput {
            down(center)
            moveBy(Offset(1f, 1f))
            repeat(12) { moveBy((to - from) / 12f) }
            moveBy(Offset(0f, 3f))
            up()
        }
        rule.waitUntil(10_000) { runBlocking { pages.outline(entryOf(all[0])).map { it.item.title } } == listOf("П1", "П2", "П0") }
    }

    @Test
    fun aPageIsAddedToTheOutlineFromThePanel() {
        val nb = seed(1)
        val (a) = ids(nb)
        open(nb)
        openPanel("OUTLINE")
        click("outline-add")
        appears("outline-title")
        rule.onNodeWithTag("outline-title").performTextInput("Введение")
        click("outline-level-2")
        click("outline-save")
        rule.waitUntil(10_000) { runBlocking { pages.outline(entryOf(a)).map { it.item.title to it.item.level } } == listOf("Введение" to 2) }
        shows("Введение")
    }

    /** «В оглавление» of a lasso selection: its text is the suggested title, its place is the item's. */
    @Test
    fun aSelectionGoesToTheOutline() {
        val nb = seed(1)
        val (a) = ids(nb)
        val text = PageObjectEntity(
            id = "t${System.nanoTime()}", pageId = a, kind = "TEXT", x = 120f, y = 300f, w = 400f, h = 60f, text = "Предел\nфункции",
            color = 0xFF000000.toInt(), textSize = 32f, updatedAt = 1,
        )
        runBlocking { repo.savePageObjects(repo.page(a)!!, listOf(text)) }
        open(nb)
        rule.waitUntil(10_000) { rule.runOnUiThread { PageEditorState.openEditorOf(a) }?.loaded == true }
        rule.runOnUiThread {
            PageEditorState.openEditorOf(a)!!.run {
                selectTool(ToolSelection(ToolKind.LASSO))
                layer.selectInside(listOf(Offset(50f, 200f), Offset(700f, 200f), Offset(700f, 500f), Offset(50f, 500f)))
            }
        }
        rule.waitForIdle()
        click("sel-more")
        click("sel-outline")
        shows("Предел функции")
        rule.onNodeWithTag("outline-title").performTextReplacement("Предел")
        click("outline-save")
        rule.waitUntil(10_000) { runBlocking { pages.outline(entryOf(a)).size } == 1 }
        val item = runBlocking { pages.outline(entryOf(a)).single().item }
        assertEquals("Предел" to 1, item.title to item.level)
        val area = item.area()!!
        assertTrue("$area", area.left <= 120f && area.top <= 300f && area.right >= 520f && area.bottom >= 360f)
    }

    /** The open page is turned under its editor: a new editor shows the turned ink, and the undo turns it back. */
    @Test
    fun theOpenPageTurns() {
        val nb = seed(2)
        val (a, _) = ids(nb)
        runBlocking { repo.saveInk(repo.page(a)!!, listOf(stroke())) }
        open(nb)
        fun editor() = rule.runOnUiThread { PageEditorState.openEditorOf(a) }
        rule.waitUntil(10_000) { editor()?.loaded == true }
        val before = editor()
        openPanel("PAGES")
        appears("page-thumb-0")
        rule.onNodeWithTag("page-thumb-0").performTouchInput { longClick() }
        click("pages-more")
        appears("item-turn")
        rule.onNodeWithTag("item-turn").performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.waitForIdle(); editor()?.let { it !== before && it.loaded && it.page.landscape } == true }
        assertEquals(1114f, editor()!!.layer.strokes.single().points[0].x, 0.2f)
        undo("Повёрнуто: 1 страница")
        rule.waitUntil(10_000) { rule.waitForIdle(); editor()?.let { it.loaded && !it.page.landscape } == true }
        assertEquals(300f, editor()!!.layer.strokes.single().points[0].y, 0.2f)
    }

    /** Paper changed from the panel shows at once and keeps what is written. */
    @Test
    fun theOpenPageChangesItsPaper() {
        val nb = seed(1)
        val (a) = ids(nb)
        runBlocking { repo.saveInk(repo.page(a)!!, listOf(stroke())) }
        open(nb)
        rule.waitUntil(10_000) { rule.runOnUiThread { PageEditorState.openEditorOf(a) }?.loaded == true }
        openPanel("PAGES")
        appears("page-thumb-0")
        rule.onNodeWithTag("page-thumb-0").performTouchInput { longClick() }
        rule.onNodeWithTag("page-thumb-0").assertIsSelected()
        click("pages-more")
        appears("item-paper")
        rule.onNodeWithTag("item-paper").performScrollTo().performClick()
        click("paper-LINED")
        rule.waitUntil(10_000) { rule.runOnUiThread { PageEditorState.openEditorOf(a)!!.page.template } == PageTemplate.LINED.name }
        assertEquals(1, runBlocking { repo.loadInk(a).size })
    }
}
