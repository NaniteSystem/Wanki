package app.wanki.input

import app.wanki.ink.InkRect
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The frame of a manual crop (a photo taken instead of a scan): in the photo's pixels, dragged by its corners or moved
 * as a whole, never outside the photo or smaller than [MIN_SIDE]. Pure.
 */
data class CropBox(val left: Float, val top: Float, val right: Float, val bottom: Float, val imageW: Float, val imageH: Float) {
    enum class Handle { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, MOVE }

    val rect: InkRect get() = InkRect(left, top, right, bottom)

    /** The handle at [x], [y] (photo pixels) within [reach]: a corner, inside (move), or null. */
    fun handleAt(x: Float, y: Float, reach: Float): Handle? {
        val corners = listOf(
            Handle.TOP_LEFT to (left to top), Handle.TOP_RIGHT to (right to top),
            Handle.BOTTOM_LEFT to (left to bottom), Handle.BOTTOM_RIGHT to (right to bottom),
        )
        val near = corners.minByOrNull { (_, p) -> hypot(p.first - x, p.second - y) }!!
        if (hypot(near.second.first - x, near.second.second - y) <= reach) return near.first
        return if (x in left..right && y in top..bottom) Handle.MOVE else null
    }

    /** The frame after [handle] was dragged by [dx], [dy] photo pixels. */
    fun drag(handle: Handle, dx: Float, dy: Float): CropBox {
        val min = MIN_SIDE.coerceAtMost(minOf(imageW, imageH))
        return when (handle) {
            Handle.MOVE -> {
                val mx = dx.coerceIn(-left, imageW - right)
                val my = dy.coerceIn(-top, imageH - bottom)
                copy(left = left + mx, right = right + mx, top = top + my, bottom = bottom + my)
            }
            Handle.TOP_LEFT -> copy(left = (left + dx).coerceIn(0f, right - min), top = (top + dy).coerceIn(0f, bottom - min))
            Handle.TOP_RIGHT -> copy(right = (right + dx).coerceIn(left + min, imageW), top = (top + dy).coerceIn(0f, bottom - min))
            Handle.BOTTOM_LEFT -> copy(left = (left + dx).coerceIn(0f, right - min), bottom = (bottom + dy).coerceIn(top + min, imageH))
            Handle.BOTTOM_RIGHT -> copy(right = (right + dx).coerceIn(left + min, imageW), bottom = (bottom + dy).coerceIn(top + min, imageH))
        }
    }

    /** Whole pixels to cut: x, y, width, height, inside the photo. */
    fun pixels(): IntArray {
        val x = left.roundToInt().coerceIn(0, imageW.toInt() - 1)
        val y = top.roundToInt().coerceIn(0, imageH.toInt() - 1)
        val w = (right.roundToInt() - x).coerceIn(1, imageW.toInt() - x)
        val h = (bottom.roundToInt() - y).coerceIn(1, imageH.toInt() - y)
        return intArrayOf(x, y, w, h)
    }

    /** Whether the frame still holds the whole photo (nothing to cut). */
    val whole: Boolean get() = left <= 0.5f && top <= 0.5f && right >= imageW - 0.5f && bottom >= imageH - 0.5f

    companion object {
        const val MIN_SIDE = 48f

        /** The starting frame: the photo less a margin of [inset] (share of each side) — paper rarely fills the shot. */
        fun start(imageW: Float, imageH: Float, inset: Float = 0.05f): CropBox =
            CropBox(imageW * inset, imageH * inset, imageW * (1 - inset), imageH * (1 - inset), imageW, imageH)
    }
}
