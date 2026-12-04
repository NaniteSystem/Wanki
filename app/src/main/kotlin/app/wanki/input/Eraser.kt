package app.wanki.input

import app.wanki.ink.BrushKind
import app.wanki.ink.InkStroke
import app.wanki.data.PageObjectKind

/** Whether the eraser removes whole strokes it touches, only the part under it, or what is circled with it. */
enum class EraserMode { WHOLE, PARTIAL, AREA }

/** Eraser radius; [radiusDp] is on screen, whatever the zoom. */
enum class EraserSize(val radiusDp: Float) { S(8f), M(16f), L(32f) }

/** What the eraser takes: all ink, or only one thing. */
enum class EraserTarget { INK, HIGHLIGHTER, TAPE, PICTURES;

    val takesInk: Boolean get() = this == INK || this == HIGHLIGHTER

    fun takes(s: InkStroke): Boolean = when (this) {
        INK -> true
        HIGHLIGHTER -> s.brush.kind == BrushKind.HIGHLIGHTER
        TAPE, PICTURES -> false
    }

    fun takes(o: PageObject): Boolean = when (this) {
        INK, HIGHLIGHTER -> false
        TAPE -> o.kind == PageObjectKind.MASK
        PICTURES -> o.kind == PageObjectKind.IMAGE
    }
}

data class EraserSettings(
    val mode: EraserMode = EraserMode.PARTIAL,
    val size: EraserSize = EraserSize.M,
    val target: EraserTarget = EraserTarget.INK,
    /** The tool before the eraser is taken again once something is erased. */
    val back: Boolean = false,
) {
    companion object
}

/** "MODE:SIZE", e.g. `PARTIAL:M`; with ":TARGET:back" (0 or 1) when these are not the usual. */
fun EraserSettings.encode(): String =
    "${mode.name}:${size.name}" + if (target == EraserTarget.INK && !back) "" else ":${target.name}:${if (back) 1 else 0}"

/** Inverse of [encode]; anything unreadable gives the default. */
fun EraserSettings.Companion.decode(s: String?): EraserSettings {
    val parts = s?.split(':') ?: return EraserSettings()
    if (parts.size != 2 && parts.size != 4) return EraserSettings()
    val mode = EraserMode.entries.firstOrNull { it.name == parts[0] } ?: return EraserSettings()
    val size = EraserSize.entries.firstOrNull { it.name == parts[1] } ?: return EraserSettings()
    if (parts.size == 2) return EraserSettings(mode, size)
    val target = EraserTarget.entries.firstOrNull { it.name == parts[2] } ?: return EraserSettings()
    return EraserSettings(mode, size, target, parts[3] == "1")
}

/** Where the eraser is on screen while erasing: centre and radius in px. */
data class EraserCursor(val x: Float, val y: Float, val radius: Float)
