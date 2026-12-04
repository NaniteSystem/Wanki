package app.wanki.input

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.text.Layout
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.AlignmentSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.MetricAffectingSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import kotlin.math.ceil

// The text block's formatting as android.text spans: the page, the PDF export and the editor (an EditText) draw the same.
// The editor reads back only these classes, never spans an input method or the spell checker put in.

/** A character style of a [RichText] in an Editable. */
sealed interface RichSpan {
    val kind: SpanKind
    val value: Int get() = 0
}

class BoldSpan : StyleSpan(Typeface.BOLD), RichSpan { override val kind get() = SpanKind.BOLD }
class ItalicSpan : StyleSpan(Typeface.ITALIC), RichSpan { override val kind get() = SpanKind.ITALIC }
class LineUnderSpan : UnderlineSpan(), RichSpan { override val kind get() = SpanKind.UNDERLINE }
class LineThroughSpan : StrikethroughSpan(), RichSpan { override val kind get() = SpanKind.STRIKE }
class InkColorSpan(color: Int) : ForegroundColorSpan(color), RichSpan {
    override val kind get() = SpanKind.COLOR
    override val value get() = foregroundColor
}
class MarkColorSpan(color: Int) : BackgroundColorSpan(color), RichSpan {
    override val kind get() = SpanKind.HIGHLIGHT
    override val value get() = backgroundColor
}
class SizeSpan(val percent: Int) : RelativeSizeSpan(percent / 100f), RichSpan {
    override val kind get() = SpanKind.SIZE
    override val value get() = percent
}
class FontSpan(val font: TextFont) : MetricAffectingSpan(), RichSpan {
    override val kind get() = SpanKind.FONT
    override val value get() = font.ordinal
    override fun updateMeasureState(p: TextPaint) = apply(p)
    override fun updateDrawState(p: TextPaint) = apply(p)
    private fun apply(p: TextPaint) {
        val style = p.typeface?.style ?: Typeface.NORMAL
        p.typeface = Typeface.create(typefaceOf(font), style)
    }
}

/** A span of [kind] with [value], as the editor puts it in. */
fun richSpan(kind: SpanKind, value: Int = 0): RichSpan = when (kind) {
    SpanKind.BOLD -> BoldSpan()
    SpanKind.ITALIC -> ItalicSpan()
    SpanKind.UNDERLINE -> LineUnderSpan()
    SpanKind.STRIKE -> LineThroughSpan()
    SpanKind.COLOR -> InkColorSpan(value)
    SpanKind.HIGHLIGHT -> MarkColorSpan(value)
    SpanKind.SIZE -> SizeSpan(value)
    SpanKind.FONT -> FontSpan(TextFont.entries.getOrElse(value) { TextFont.SYSTEM })
}

fun typefaceOf(font: TextFont): Typeface = when (font) {
    TextFont.SYSTEM -> Typeface.DEFAULT
    TextFont.SERIF -> Typeface.SERIF
    TextFont.MONO -> Typeface.MONOSPACE
    TextFont.CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    TextFont.HAND -> Typeface.create("casual", Typeface.NORMAL)
}

/** The spans that come from a paragraph's style; the editor puts them in again after every edit. */
sealed interface ParaSpan

/** A heading's size and weight. */
class HeadingSpan(private val scale: Float) : MetricAffectingSpan(), ParaSpan {
    override fun updateMeasureState(p: TextPaint) = apply(p)
    override fun updateDrawState(p: TextPaint) = apply(p)
    private fun apply(p: TextPaint) {
        p.textSize *= scale
        p.isFakeBoldText = p.typeface?.isBold != true
    }
}

class ParaAlignSpan(align: Layout.Alignment) : AlignmentSpan.Standard(align), ParaSpan

/**
 * A paragraph's indent and its list marker (bullet, number or checkbox) drawn in the margin of its first line.
 * [base] is the block's text size in the units drawn in.
 */
class MarkerSpan(val style: ParaStyle, val number: Int, private val base: Float) : LeadingMarginSpan, ParaSpan {
    override fun getLeadingMargin(first: Boolean): Int = ceil(marginOf(style, base)).toInt()

    override fun drawLeadingMargin(
        c: Canvas, p: Paint, x: Int, dir: Int, top: Int, baseline: Int, bottom: Int,
        text: CharSequence, start: Int, end: Int, first: Boolean, layout: Layout?,
    ) {
        if (!style.kind.list || text !is Spanned || text.getSpanStart(this) != start) return
        val scale = style.kind.scale
        val markerLeft = x + dir * style.indent * INDENT * base
        val w = MARKER * base
        val saved = p.style
        val savedColor = p.color
        when (style.kind) {
            ParaKind.CHECK -> {
                val s = 0.72f * base * scale
                val cy = baseline - s * 0.42f
                val l = if (dir > 0) markerLeft + (w - s) / 2 - base * 0.1f else markerLeft - (w + s) / 2 + base * 0.1f
                p.style = Paint.Style.STROKE
                p.strokeWidth = (base * 0.07f).coerceAtLeast(1f)
                c.drawRoundRect(l, cy - s / 2, l + s, cy + s / 2, s * 0.15f, s * 0.15f, p)
                if (style.checked) {
                    p.strokeWidth = (base * 0.1f).coerceAtLeast(1.5f)
                    p.strokeCap = Paint.Cap.ROUND
                    c.drawPath(Path().apply {
                        moveTo(l + s * 0.2f, cy)
                        lineTo(l + s * 0.42f, cy + s * 0.24f)
                        lineTo(l + s * 0.82f, cy - s * 0.26f)
                    }, p)
                }
            }
            else -> {
                p.style = Paint.Style.FILL
                val mark = if (style.kind == ParaKind.NUMBER) "$number." else RichText.bullet(style.indent)
                val tw = p.measureText(mark)
                val gap = base * 0.3f
                val at = if (dir > 0) markerLeft + w - gap - tw else markerLeft - w + gap
                c.drawText(mark, at, baseline.toFloat(), p)
            }
        }
        p.style = saved
        p.color = savedColor
    }

    companion object {
        /** One indent level, in text sizes. */
        const val INDENT = 1.5f
        /** The room of a list marker, in text sizes. */
        const val MARKER = 1.6f

        fun marginOf(style: ParaStyle, base: Float): Float =
            style.indent * INDENT * base + (if (style.kind.list) MARKER * base else 0f)
    }
}

/** Puts the paragraph spans of [paras] into [s] (the old ones taken out first); [base] is the text size drawn in. */
fun applyParaSpans(s: Spannable, paras: List<ParaStyle>, base: Float) {
    for (old in s.getSpans(0, s.length, ParaSpan::class.java)) s.removeSpan(old)
    val r = RichText(s.toString(), paras = paras)
    r.paragraphs().forEachIndexed { i, range ->
        val p = r.para(i)
        if (p.isDefault) return@forEachIndexed
        val start = range.first
        // a paragraph span covers its '\n'; the last paragraph's ends with the text (and grows with what is typed)
        val end = if (range.last + 1 < s.length) range.last + 2 else s.length
        val flags = if (end == s.length) Spanned.SPAN_INCLUSIVE_INCLUSIVE else Spanned.SPAN_PARAGRAPH
        if (p.kind.heading) s.setSpan(HeadingSpan(p.kind.scale), start, end, flags)
        if (p.indent > 0 || p.kind.list) s.setSpan(MarkerSpan(p, r.numberOf(i), base), start, end, flags)
        if (p.align != TextAlign.START && p.align != TextAlign.JUSTIFY) s.setSpan(ParaAlignSpan(alignmentOf(p.align)), start, end, flags)
    }
}

private fun alignmentOf(a: TextAlign): Layout.Alignment = when (a) {
    TextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
    TextAlign.END -> Layout.Alignment.ALIGN_OPPOSITE
    else -> Layout.Alignment.ALIGN_NORMAL
}

/** The character spans of [r] in [s] (which holds its text). */
fun applyCharSpans(s: Spannable, r: RichText) {
    for (span in r.spans) {
        if (span.end > s.length || span.isEmpty) continue
        s.setSpan(richSpan(span.kind, span.value), span.start, span.end, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
    }
}

/** The character spans the editor holds in [s], as a [RichText]'s. */
fun readCharSpans(s: Spanned): List<TextSpan> = s.getSpans(0, s.length, RichSpan::class.java).mapNotNull { span ->
    val a = s.getSpanStart(span)
    val b = s.getSpanEnd(span)
    if (b > a) TextSpan(a, b, span.kind, span.value) else null
}.let(RichText::merge)

/** Link colour on pages (fixed: pages stay paper-coloured in the dark theme). */
const val LINK_INK = 0xFF1A56C4.toInt()

/** [r] as text to lay out at the text size [base]; links ([PageLinks]) look like links when [links]. */
fun richSpannable(r: RichText, base: Float, links: Boolean = true): SpannableStringBuilder {
    val s = SpannableStringBuilder(r.text)
    applyCharSpans(s, r)
    applyParaSpans(s, r.paras, base)
    if (links) for (l in PageLinks.all(r.text)) {
        s.setSpan(ForegroundColorSpan(LINK_INK), l.start, l.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.setSpan(UnderlineSpan(), l.start, l.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return s
}

/** A text block's text with its formatting, laid out [width] wide (world units). */
fun richLayout(r: RichText, width: Float, textSize: Float, color: Int): StaticLayout {
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = textSize
        this.color = color
        typeface = typefaceOf(r.font)
    }
    val text = richSpannable(r, textSize)
    return StaticLayout.Builder.obtain(text, 0, text.length, paint, ceil(width).toInt().coerceAtLeast(1))
        .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(0f, r.spacing / 100f)
        .setJustificationMode(if (r.paras.any { it.align == TextAlign.JUSTIFY }) Layout.JUSTIFICATION_MODE_INTER_WORD else Layout.JUSTIFICATION_MODE_NONE)
        .setIncludePad(false)
        .build()
}

/** The layout of a text block as drawn: plain blocks as before formatting existed (with their links marked). */
fun blockLayout(o: PageObject): StaticLayout = richLayout(o.richText, o.w, o.textSize, o.color)

/** The paragraph whose checkbox is at ([x], [y]) of text block [o] (world units); null when there is none there. */
fun checkboxAt(o: PageObject, x: Float, y: Float): Int? {
    val r = o.richText
    if (r.paras.none { it.kind == ParaKind.CHECK }) return null
    val (px, py) = o.unturned(x, y)
    val layout = blockLayout(o)
    val ly = py - o.y
    val lx = px - o.x
    r.paragraphs().forEachIndexed { i, range ->
        val p = r.para(i)
        if (p.kind != ParaKind.CHECK) return@forEachIndexed
        val line = layout.getLineForOffset(range.first)
        val top = layout.getLineTop(line) - o.textSize * 0.2f
        val bottom = layout.getLineBottom(line) + o.textSize * 0.2f
        val rtl = layout.getParagraphDirection(line) == Layout.DIR_RIGHT_TO_LEFT
        val from = p.indent * MarkerSpan.INDENT * o.textSize
        val to = from + MarkerSpan.MARKER * o.textSize
        val inX = if (!rtl) lx in from - o.textSize * 0.3f..to else (o.w - lx) in from - o.textSize * 0.3f..to
        if (ly in top..bottom && inX) return i
    }
    return null
}
