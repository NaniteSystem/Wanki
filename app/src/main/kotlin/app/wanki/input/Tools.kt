package app.wanki.input

import app.wanki.ink.BrushKind
import app.wanki.ink.InkBrush
import kotlin.math.roundToInt

/** [MASK] = «Скотч»: draws tape masks, [TEXT] puts text blocks where it taps (page objects, on notebook pages). */
enum class ToolKind { PEN, MARKER, HIGHLIGHTER, ERASER, LASSO, MASK, TEXT;

    /** Leaves ink: it has a colour, a width and an opacity. */
    val draws: Boolean get() = this == PEN || this == MARKER || this == HIGHLIGHTER
    /** Text blocks are written in the pen's colour. */
    val hasColor: Boolean get() = draws || this == TEXT
}

/** What the toolbar has selected. The pen's eraser end and its side button always erase. */
data class ToolSelection(
    val kind: ToolKind = ToolKind.PEN,
    val color: Int = DEFAULT_INK,
    /** Brush width in world units. */
    val size: Float = 4f,
    /** Opacity of each tool that draws, 0..1. */
    val penOpacity: Float = 1f,
    val markerOpacity: Float = 1f,
    val highlighterOpacity: Float = HIGHLIGHT,
) {
    val isEraser: Boolean get() = kind == ToolKind.ERASER
    val isLasso: Boolean get() = kind == ToolKind.LASSO

    /** The opacity of [kind]. */
    val opacity: Float
        get() = when (kind) {
            ToolKind.MARKER -> markerOpacity
            ToolKind.HIGHLIGHTER -> highlighterOpacity
            else -> penOpacity
        }

    /** The same tool with another opacity. */
    fun withOpacity(o: Float): ToolSelection {
        val v = o.coerceIn(MIN_OPACITY, 1f)
        return when (kind) {
            ToolKind.PEN -> copy(penOpacity = v)
            ToolKind.MARKER -> copy(markerOpacity = v)
            ToolKind.HIGHLIGHTER -> copy(highlighterOpacity = v)
            else -> this
        }
    }

    /** A colour was picked on the toolbar: a tool without colours gives way to the pen. */
    fun withColor(c: Int): ToolSelection = copy(color = c, kind = if (kind.hasColor) kind else ToolKind.PEN)

    fun brush(): InkBrush = when (kind) {
        ToolKind.MARKER -> InkBrush(BrushKind.MARKER, translucent(markerOpacity), size * 1.6f)
        ToolKind.HIGHLIGHTER -> InkBrush(BrushKind.HIGHLIGHTER, translucent(highlighterOpacity), size * 5f)
        else -> InkBrush(BrushKind.PEN, translucent(penOpacity), size)
    }

    private fun translucent(opacity: Float): Int = (color and 0x00FFFFFF) or ((opacity * 255).roundToInt().coerceIn(0, 255) shl 24)

    companion object {
        const val DEFAULT_INK = 0xFF1A1A1A.toInt()
        /** Opacity of the highlighter unless chosen. */
        const val HIGHLIGHT = 0.4f
        const val MIN_OPACITY = 0.1f
        val PALETTE = listOf(
            DEFAULT_INK, 0xFF5F6368.toInt(), 0xFF1E5BD8.toInt(), 0xFFD23C3C.toInt(),
            0xFF2E9E5B.toInt(), 0xFFE0A100.toInt(), 0xFF8E44AD.toInt(), 0xFFE67E22.toInt(),
        )
        val SIZES = listOf(1.5f, 2.5f, 4f, 7f, 11f)
    }
}

/** "KIND:color:size:pen:marker:highlighter" (the last three: opacities); the colour is stored as a signed int. */
fun ToolSelection.encode(): String = "${kind.name}:$color:$size:$penOpacity:$markerOpacity:$highlighterOpacity"

/** Inverse of [encode]; a selection stored before opacities has the usual ones, anything unreadable gives the default selection. */
fun ToolSelection.Companion.decode(s: String?): ToolSelection {
    val parts = s?.split(':') ?: return ToolSelection()
    if (parts.size != 3 && parts.size != 6) return ToolSelection()
    val kind = ToolKind.entries.firstOrNull { it.name == parts[0] } ?: return ToolSelection()
    val color = parts[1].toIntOrNull() ?: return ToolSelection()
    val size = parts[2].toFloatOrNull()?.takeIf { it.isFinite() && it > 0f } ?: return ToolSelection()
    fun opacity(i: Int, usual: Float) = parts.getOrNull(i)?.toFloatOrNull()?.takeIf { it in MIN_OPACITY..1f } ?: usual
    return ToolSelection(kind, color, size, opacity(3, 1f), opacity(4, 1f), opacity(5, HIGHLIGHT))
}

/** Which kind of ink surface a remembered tool belongs to. */
enum class InkSection { NOTEBOOK, DIARY, BOARD, NOTE;
    companion object {
        fun ofNotebookKind(kind: String): InkSection = entries.firstOrNull { it.name == kind } ?: NOTEBOOK
    }
}
