package app.wanki.ui

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import app.wanki.data.NotebookEntity
import app.wanki.data.PageMode
import app.wanki.data.PageObjectEntity
import app.wanki.data.PageObjectKind
import app.wanki.data.PageTemplate
import app.wanki.graph
import app.wanki.input.InkSection
import app.wanki.input.ParaKind
import app.wanki.input.ParaStyle
import app.wanki.input.RichText
import app.wanki.input.RichTextCodec
import app.wanki.input.SpanKind
import app.wanki.input.ToolKind
import app.wanki.input.ToolSelection
import app.wanki.ui.common.FocusMode
import app.wanki.ui.common.LocalFocusMode
import app.wanki.ui.common.LocalUndo
import app.wanki.ui.common.Undo
import app.wanki.ui.common.rememberUiScope
import app.wanki.ui.notebooks.NotebookScreen
import app.wanki.ui.notebooks.PageEditorState
import app.wanki.ui.notebooks.PageKeys
import app.wanki.ui.notebooks.RichEditors
import app.wanki.ui.notebooks.TextTap
import app.wanki.ui.theme.WankiTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Text blocks: formatting, Markdown shortcuts, checklists, the pinned tool, «Печатать страницу», keyboard shortcuts. */
@OptIn(ExperimentalTestApi::class)
class TextBlocksTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val repo get() = rule.activity.graph.repository
    private val settings get() = rule.activity.graph.settings

    @Before
    @After
    fun reset() {
        settings.setTool(InkSection.NOTEBOOK, ToolSelection())
        settings.textPinned = false
    }

    private fun seed(objects: (String) -> List<PageObjectEntity> = { emptyList() }): NotebookEntity = runBlocking {
        repo.createNotebook("Text ${System.nanoTime()}", PageTemplate.LINED, "ru").also { nb ->
            repo.setPageMode(nb.id, PageMode.FEED)
            val page = repo.pages(nb.id).first()
            objects(page.id).takeIf { it.isNotEmpty() }?.let { repo.savePageObjects(page, it) }
        }
    }

    private fun pages(nb: NotebookEntity) = runBlocking { repo.pages(nb.id) }
    private fun stored(pageId: String) = runBlocking { repo.pageObjects(pageId) }
    private fun editor(nb: NotebookEntity) = PageEditorState.openEditorOf(pages(nb).first().id)!!

    private fun open(nb: NotebookEntity, extra: @Composable () -> Unit = {}) {
        rule.setContent {
            WankiTheme {
                val host = remember { SnackbarHostState() }
                val scope = rememberUiScope()
                val undo = remember { Undo(repo, host, scope) }
                CompositionLocalProvider(LocalUndo provides undo, LocalFocusMode provides FocusMode()) {
                    Box { NotebookScreen(nb.id, null, onBack = {}, onGrid = {}); extra() }
                }
            }
        }
        rule.waitUntil(15_000) { rule.runOnUiThread { PageEditorState.openEditorOf(pages(nb).first().id)?.loaded == true } }
        rule.waitForIdle()
    }

    /** Types [text] one character at a time, as a keyboard does (so the shortcuts see each one). */
    private fun type(text: String) {
        rule.waitForIdle() // an editor just opened replaces the one before
        rule.waitUntil(5_000) { rule.runOnUiThread { RichEditors.current?.view != null } }
        for (c in text) rule.runOnUiThread {
            val v = RichEditors.current!!.view!!
            v.text.insert(v.selectionEnd.coerceAtLeast(0), c.toString())
        }
        rule.waitForIdle()
    }

    private fun menu(item: String) {
        rule.onNodeWithTag("menu").performClick()
        rule.waitUntilAtLeastOneExists(hasTestTag(item), 5_000)
        rule.onNodeWithTag(item).performScrollTo().performClick()
        rule.waitForIdle()
    }

    /** A key down as `MainActivity` hands it out: a text block's keys, the window, what nobody took. */
    private fun key(code: Int, meta: Int = 0): Boolean = rule.runOnUiThread {
        val a = rule.activity
        PageKeys.dispatch(a, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta)) { a.dispatchKeyEvent(it) }
    }

    @Test
    fun markdownWhileTyping() {
        val nb = seed()
        open(nb)
        menu("menu-insert-text")
        type("# Пределы\n- первый\nвторой\n\nэто **важно**")
        rule.onNodeWithTag("text-block-done").performClick()
        val page = pages(nb).first().id
        rule.waitUntil(5_000) { stored(page).size == 1 }
        val o = stored(page).single()
        val r = RichTextCodec.decode(o.text, o.rich)
        // Enter on an empty item leaves the list rather than adding an empty line
        assertEquals("Пределы\nпервый\nвторой\nэто важно", r.text)
        assertEquals(listOf(ParaKind.H1, ParaKind.BULLET, ParaKind.BULLET, ParaKind.BODY), (0 until r.paragraphCount).map { r.para(it).kind })
        assertTrue(r.has(SpanKind.BOLD, r.text.indexOf("важно"), r.text.length))
    }

    @Test
    fun boldButtonAndKeys() {
        val nb = seed()
        open(nb)
        menu("menu-insert-text")
        type("жирный ")
        rule.runOnUiThread { RichEditors.current!!.view!!.setSelection(0, 6) }
        rule.onNodeWithTag("fmt-bold").performScrollTo().performClick()
        // Ctrl+I in the text
        assertTrue(key(KeyEvent.KEYCODE_I, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON))
        rule.onNodeWithTag("text-block-done").performClick()
        val page = pages(nb).first().id
        rule.waitUntil(5_000) { stored(page).size == 1 }
        val r = stored(page).single().let { RichTextCodec.decode(it.text, it.rich) }
        assertTrue(r.has(SpanKind.BOLD, 0, 6))
        assertTrue(r.has(SpanKind.ITALIC, 0, 6))
    }

    @Test
    fun aCheckboxOnThePageTicks() {
        val list = RichText("купить мел\nсдать отчёт", paras = listOf(ParaStyle(ParaKind.CHECK), ParaStyle(ParaKind.CHECK)))
        val nb = seed { id ->
            listOf(PageObjectEntity(pageId = id, kind = PageObjectKind.TEXT.name, x = 200f, y = 150f, w = 600f, h = 90f, text = list.text, rich = RichTextCodec.encode(list), updatedAt = 1))
        }
        open(nb)
        val e = editor(nb)
        rule.runOnUiThread { e.selectTool(e.tool.pick(ToolKind.TEXT)); e.onText(Offset(200f + 24f, 150f + 16f)) }
        val page = pages(nb).first().id
        rule.waitUntil(5_000) { stored(page).single().let { RichTextCodec.decode(it.text, it.rich).para(0).checked } }
        assertEquals(false, RichTextCodec.decode(stored(page).single().text, stored(page).single().rich).para(1).checked)
        assertNull("a tick opens no editor", rule.runOnUiThread { e.ui.textTap })
    }

    @Test
    fun aTickOnTheBlockBeingTypedStays() {
        val list = RichText("купить мел\nсдать отчёт", paras = listOf(ParaStyle(ParaKind.CHECK), ParaStyle(ParaKind.CHECK)))
        val nb = seed { id ->
            listOf(PageObjectEntity(pageId = id, kind = PageObjectKind.TEXT.name, x = 200f, y = 150f, w = 600f, h = 90f, text = list.text, rich = RichTextCodec.encode(list), updatedAt = 1))
        }
        open(nb)
        val e = editor(nb)
        val page = pages(nb).first().id
        val id = stored(page).single().id
        rule.runOnUiThread { e.selectTool(e.tool.pick(ToolKind.TEXT)); e.ui.openText(TextTap(e, id, 200f, 150f)) }
        rule.waitUntil(5_000) { rule.runOnUiThread { RichEditors.current?.view != null } }
        type(" сегодня")
        rule.runOnUiThread { e.onText(Offset(200f + 24f, 150f + 16f)) }
        assertTrue("the editor has the tick", rule.runOnUiThread { RichEditors.current!!.model.para(0).checked })
        // «Готово» stores what the editor holds, the tick with it
        rule.onNodeWithTag("text-block-done").performClick()
        rule.waitUntil(5_000) { stored(page).single().text.endsWith("сегодня") }
        val r = stored(page).single().let { RichTextCodec.decode(it.text, it.rich) }
        assertTrue(r.para(0).checked)
        assertEquals(false, r.para(1).checked)
    }

    @Test
    fun aFieldOfTheScreenKeepsItsKeys() {
        val nb = seed()
        var typed by mutableStateOf("")
        open(nb) { BasicTextField(typed, { typed = it }, Modifier.testTag("other-field")) }
        val e = editor(nb)
        rule.onNodeWithTag("other-field").performClick()
        rule.waitForIdle()
        key(KeyEvent.KEYCODE_3)
        key(KeyEvent.KEYCODE_PAGE_DOWN)
        key(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        assertEquals("a digit in a field picks no tool", ToolKind.PEN, rule.runOnUiThread { e.tool.kind })
    }

    @Test
    fun theToolComesBackUnlessPinned() {
        val nb = seed()
        open(nb)
        val e = editor(nb)
        rule.runOnUiThread { e.selectTool(e.tool.pick(ToolKind.TEXT)); e.onText(Offset(300f, 300f)) }
        type("раз")
        rule.onNodeWithTag("text-block-done").performClick()
        rule.waitUntil(5_000) { rule.runOnUiThread { e.tool.kind } == ToolKind.PEN }

        settings.textPinned = true
        rule.runOnUiThread { e.selectTool(e.tool.pick(ToolKind.TEXT)); e.onText(Offset(300f, 500f)) }
        type("два")
        // a tap on a free place while typing: this block is stored and another one starts there
        rule.runOnUiThread { e.onText(Offset(300f, 700f)) }
        type("три")
        rule.onNodeWithTag("text-block-done").performClick()
        val page = pages(nb).first().id
        rule.waitUntil(5_000) { stored(page).map { it.text }.toSet() == setOf("раз", "два", "три") }
        assertEquals(ToolKind.TEXT, rule.runOnUiThread { e.tool.kind })
    }

    @Test
    fun aTypedPageGoesOnToTheNext() {
        val nb = seed()
        open(nb)
        menu("menu-type-page")
        rule.waitUntil(5_000) { rule.runOnUiThread { RichEditors.current?.view != null } }
        val long = (1..120).joinToString("\n") { "Строка конспекта номер $it" }
        rule.runOnUiThread { RichEditors.current!!.view!!.setText(long) }
        rule.onNodeWithTag("text-block-done").performClick()
        // a sheet holds some 30 of these lines: they go on over the next pages, made as they are needed
        fun columns() = pages(nb).map { p -> stored(p.id).singleOrNull() }
        rule.waitUntil(10_000) { columns().let { c -> c.size >= 3 && c.all { it != null } && c.joinToString("\n") { it!!.text } == long } }
        for (c in columns()) assertTrue(RichTextCodec.decode(c!!.text, c.rich).column)
    }

    @Test
    fun keyboardShortcuts() {
        val nb = seed()
        open(nb)
        val e = editor(nb)
        // 2: the second tool of the bar (the marker)
        assertTrue(key(KeyEvent.KEYCODE_2))
        assertEquals(ToolKind.MARKER, rule.runOnUiThread { e.tool.kind })
        assertTrue(key(KeyEvent.KEYCODE_SLASH, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON))
        rule.waitUntilAtLeastOneExists(hasTestTag("hotkeys-help"), 5_000)
        rule.onNodeWithTag("hotkeys-help").assertExists()
        // Ctrl+N adds a page
        key(KeyEvent.KEYCODE_N, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        rule.waitUntil(5_000) { pages(nb).size == 2 }
        // Esc leaves a text block, storing it
        rule.runOnUiThread { e.ui.openText(TextTap(e, null, 300f, 300f)) }
        type("Esc")
        assertTrue(key(KeyEvent.KEYCODE_ESCAPE))
        rule.waitUntilDoesNotExist(hasTestTag("text-editor"), 5_000)
        rule.waitUntil(5_000) { stored(pages(nb).first().id).map { it.text } == listOf("Esc") }
    }
}
