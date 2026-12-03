package app.wanki.input

import android.graphics.Matrix
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.wanki.ink.InkRect

/**
 * Pan/zoom of a canvas: screen = world × scale + offset.
 * [bounds] (world units) keeps a page from being dragged away; null = infinite board.
 */
open class Viewport(
    val minScale: Float = 0.2f,
    val maxScale: Float = 8f,
    var bounds: InkRect? = null,
) {
    private var ownScale by mutableFloatStateOf(1f)
    private var ownX by mutableFloatStateOf(0f)
    private var ownY by mutableFloatStateOf(0f)
    open val scale: Float get() = ownScale
    open val offsetX: Float get() = ownX
    open val offsetY: Float get() = ownY

    /** A pinch is in progress: the ink tiles keep their zoom level until it ends. */
    open var pinching: Boolean
        get() = ownPinching
        set(v) { ownPinching = v }
    private var ownPinching by mutableStateOf(false)

    private var screenW = 0f
    private var screenH = 0f

    /** True once the canvas has been measured (the view is meaningful from then on). */
    open val hasLayout: Boolean get() = screenW > 0f

    /** A stored view waiting for the first layout (clamping needs the screen size). */
    private var restored: FloatArray? = null

    fun worldToScreen(): Matrix = Matrix().apply {
        setScale(scale, scale)
        postTranslate(offsetX, offsetY)
    }

    fun screenToWorld(): Matrix = Matrix().also { worldToScreen().invert(it) }

    fun toWorldX(x: Float) = (x - offsetX) / scale
    fun toWorldY(y: Float) = (y - offsetY) / scale

    /** World rectangle currently on screen. */
    open fun visibleWorld(): InkRect = InkRect(toWorldX(0f), toWorldY(0f), toWorldX(screenW), toWorldY(screenH))

    /** The part of the page on screen, where new things go. */
    open fun visiblePaper(): InkRect = visibleWorld()

    /** True when the page's edge on side [dir] (+1 right, -1 left) is on screen, so the view cannot go further that way. */
    open fun edgeVisible(dir: Int): Boolean {
        val b = bounds ?: return false
        return if (dir > 0) b.right * scale + offsetX <= screenW + 2f else b.left * scale + offsetX >= -2f
    }

    open fun onScreenSize(w: Float, h: Float) {
        val first = screenW == 0f
        screenW = w
        screenH = h
        if (first) {
            val r = restored
            restored = null
            if (r != null) restore(r[0], r[1], r[2]) else fitWidth()
        }
    }

    /**
     * Brings back a stored view, clamped like [transform]. Before the first [onScreenSize] it is
     * kept and applied then, instead of [fitWidth].
     */
    open fun restore(scale: Float, offsetX: Float, offsetY: Float) {
        if (screenW == 0f) {
            restored = floatArrayOf(scale, offsetX, offsetY)
            return
        }
        set(scale.coerceIn(minScale, maxScale), offsetX, offsetY)
    }

    /** Moves the view so that world [r] is centred on screen at the current scale (clamped like a pan). Needs a layout. */
    open fun centerOn(r: InkRect) {
        if (screenW == 0f) return
        set(scale, screenW / 2 - r.centerX * scale, screenH / 2 - r.centerY * scale)
    }

    /** Fit the page width (or reset an infinite board to 1:1). */
    open fun fitWidth() {
        val b = bounds
        if (b == null || screenW == 0f) {
            set(1f, 0f, 0f)
            return
        }
        val s = (screenW / b.width).coerceIn(minScale, maxScale)
        set(s, (screenW - b.width * s) / 2 - b.left * s, -b.top * s + 8f)
    }

    /** Applies a pan by (dx, dy) screen pixels and a zoom by [zoom] around (fx, fy). */
    open fun transform(dx: Float, dy: Float, zoom: Float, fx: Float, fy: Float) {
        val newScale = (scale * zoom).coerceIn(minScale, maxScale)
        val k = newScale / scale
        val nx = fx - (fx - offsetX) * k + dx
        val ny = fy - (fy - offsetY) * k + dy
        set(newScale, nx, ny)
    }

    private fun set(s: Float, x: Float, y: Float) {
        ownScale = s
        var ox = x
        var oy = y
        bounds?.let { b ->
            // keep at least a third of the screen covered by the page
            val margin = 0.33f
            val pageL = b.left * s + ox
            val pageR = b.right * s + ox
            val pageT = b.top * s + oy
            val pageB = b.bottom * s + oy
            if (pageR < screenW * margin) ox += screenW * margin - pageR
            if (pageL > screenW * (1 - margin)) ox -= pageL - screenW * (1 - margin)
            if (pageB < screenH * margin) oy += screenH * margin - pageB
            if (pageT > screenH * (1 - margin)) oy -= pageT - screenH * (1 - margin)
        }
        ownX = ox
        ownY = oy
    }
}
