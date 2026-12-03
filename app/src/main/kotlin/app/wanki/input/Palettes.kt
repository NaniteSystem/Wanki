package app.wanki.input

/** A named set of colours. */
data class ColorPalette(val name: String, val colors: List<Int>)

/** The palettes of the colour choice: the built-in ones, then the user's. Pure. */
object Palettes {
    /** A palette of the user: so many colours at most, so many palettes. */
    const val MAX_COLORS = 16
    const val MAX_OWN = 12

    val BuiltIn: List<ColorPalette> = listOf(
        ColorPalette("Основные", ToolSelection.PALETTE),
        ColorPalette("Пастельные", colors(0x8FA3BF, 0xA7C7E7, 0x9ED2C6, 0xB5D99C, 0xF3D98B, 0xF5B895, 0xF0A6B5, 0xC9B1E0)),
        ColorPalette("Яркие", colors(0x000000, 0x0057FF, 0x00A3FF, 0x00B84A, 0xFFD400, 0xFF7A00, 0xFF1F3D, 0xD100C9)),
    )

    private fun colors(vararg rgb: Int) = rgb.map { it or 0xFF000000.toInt() }

    /** "name:color,color;…"; a name keeps no separators. */
    fun encode(own: List<ColorPalette>): String = own.joinToString(";") { clean(it.name) + ":" + it.colors.joinToString(",") }

    /** Inverse of [encode]; what cannot be read is left out. */
    fun decode(s: String): List<ColorPalette> = s.split(';').mapNotNull { p ->
        val name = p.substringBefore(':', "").trim()
        val colors = p.substringAfter(':', "").split(',').mapNotNull { it.toIntOrNull() }.take(MAX_COLORS)
        if (name.isEmpty() || colors.isEmpty()) null else ColorPalette(name, colors)
    }.take(MAX_OWN)

    fun clean(name: String): String = name.replace(Regex("[;:\\s]+"), " ").trim().take(24)

    /** A new palette of the user named «Мой набор N», with [first] in it. */
    fun added(own: List<ColorPalette>, first: Int): List<ColorPalette> {
        if (own.size >= MAX_OWN) return own
        val names = own.mapTo(HashSet()) { it.name }
        val n = generateSequence(1) { it + 1 }.first { "Мой набор $it" !in names }
        return own + ColorPalette("Мой набор $n", listOf(first))
    }

    /** [color] added to the palette [i] of the user (once). */
    fun with(own: List<ColorPalette>, i: Int, color: Int): List<ColorPalette> = own.mapIndexed { at, p ->
        if (at != i || color in p.colors || p.colors.size >= MAX_COLORS) p else p.copy(colors = p.colors + color)
    }

    /** The colour [at] taken out of the palette [i]; the last one goes with the palette. */
    fun without(own: List<ColorPalette>, i: Int, at: Int): List<ColorPalette> =
        own.mapIndexedNotNull { k, p -> if (k != i) p else p.copy(colors = p.colors.filterIndexed { c, _ -> c != at }).takeIf { it.colors.isNotEmpty() } }
}

/** Colours as HEX codes. Pure. */
object HexColor {
    /** "#RRGGBB", or "#AARRGGBB" when it is translucent. */
    fun format(argb: Int): String {
        val full = argb ushr 24 == 0xFF
        return "#" + (if (full) argb and 0xFFFFFF else argb).toUInt().toString(16).uppercase().padStart(if (full) 6 else 8, '0')
    }

    /** "RGB", "RRGGBB" or "AARRGGBB", with "#" or without; null for anything else. */
    fun parse(s: String): Int? {
        val h = s.trim().removePrefix("#")
        if (h.any { it.digitToIntOrNull(16) == null }) return null
        return when (h.length) {
            3 -> h.map { "$it$it" }.joinToString("").toInt(16) or 0xFF000000.toInt()
            6 -> h.toInt(16) or 0xFF000000.toInt()
            8 -> h.toUInt(16).toInt()
            else -> null
        }
    }
}
