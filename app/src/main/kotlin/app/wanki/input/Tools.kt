package app.wanki.input

import app.wanki.ink.BrushKind
import app.wanki.ink.InkBrush
import app.wanki.ink.LineStyle
import app.wanki.ink.Smoothing
import kotlin.math.roundToInt

/**
 * [MASK] = «Скотч»: draws tape masks, [TEXT] puts text blocks where it taps (page objects, on notebook pages), [SPACE] =
 * «Вставить место»: moves what is below a line.
 */
enum class ToolKind { PEN, MARKER, HIGHLIGHTER, ERASER, LASSO, MASK, TEXT, SPACE;

    /** Leaves ink: it has a colour, a width and an opacity. */
    val draws: Boolean get() = this == PEN || this == MARKER || this == HIGHLIGHTER
    /** Text blocks are written in the pen's colour. */
    val hasColor: Boolean get() = draws || this == TEXT
}

/** What is remembered of one pen: its colour and width ([ToolSelection] has them while it is selected) and how it writes. */
data class PenTraits(
    /** As they were when another pen was taken; null: never left. */
    val color: Int? = null,
    val size: Float? = null,
    val pressure: Float = InkBrush.DEFAULT_PRESSURE,
    val sharpness: Float = 0f,
    val smoothing: Smoothing = Smoothing.OFF,
    /** The direction of a flat nib ([InkBrush.angle]). */
    val angle: Int = InkBrush.AUTO_ANGLE,
    val style: LineStyle = LineStyle.SOLID,
    /** The quick colours of this pen; null: the common ones. */
    val slots: List<Int>? = null,
) {
    companion object {
        /** How [kind] writes unless set otherwise. */
        fun usual(kind: BrushKind): PenTraits = when (kind) {
            BrushKind.BRUSH -> PenTraits(sharpness = 0.5f)
            BrushKind.CALLIGRAPHY -> PenTraits(angle = BrushFamilies.CALLIGRAPHY_ANGLE)
            else -> PenTraits()
        }
    }
}

/** What the toolbar has selected. The pen's eraser end always erases, its side button does what the settings say ([PenButton]). */
data class ToolSelection(
    val kind: ToolKind = ToolKind.PEN,
    val color: Int = DEFAULT_INK,
    /** Brush width in world units. */
    val size: Float = 4f,
    /** Opacity of each tool that draws, 0..1. */
    val penOpacity: Float = 1f,
    val markerOpacity: Float = 1f,
    val highlighterOpacity: Float = HIGHLIGHT,
    /** The pen in hand with [ToolKind.PEN]: one of [PENS]. */
    val pen: BrushKind = BrushKind.PEN,
    /** What differs from [PenTraits.usual], by pen. */
    val pens: Map<BrushKind, PenTraits> = emptyMap(),
) {
    val isEraser: Boolean get() = kind == ToolKind.ERASER
    val isLasso: Boolean get() = kind == ToolKind.LASSO

    /** What the selected tool draws with (the pen, for a tool that does not draw). */
    val brushKind: BrushKind
        get() = when (kind) {
            ToolKind.MARKER -> BrushKind.MARKER
            ToolKind.HIGHLIGHTER -> BrushKind.HIGHLIGHTER
            else -> pen
        }

    val traits: PenTraits get() = traits(brushKind)
    private fun traits(k: BrushKind) = pens[k] ?: PenTraits.usual(k)

    /** The same tool writing as [change] says. */
    fun with(change: (PenTraits) -> PenTraits): ToolSelection = copy(pens = pens + (brushKind to change(traits)))

    /** The tool [to] (with the pen [pen]) in hand: every pen has the colour and the width it was left with. */
    fun pick(to: ToolKind, pen: BrushKind = this.pen): ToolSelection {
        if (to == kind && pen == this.pen) return this
        val left = if (kind.draws) pens + (brushKind to traits.copy(color = color, size = size)) else pens
        val next = copy(kind = to, pen = pen, pens = left)
        if (!to.draws) return next
        val own = next.traits
        return next.copy(color = own.color ?: color, size = own.size ?: size)
    }

    /** The opacity of [kind]. */
    val opacity: Float
        get() = when (kind) {
            ToolKind.MARKER -> markerOpacity
            ToolKind.HIGHLIGHTER -> highlighterOpacity.coerceAtMost(maxOpacity)
            else -> penOpacity
        }

    /** A highlighter that covers would hide the print of a PDF under it. */
    val maxOpacity: Float get() = if (kind == ToolKind.HIGHLIGHTER) HIGHLIGHT_MAX else 1f

    /** The same tool with another opacity. */
    fun withOpacity(o: Float): ToolSelection {
        val v = o.coerceIn(MIN_OPACITY, maxOpacity)
        return when (kind) {
            ToolKind.PEN -> copy(penOpacity = v)
            ToolKind.MARKER -> copy(markerOpacity = v)
            ToolKind.HIGHLIGHTER -> copy(highlighterOpacity = v)
            else -> this
        }
    }

    /** A colour was picked on the toolbar: a tool without colours gives way to the pen. */
    fun withColor(c: Int): ToolSelection = (if (kind.hasColor) this else pick(ToolKind.PEN)).copy(color = c)

    /** A colour that may be translucent (a HEX code with alpha): its transparency becomes the tool's. */
    fun withArgb(c: Int): ToolSelection {
        val t = withColor(c or 0xFF000000.toInt())
        val alpha = (c ushr 24) / 255f
        return if (alpha >= 1f) t else t.withOpacity(alpha)
    }

    fun withSize(s: Float): ToolSelection = copy(size = PenSize.snap(s))

    fun brush(): InkBrush = when (kind) {
        ToolKind.MARKER -> InkBrush(BrushKind.MARKER, translucent(opacity), size * 1.6f)
        ToolKind.HIGHLIGHTER -> InkBrush(BrushKind.HIGHLIGHTER, translucent(opacity), size * 5f, angle = traits.angle)
        else -> traits.let { t ->
            InkBrush(
                pen, translucent(penOpacity), size, t.style,
                if (pen.feelsPressure) t.pressure else InkBrush.DEFAULT_PRESSURE,
                if (pen.hasSharpness) t.sharpness else 0f,
                if (pen == BrushKind.CALLIGRAPHY) t.angle else InkBrush.AUTO_ANGLE,
            )
        }
    }

    private fun translucent(opacity: Float): Int = (color and 0x00FFFFFF) or ((opacity * 255).roundToInt().coerceIn(0, 255) shl 24)

    companion object {
        const val DEFAULT_INK = 0xFF1A1A1A.toInt()
        /** Opacity of the highlighter unless chosen. */
        const val HIGHLIGHT = 0.4f
        const val HIGHLIGHT_MAX = 0.6f
        const val MIN_OPACITY = 0.1f
        /** The pens of [ToolKind.PEN]. */
        val PENS = listOf(BrushKind.PEN, BrushKind.BALLPOINT, BrushKind.BRUSH, BrushKind.PENCIL, BrushKind.CALLIGRAPHY)
        val PALETTE = listOf(
            DEFAULT_INK, 0xFF5F6368.toInt(), 0xFF1E5BD8.toInt(), 0xFFD23C3C.toInt(),
            0xFF2E9E5B.toInt(), 0xFFE0A100.toInt(), 0xFF8E44AD.toInt(), 0xFFE67E22.toInt(),
        )
        val SIZES = listOf(1.5f, 2.5f, 4f, 7f, 11f)
    }
}

/** The widths of pens: steps of a tenth. Pure. */
object PenSize {
    const val MIN = 0.3f
    const val MAX = 20f

    fun snap(s: Float): Float = ((s * 10).roundToInt() / 10f).coerceIn(MIN, MAX)
}

/**
 * "KIND:color:size:pen:marker:highlighter:PEN:pens" (pen, marker, highlighter: opacities; pens: see [encodeTraits], joined by ";");
 * the colour is stored as a signed int. The last two are left out while every pen is as usual.
 */
fun ToolSelection.encode(): String {
    val base = "${kind.name}:$color:$size:$penOpacity:$markerOpacity:$highlighterOpacity"
    if (pen == BrushKind.PEN && pens.isEmpty()) return base
    return base + ":${pen.name}:" + pens.entries.joinToString(";") { (k, t) -> "${k.name}," + encodeTraits(t) }
}

/** Inverse of [encode]; a selection stored before opacities or pens has the usual ones, anything unreadable gives the default selection. */
fun ToolSelection.Companion.decode(s: String?): ToolSelection {
    val parts = s?.split(':') ?: return ToolSelection()
    if (parts.size != 3 && parts.size != 6 && parts.size != 8) return ToolSelection()
    val kind = ToolKind.entries.firstOrNull { it.name == parts[0] } ?: return ToolSelection()
    val color = parts[1].toIntOrNull() ?: return ToolSelection()
    val size = parts[2].toFloatOrNull()?.takeIf { it.isFinite() && it > 0f } ?: return ToolSelection()
    fun opacity(i: Int, usual: Float) = parts.getOrNull(i)?.toFloatOrNull()?.takeIf { it in MIN_OPACITY..1f } ?: usual
    val pen = PENS.firstOrNull { it.name == parts.getOrNull(6) } ?: BrushKind.PEN
    val pens = LinkedHashMap<BrushKind, PenTraits>()
    for (p in parts.getOrNull(7).orEmpty().split(';')) {
        val k = BrushKind.entries.firstOrNull { it.name == p.substringBefore(',') } ?: continue
        pens[k] = decodeTraits(p.substringAfter(',', ""), k) ?: continue
    }
    return ToolSelection(kind, color, size, opacity(3, 1f), opacity(4, 1f), opacity(5, HIGHLIGHT), pen, pens)
}

/** "color,size,pressure,sharpness,smoothing,angle,style,slots": "-" where there is none, slots joined by "+". */
internal fun encodeTraits(t: PenTraits): String = listOf(
    t.color ?: "-", t.size ?: "-", t.pressure, t.sharpness, t.smoothing.name, t.angle, t.style.name, t.slots?.joinToString("+") ?: "-",
).joinToString(",")

/** Inverse of [encodeTraits]; what cannot be read is as usual for [kind], null when nothing can. */
internal fun decodeTraits(s: String, kind: BrushKind): PenTraits? {
    val p = s.split(',')
    if (p.size < 8) return null
    val usual = PenTraits.usual(kind)
    fun share(i: Int, or: Float) = p[i].toFloatOrNull()?.takeIf { it in 0f..1f } ?: or
    return PenTraits(
        p[0].toIntOrNull(), p[1].toFloatOrNull()?.takeIf { it.isFinite() && it > 0f },
        share(2, usual.pressure), share(3, usual.sharpness),
        Smoothing.entries.firstOrNull { it.name == p[4] } ?: usual.smoothing,
        p[5].toIntOrNull()?.takeIf { it in -1..179 } ?: usual.angle,
        LineStyle.entries.firstOrNull { it.name == p[6] } ?: usual.style,
        p[7].split('+').mapNotNull { it.toIntOrNull() }.takeIf { it.isNotEmpty() },
    )
}

/** Which kind of ink surface a remembered tool belongs to. */
enum class InkSection { NOTEBOOK, DIARY, BOARD, NOTE;
    companion object {
        fun ofNotebookKind(kind: String): InkSection = entries.firstOrNull { it.name == kind } ?: NOTEBOOK
    }
}
