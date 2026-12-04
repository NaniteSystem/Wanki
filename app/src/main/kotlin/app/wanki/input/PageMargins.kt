package app.wanki.input

/**
 * «Добавить поле»: extra paper at the right or below a page (a PDF page with room for notes), in steps of [STEP] world
 * units up to [MAX] on each side. The background and the template's column stay where they were. Pure.
 */
object PageMargins {
    /** About a third of a portrait sheet's width. */
    const val STEP = 350f
    const val MAX = 1400f

    /** The margin after one more step, or null when it is at [MAX] already. */
    fun grown(current: Float): Float? = if (current >= MAX) null else (current + STEP).coerceAtMost(MAX)

    /** Below is not offered on an endless sheet, which grows down by itself. */
    fun canGrowBottom(endless: Boolean, current: Float): Boolean = !endless && grown(current) != null

    fun canGrowRight(current: Float): Boolean = grown(current) != null
}
