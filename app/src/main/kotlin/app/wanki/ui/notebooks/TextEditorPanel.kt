package app.wanki.ui.notebooks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.insertTextAtCursor
import androidx.compose.ui.semantics.requestFocus
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.wanki.R
import app.wanki.data.Settings
import app.wanki.input.ParaKind
import app.wanki.input.RichText
import app.wanki.input.SpanKind
import app.wanki.input.TextAlign
import app.wanki.input.TextFont
import app.wanki.ui.common.AppBar
import app.wanki.ui.common.AppMenu
import app.wanki.ui.theme.AppTheme

/** Text block sizes in world units: «Мелкий», «Обычный», «Крупный». */
val TextBlockSizes = listOf("Мелкий" to 24f, "Обычный" to 32f, "Крупный" to 48f)

/** Colours of letters offered (fixed: they are drawn on paper, which stays light). */
private val TextColors = listOf(0xFF202124, 0xFF1E5BD8, 0xFFD23C3C, 0xFF2E9E5B, 0xFFE8710A, 0xFF8E44AD).map { it.toInt() }
/** Colours to mark text with, translucent like a highlighter. */
private val MarkColors = listOf(0x80FFEB3B, 0x8066BB6A, 0x80F48FB1, 0x8064B5F6).map { it.toInt() }

/**
 * The editor of the text block [tap] under the page: the formatting bar and the text (an EditText, [RichEditor]). [onDone]
 * stores and closes it. While it is open a tap of the «Текст» tool on another place stores this block and starts that one.
 */
@Composable
internal fun TextEditorPanel(tap: TextTap, settings: Settings, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val page = tap.page
    val density = LocalDensity.current
    val editor = remember(tap) {
        val o = tap.id?.let { id -> page.layer.objects.firstOrNull { it.id == id } }
        // the usual 32 world units are 18 sp in the editor
        val pxPerUnit = 18f * density.density * density.fontScale / 32f
        RichEditor(o?.richText ?: RichText("", column = tap.column), o?.textSize ?: 32f, o?.color ?: page.tool.color, pxPerUnit)
    }
    DisposableEffect(tap, editor) {
        tap.read = { Triple(editor.result(), editor.size, editor.color) }
        RichEditors.current = editor
        onDispose {
            if (RichEditors.current === editor) RichEditors.current = null
            // the screen went away with the block open: what was typed is kept
            if (page.ui.textTap === tap) {
                page.ui.textTap = null
                tap.commit()
            }
            tap.read = null
        }
    }
    AppBar(modifier.fillMaxWidth().imePadding().testTag("text-editor"), shape = RectangleShape) {
        Column {
            FormatBar(editor, settings, onDone)
            val paper = AppTheme.tokens.page.paper
            // read with every edit, so tests (and accessibility) see the text
            val shown = editor.rev.let { editor.view?.text?.toString().orEmpty() }
            AndroidView(
                factory = { ctx ->
                    RichEditText(ctx).also { v ->
                        editor.attach(v)
                        v.setPadding(24, 16, 24, 16)
                    }
                },
                modifier = Modifier
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .fillMaxWidth()
                    .heightIn(min = 56.dp, max = 220.dp)
                    .background(paper, MaterialTheme.shapes.small)
                    .border(AppTheme.tokens.border ?: androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), MaterialTheme.shapes.small)
                    .semantics {
                        contentDescription = "Текст блока"
                        editableText = AnnotatedString(shown)
                        focused = editor.focused
                        setText { t -> editor.view?.setText(t.text); true }
                        insertTextAtCursor { t ->
                            editor.view?.let { v ->
                                val a = v.selectionStart.coerceAtLeast(0)
                                val b = v.selectionEnd.coerceAtLeast(0)
                                v.text.replace(minOf(a, b), maxOf(a, b), t.text)
                            }
                            true
                        }
                        requestFocus { editor.view?.requestFocus() ?: false }
                    }
                    .testTag("text-block-field"),
            )
        }
    }
}

@Composable
private fun FormatBar(editor: RichEditor, settings: Settings, onDone: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val rev = editor.rev // the buttons follow the selection
    val para = editor.paragraph()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) { FormatButtons(editor, settings, para) }
        // always in reach, however far the buttons are scrolled
        TextButton(onClick = onDone, modifier = Modifier.padding(end = 4.dp).testTag("text-block-done")) { Text("Готово") }
    }
}

@Composable
private fun FormatButtons(editor: RichEditor, settings: Settings, para: app.wanki.input.ParaStyle) {
    var pinned by remember { mutableStateOf(settings.textPinned) }
    IconToggleButton(pinned, { pinned = it; settings.textPinned = it }, modifier = Modifier.testTag("text-pin")) {
        Icon(
            painterResource(if (pinned) R.drawable.ic_keep else R.drawable.ic_keep_off),
            contentDescription = if (pinned) "Текстовый инструмент закреплён" else "Закрепить текстовый инструмент",
        )
    }
    Divider()
    TextBlockSizes.forEach { (label, s) ->
        FilterChip(editor.size == s, { editor.size(s) }, { Text(label) }, modifier = Modifier.padding(horizontal = 2.dp).testTag("text-size-${s.toInt()}"))
    }
    Divider()
    Toggle(R.drawable.ic_format_bold, "Жирный (Ctrl+B)", "fmt-bold", editor.isOn(SpanKind.BOLD)) { editor.toggle(SpanKind.BOLD) }
    Toggle(R.drawable.ic_format_italic, "Курсив (Ctrl+I)", "fmt-italic", editor.isOn(SpanKind.ITALIC)) { editor.toggle(SpanKind.ITALIC) }
    Toggle(R.drawable.ic_format_underlined, "Подчёркнутый (Ctrl+U)", "fmt-underline", editor.isOn(SpanKind.UNDERLINE)) { editor.toggle(SpanKind.UNDERLINE) }
    Toggle(R.drawable.ic_format_strikethrough, "Зачёркнутый", "fmt-strike", editor.isOn(SpanKind.STRIKE)) { editor.toggle(SpanKind.STRIKE) }
    ColorMenu(R.drawable.ic_format_color_text, "Цвет текста", "fmt-color", TextColors, editor.valueOf(SpanKind.COLOR)) { editor.setValue(SpanKind.COLOR, it) }
    ColorMenu(R.drawable.ic_ink_highlighter, "Выделение цветом", "fmt-highlight", MarkColors, editor.valueOf(SpanKind.HIGHLIGHT)) { editor.setValue(SpanKind.HIGHLIGHT, it) }
    Plain(R.drawable.ic_text_decrease, "Мельче", "fmt-smaller") { editor.sizeStep(up = false) }
    Plain(R.drawable.ic_text_increase, "Крупнее", "fmt-larger") { editor.sizeStep(up = true) }
    Choice(R.drawable.ic_font_download, "Шрифт", "fmt-font", TextFont.entries.map { it.label to (it == editor.font) }) { editor.font(TextFont.entries[it]) }
    Divider()
    val heads = listOf(ParaKind.BODY, ParaKind.H1, ParaKind.H2, ParaKind.H3)
    Choice(R.drawable.ic_title, "Заголовок", "fmt-heading", heads.map { it.label to (para.kind == it) }) { i ->
        if (heads[i] == ParaKind.BODY) { if (para.kind.heading) editor.paraKind(para.kind) } else editor.paraKind(heads[i])
    }
    Toggle(R.drawable.ic_format_list_bulleted, "Маркированный список", "fmt-bullets", para.kind == ParaKind.BULLET) { editor.paraKind(ParaKind.BULLET) }
    Toggle(R.drawable.ic_format_list_numbered, "Нумерованный список", "fmt-numbers", para.kind == ParaKind.NUMBER) { editor.paraKind(ParaKind.NUMBER) }
    Toggle(R.drawable.ic_checklist, "Чек-лист", "fmt-checklist", para.kind == ParaKind.CHECK) { editor.paraKind(ParaKind.CHECK) }
    Plain(R.drawable.ic_format_indent_decrease, "Уменьшить отступ (Shift+Tab)", "fmt-outdent") { editor.indent(-1) }
    Plain(R.drawable.ic_format_indent_increase, "Увеличить отступ (Tab)", "fmt-indent") { editor.indent(1) }
    val alignIcon = when (para.align) {
        TextAlign.START -> R.drawable.ic_format_align_left
        TextAlign.CENTER -> R.drawable.ic_format_align_center
        TextAlign.END -> R.drawable.ic_format_align_right
        TextAlign.JUSTIFY -> R.drawable.ic_format_align_justify
    }
    Choice(alignIcon, "Выравнивание", "fmt-align", TextAlign.entries.map { it.label to (it == para.align) }) { editor.align(TextAlign.entries[it]) }
    Choice(
        R.drawable.ic_format_line_spacing, "Межстрочный интервал", "fmt-spacing",
        RichEditor.SPACINGS.map { "%.2f".format(it / 100f).trimEnd('0').trimEnd('.', ',') to (it == editor.spacing) },
    ) { editor.spacing(RichEditor.SPACINGS[it]) }
    Plain(R.drawable.ic_format_clear, "Очистить форматирование", "fmt-clear") { editor.clearFormatting() }
}

@Composable
private fun Divider() = VerticalDivider(Modifier.heightIn(max = 24.dp).padding(horizontal = 4.dp))

@Composable
private fun Toggle(icon: Int, label: String, tag: String, on: Boolean, onClick: () -> Unit) {
    IconToggleButton(on, { onClick() }, modifier = Modifier.testTag(tag)) { Icon(painterResource(icon), contentDescription = label) }
}

@Composable
private fun Plain(icon: Int, label: String, tag: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.testTag(tag)) { Icon(painterResource(icon), contentDescription = label) }
}

/** A button with a menu of [options] (label, chosen); [onPick] gets the index. */
@Composable
private fun Choice(icon: Int, label: String, tag: String, options: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag(tag)) { Icon(painterResource(icon), contentDescription = label) }
        AppMenu(open, { open = false }) {
            options.forEachIndexed { i, (text, chosen) ->
                DropdownMenuItem(
                    text = { Text((if (chosen) "✓ " else "") + text) },
                    onClick = { open = false; onPick(i) },
                    modifier = Modifier.testTag("$tag-$i"),
                )
            }
        }
    }
}

/** A colour button: swatches and «Без цвета». */
@Composable
private fun ColorMenu(icon: Int, label: String, tag: String, colors: List<Int>, current: Int?, onPick: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag(tag)) {
            Box(contentAlignment = Alignment.BottomCenter) {
                Icon(painterResource(icon), contentDescription = label)
                if (current != null) Box(Modifier.width(18.dp).heightIn(min = 3.dp, max = 3.dp).background(Color(current)))
            }
        }
        AppMenu(open, { open = false }) {
            Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                colors.forEachIndexed { i, c ->
                    IconButton(onClick = { open = false; onPick(c) }, modifier = Modifier.testTag("$tag-$i")) {
                        Box(
                            Modifier.size(28.dp).background(Color(c), CircleShape)
                                .border(if (c == current) 3.dp else 1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                        )
                    }
                }
            }
            DropdownMenuItem(text = { Text("Без цвета") }, onClick = { open = false; onPick(null) }, modifier = Modifier.testTag("$tag-none"))
        }
    }
}
