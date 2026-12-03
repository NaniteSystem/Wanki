package app.wanki.ui.toolbar

/** Where the floating toolbar is: anywhere, lying, or standing along a side edge of the canvas. */
enum class BarSide { FREE, LEFT, RIGHT }

/** The bar's place: its centre as a share of the canvas, so it stays sensible when the canvas changes its size. */
data class BarSpot(val side: BarSide, val x: Float, val y: Float) {
    val vertical: Boolean get() = side != BarSide.FREE

    fun encode(): String = "${side.name}:$x:$y"

    companion object {
        /** At the top, in the middle. */
        val Default = BarSpot(BarSide.FREE, 0.5f, 0f)

        /** The place for a hand: the bar stands along the other side, where the hand does not cover it. */
        fun forHand(leftHanded: Boolean) =
            if (leftHanded) BarSpot(BarSide.RIGHT, 1f, 0.5f) else BarSpot(BarSide.LEFT, 0f, 0.5f)

        /** Inverse of [encode]; anything unreadable gives [Default]. */
        fun decode(s: String): BarSpot {
            val p = s.split(':')
            if (p.size != 3) return Default
            val side = BarSide.entries.firstOrNull { it.name == p[0] } ?: return Default
            val x = p[1].toFloatOrNull()?.takeIf { it.isFinite() } ?: return Default
            val y = p[2].toFloatOrNull()?.takeIf { it.isFinite() } ?: return Default
            return BarSpot(side, x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        }
    }
}

/** The px sizes [BarDock] works with. */
data class BarMetrics(
    /** Kept between the bar and the canvas' edges. */
    val margin: Float,
    /** The bar sticks to a side edge when it is dragged this near to it… */
    val snap: Float,
    /** …and to the top or bottom edge this near. */
    val stick: Float,
    /** A standing bar lies down again this far from its edge. */
    val release: Float,
)

/** Places the floating toolbar on a canvas. Pure; px. */
object BarDock {
    /** The side a bar dragged by a pointer at [x] belongs to. A bar that stands on a side already ([was]) stays until it is dragged farther off. */
    fun side(x: Float, areaW: Float, was: BarSide, m: BarMetrics): BarSide {
        val left = x
        val right = areaW - x
        val near = if (left <= right) BarSide.LEFT else BarSide.RIGHT
        return if (minOf(left, right) <= (if (was == near) m.release else m.snap)) near else BarSide.FREE
    }

    /** The bar's left or top edge for a centre at [c]: kept in view; a bar that does not fit is centred. */
    private fun start(c: Float, bar: Float, area: Float, margin: Float): Float {
        val room = area - bar - margin
        return if (room < margin) (area - bar) / 2 else (c - bar / 2).coerceIn(margin, room)
    }

    /** The bar's left top corner at [spot]. */
    fun corner(spot: BarSpot, barW: Float, barH: Float, areaW: Float, areaH: Float, m: BarMetrics): Pair<Float, Float> {
        val x = when (spot.side) {
            BarSide.FREE -> start(spot.x * areaW, barW, areaW, m.margin)
            BarSide.LEFT -> m.margin
            BarSide.RIGHT -> (areaW - barW - m.margin).coerceAtLeast(0f)
        }
        return x to start(spot.y * areaH, barH, areaH, m.margin)
    }

    /** The place of a bar whose centre is dragged to ([cx], [cy]) by a pointer at [px]; [was]: the side it is on now. */
    fun dragged(px: Float, cx: Float, cy: Float, areaW: Float, areaH: Float, was: BarSide, m: BarMetrics): BarSpot {
        if (areaW <= 0f || areaH <= 0f) return BarSpot.Default
        val side = side(px, areaW, was, m)
        return spot(side, cx, cy, areaW, areaH)
    }

    private fun spot(side: BarSide, cx: Float, cy: Float, areaW: Float, areaH: Float) =
        BarSpot(side, (cx / areaW).coerceIn(0f, 1f), (cy / areaH).coerceIn(0f, 1f))

    /** A bar let go near the top or the bottom sticks to it. */
    fun dropped(spot: BarSpot, barH: Float, areaH: Float, m: BarMetrics): BarSpot {
        if (areaH <= 0f) return spot
        val top = spot.y * areaH - barH / 2
        val bottom = areaH - (top + barH)
        return when {
            top - m.margin <= m.stick && top <= bottom -> spot.copy(y = 0f)
            bottom - m.margin <= m.stick -> spot.copy(y = 1f)
            else -> spot
        }
    }

    /**
     * The place of a bar called at ([x], [y]) (a double tap): standing when that is at a side edge, else lying just above
     * the point — under it where there is no room above.
     */
    fun called(x: Float, y: Float, barH: Float, areaW: Float, areaH: Float, gap: Float, m: BarMetrics): BarSpot {
        if (areaW <= 0f || areaH <= 0f) return BarSpot.Default
        val side = side(x, areaW, BarSide.FREE, m)
        if (side != BarSide.FREE) return spot(side, x, y, areaW, areaH)
        val above = y - gap - barH / 2
        val cy = if (above - barH / 2 >= m.margin) above else y + gap + barH / 2
        return spot(BarSide.FREE, x, cy, areaW, areaH)
    }

    /**
     * Where a popup of a button opens: beside a standing bar, towards the page; under a lying one, or over it where there
     * is more room. The [button] and the popup's size in the window; the result is its left top corner.
     */
    fun popup(
        side: BarSide, buttonL: Float, buttonT: Float, buttonR: Float, buttonB: Float,
        popupW: Float, popupH: Float, windowW: Float, windowH: Float, gap: Float, margin: Float,
    ): Pair<Float, Float> {
        fun inside(v: Float, size: Float, window: Float) = v.coerceIn(margin, (window - size - margin).coerceAtLeast(margin))
        val x: Float
        val y: Float
        when (side) {
            BarSide.LEFT -> { x = buttonR + gap; y = (buttonT + buttonB - popupH) / 2 }
            BarSide.RIGHT -> { x = buttonL - gap - popupW; y = (buttonT + buttonB - popupH) / 2 }
            BarSide.FREE -> {
                x = (buttonL + buttonR - popupW) / 2
                val below = windowH - margin - (buttonB + gap)
                val above = buttonT - gap - margin
                y = if (popupH <= below || below >= above) buttonB + gap else buttonT - gap - popupH
            }
        }
        return inside(x, popupW, windowW) to inside(y, popupH, windowH)
    }
}
