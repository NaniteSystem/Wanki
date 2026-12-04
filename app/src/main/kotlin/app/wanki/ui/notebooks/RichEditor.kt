package app.wanki.ui.notebooks

import android.annotation.SuppressLint
import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.util.TypedValue
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.wanki.input.MarkdownShortcuts
import app.wanki.input.MarkerSpan
import app.wanki.input.ParaKind
import app.wanki.input.ParaStyle
import app.wanki.input.RichSpan
import app.wanki.input.RichText
import app.wanki.input.SpanKind
import app.wanki.input.TextAlign
import app.wanki.input.TextFont
import app.wanki.input.applyCharSpans
import app.wanki.input.applyParaSpans
import app.wanki.input.readCharSpans
import app.wanki.input.richSpan
import app.wanki.input.typefaceOf

/** The text editor's widget; tells when its selection moves. */
internal class RichEditText(context: Context) : EditText(context) {
    var onSelection: (() -> Unit)? = null

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        onSelection?.invoke()
    }
}

/**
 * The text of a text block being typed: the widget ([RichEditText], an EditText — so the system's spell checker and the
 * keyboards work as everywhere) holds the text and the character spans ([RichSpan]); the paragraphs' styles are kept beside
 * it in [model] and drawn into it again after every edit. Markdown shortcuts ([MarkdownShortcuts]) are applied as they are
 * typed. [size] is the block's text size (world units), drawn [pxPerUnit] pixels per unit. Main thread.
 */
internal class RichEditor(initial: RichText, size: Float, var color: Int, private val pxPerUnit: Float) {
    /** The text and the paragraphs' styles (character spans are in the widget). */
    var model = RichText(initial.text, paras = initial.paras)
        private set
    var font by mutableStateOf(initial.font)
        private set
    var spacing by mutableIntStateOf(initial.spacing)
        private set
    val column = initial.column
    var size by mutableFloatStateOf(size)
        private set
    /** Moves when the text, the selection or a style changes: the toolbar reads it. */
    var rev by mutableIntStateOf(0)
        private set
    /** The widget has the focus (keys go to the text). */
    var focused by mutableStateOf(false)
        private set
    private val initialSpans = initial
    var view: RichEditText? = null
        private set

    private val base: Float get() = size * pxPerUnit

    /** What is typed now, with its formatting. */
    fun result(): RichText {
        val e = view?.text ?: return RichText(model.text, initialSpans.spans, model.paras, font, spacing, column).normalized()
        return RichText(e.toString(), readCharSpans(e), model.paras, font, spacing, column).normalized()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attach(v: RichEditText) {
        view = v
        v.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        v.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        v.isSingleLine = false
        v.setHorizontallyScrolling(false)
        v.hint = if (column) "Печатайте страницу…" else "Текст…"
        v.setTextColor(color)
        v.setHintTextColor((color and 0x00FFFFFF) or 0x66000000)
        v.background = null
        v.typeface = typefaceOf(font)
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, base)
        v.setLineSpacing(0f, spacing / 100f)
        val s = SpannableStringBuilder(initialSpans.text)
        applyCharSpans(s, initialSpans)
        applyParaSpans(s, model.paras, base)
        v.setText(s, android.widget.TextView.BufferType.EDITABLE)
        v.setSelection(v.text.length)
        v.addTextChangedListener(watcher)
        v.onSelection = { rev++ }
        v.setOnFocusChangeListener { _, has -> focused = has }
        v.setOnTouchListener { _, ev -> checkboxTouch(v, ev) }
        // the widget is not in a window yet: the focus and the keyboard once it is
        v.post {
            v.requestFocus()
            (v.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    // --- typing

    private var applying = false
    private var change: IntArray? = null
    /** The style of the paragraph a deleted '\n' started (a backspace at a paragraph's start). */
    private var joined: ParaStyle? = null

    private val watcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
            if (applying) return
            joined = if (count == 1 && after == 0 && s[start] == '\n') model.para(model.paragraphAt(start) + 1) else null
        }

        override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
            if (!applying) change = intArrayOf(start, before, count)
        }

        override fun afterTextChanged(e: Editable) {
            if (applying) return
            val (start, before, count) = change ?: return
            change = null
            model = model.replaced(start, start + before, e.subSequence(start, start + count).toString())
            applying = true
            try {
                if (model.text != e.toString()) model = RichText(e.toString(), paras = model.paras).normalized()
                shortcuts(e, start, before, count)
                applyParaSpans(e, model.paras, base)
            } finally {
                applying = false
            }
            rev++
        }
    }

    /** Replaces [a] until [b] of the widget's text with [s], the model with it. */
    private fun edit(e: Editable, a: Int, b: Int, s: String) {
        e.replace(a, b, s)
        model = model.replaced(a, b, s)
    }

    private fun shortcuts(e: Editable, start: Int, before: Int, count: Int) {
        val v = view ?: return
        // a backspace at the start of a list item or heading makes it plain first
        val j = joined
        joined = null
        if (j != null && before == 1 && count == 0) {
            MarkdownShortcuts.backspaceAtStart(j)?.let { style ->
                edit(e, start, start, "\n")
                model = model.withPara(model.paragraphAt(start) + 1, style)
                v.setSelection(start + 1)
                return
            }
        }
        // one character more: the last one typed (a keyboard may give the whole word again with it)
        if (count - before != 1 || count == 0) return
        val at = start + count - 1
        when (e[at]) {
            '\n' -> {
                val p = model.paragraphAt(at)
                val empty = model.paragraphs()[p].first == at
                when (val r = MarkdownShortcuts.enter(model.para(p), empty)) {
                    is MarkdownShortcuts.Enter.Next -> model = model.withPara(p + 1, r.style)
                    is MarkdownShortcuts.Enter.Leave -> {
                        edit(e, at, at + 1, "")
                        model = model.withPara(p, r.style)
                    }
                }
            }
            ' ' -> {
                val p = model.paragraphAt(at)
                val from = model.paragraphs()[p].first
                MarkdownShortcuts.prefix(e.substring(from, at + 1), model.para(p).kind)?.let { prefix ->
                    edit(e, from, from + prefix.length, "")
                    model = model.withPara(p, model.para(p).copy(kind = prefix.kind, checked = prefix.checked))
                }
            }
            '*', '_', '~' -> MarkdownShortcuts.inline(e.toString(), at + 1)?.let { m ->
                edit(e, m.closeStart, m.closeStart + m.markLength, "")
                edit(e, m.openStart, m.openStart + m.markLength, "")
                // typing on after the closing mark is not in the style
                e.setSpan(richSpan(m.kind), m.contentStart, m.contentEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                v.setSelection(m.contentEnd)
            }
        }
    }

    // --- formatting

    private fun selection(): Pair<Int, Int> {
        val v = view ?: return 0 to 0
        val a = v.selectionStart.coerceAtLeast(0)
        val b = v.selectionEnd.coerceAtLeast(0)
        return minOf(a, b) to maxOf(a, b)
    }

    val hasSelection: Boolean get() = selection().let { (a, b) -> b > a }

    /** Whether the selection (or what is typed at the cursor) has [kind]. */
    fun isOn(kind: SpanKind): Boolean {
        val e = view?.text ?: return false
        val (a, b) = selection()
        if (a == b && e.getSpans(a, a, RichSpan::class.java).any { it.kind == kind && e.getSpanStart(it) == a && e.getSpanEnd(it) == a }) return true
        return RichText(e.toString(), readCharSpans(e)).has(kind, a, b)
    }

    /** The value of [kind] at the start of the selection; null: none. */
    fun valueOf(kind: SpanKind): Int? {
        val e = view?.text ?: return null
        val (a, b) = selection()
        val at = if (b > a) a else (a - 1).coerceAtLeast(0)
        return e.getSpans(at, at + 1, RichSpan::class.java).lastOrNull { it.kind == kind && e.getSpanStart(it) <= at && e.getSpanEnd(it) > at }?.value
    }

    fun toggle(kind: SpanKind) {
        val e = view?.text ?: return
        val (a, b) = selection()
        val on = !isOn(kind)
        cut(e, kind, a, b)
        if (on) e.setSpan(richSpan(kind), a, b, if (a == b) Spanned.SPAN_INCLUSIVE_INCLUSIVE else Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        rev++
    }

    /** [kind] with [value] on the selection (at the cursor: on what is typed next); null takes it off. */
    fun setValue(kind: SpanKind, value: Int?) {
        val e = view?.text ?: return
        val (a, b) = selection()
        cut(e, kind, a, b)
        if (value != null) e.setSpan(richSpan(kind, value), a, b, if (a == b) Spanned.SPAN_INCLUSIVE_INCLUSIVE else Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        rev++
    }

    /** The selection's letters a step larger or smaller. */
    fun sizeStep(up: Boolean) {
        val now = valueOf(SpanKind.SIZE) ?: 100
        val next = if (up) SIZE_STEPS.firstOrNull { it > now } ?: SIZE_STEPS.last() else SIZE_STEPS.lastOrNull { it < now } ?: SIZE_STEPS.first()
        setValue(SpanKind.SIZE, next.takeIf { it != 100 })
    }

    /** No character styles on the selection, its paragraphs plain. */
    fun clearFormatting() {
        val e = view?.text ?: return
        val (a, b) = selection()
        for (k in SpanKind.entries) cut(e, k, a, b)
        val (p0, p1) = paragraphs()
        model = model.mapParas(p0, p1) { ParaStyle.DEFAULT }
        redraw()
    }

    /** Takes [kind] off [a] until [b]; at a cursor, what is typed there next is without it. */
    private fun cut(e: Editable, kind: SpanKind, a: Int, b: Int) {
        for (sp in e.getSpans(a, b, RichSpan::class.java)) {
            if (sp.kind != kind) continue
            val s = e.getSpanStart(sp)
            val t = e.getSpanEnd(sp)
            val hit = if (a == b) (s < a && t >= a) || (s == a && t == a) || (s == a && t > a) else t > a && s < b
            if (!hit) continue
            e.removeSpan(sp)
            if (s < a) e.setSpan(richSpan(kind, sp.value), s, a, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (t > b) e.setSpan(richSpan(kind, sp.value), b, t, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        }
    }

    private fun paragraphs(): Pair<Int, Int> {
        val (a, b) = selection()
        return model.paragraphAt(a) to model.paragraphAt(b)
    }

    /** The style of the paragraph the cursor is in. */
    fun paragraph(): ParaStyle = model.para(paragraphs().first)

    /** The selected paragraphs become [kind], or plain when they all are already. */
    fun paraKind(kind: ParaKind) {
        val (p0, p1) = paragraphs()
        val all = (p0..p1).all { model.para(it).kind == kind }
        model = model.mapParas(p0, p1) { it.copy(kind = if (all) ParaKind.BODY else kind, checked = false) }
        redraw()
    }

    fun align(a: TextAlign) {
        val (p0, p1) = paragraphs()
        model = model.mapParas(p0, p1) { it.copy(align = a) }
        redraw()
    }

    fun indent(delta: Int) {
        val (p0, p1) = paragraphs()
        model = model.indent(p0, p1, delta)
        redraw()
    }

    /** The font of the selection, or of the whole block when nothing is selected. */
    fun font(f: TextFont) {
        if (hasSelection) {
            setValue(SpanKind.FONT, f.ordinal.takeIf { f != font })
            return
        }
        font = f
        view?.typeface = typefaceOf(f)
        rev++
    }

    fun spacing(percent: Int) {
        spacing = percent
        view?.setLineSpacing(0f, percent / 100f)
        rev++
    }

    fun size(s: Float) {
        size = s
        view?.setTextSize(TypedValue.COMPLEX_UNIT_PX, base)
        redraw()
    }

    private fun redraw() {
        val e = view?.text ?: return
        applying = true
        try {
            applyParaSpans(e, model.paras, base)
        } finally {
            applying = false
        }
        rev++
    }

    /** Ticks or unticks checklist paragraph [p] (a tap on the block on the page while it is open here). */
    fun toggleCheck(p: Int) {
        val style = model.para(p)
        if (style.kind != ParaKind.CHECK) return
        model = model.withPara(p, style.copy(checked = !style.checked))
        redraw()
    }

    /** A touch on a checklist item's box ticks or unticks it. */
    private fun checkboxTouch(v: RichEditText, ev: MotionEvent): Boolean {
        val layout = v.layout ?: return false
        if (ev.actionMasked != MotionEvent.ACTION_DOWN && ev.actionMasked != MotionEvent.ACTION_UP) return false
        val x = ev.x - v.totalPaddingLeft + v.scrollX
        val y = ev.y - v.totalPaddingTop + v.scrollY
        val line = layout.getLineForVertical(y.toInt())
        val p = model.paragraphAt(layout.getLineStart(line))
        val range = model.paragraphs().getOrNull(p) ?: return false
        val style = model.para(p)
        if (style.kind != ParaKind.CHECK || layout.getLineForOffset(range.first) != line) return false
        val from = style.indent * MarkerSpan.INDENT * base
        val lx = if (layout.getParagraphDirection(line) == Layout.DIR_RIGHT_TO_LEFT) layout.width - x else x
        if (lx < from || lx > from + MarkerSpan.MARKER * base) return false
        if (ev.actionMasked == MotionEvent.ACTION_UP) {
            model = model.withPara(p, style.copy(checked = !style.checked))
            redraw()
        }
        return true
    }

    companion object {
        /** Letter sizes of a selection, in percent of the block's. */
        val SIZE_STEPS = listOf(50, 75, 90, 100, 125, 150, 200, 300)
        /** Line spacings offered, in percent. */
        val SPACINGS = listOf(100, 115, 150, 200)
    }
}

/** The text editor on screen, for the keys of a physical keyboard. Main thread. */
internal object RichEditors {
    var current: RichEditor? = null
}
