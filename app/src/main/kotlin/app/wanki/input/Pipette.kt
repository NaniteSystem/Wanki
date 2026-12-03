package app.wanki.input

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.View
import kotlin.math.roundToInt

/** Takes a colour from what is on screen: paper, ink, pictures, the background of a page. */
object Pipette {
    private const val SIDE = 3

    /** The opaque colour at ([x], [y]) px of [view], as the window shows it; null when it cannot be read. Main thread. */
    fun take(view: View, x: Float, y: Float, done: (Int?) -> Unit) {
        val window = activity(view.context)?.window ?: return done(null)
        val at = IntArray(2).also(view::getLocationInWindow)
        val cx = at[0] + x.coerceIn(0f, (view.width - 1).coerceAtLeast(0).toFloat()).roundToInt()
        val cy = at[1] + y.coerceIn(0f, (view.height - 1).coerceAtLeast(0).toFloat()).roundToInt()
        val bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        val area = Rect(cx - SIDE / 2, cy - SIDE / 2, cx - SIDE / 2 + SIDE, cy - SIDE / 2 + SIDE)
        try {
            PixelCopy.request(window, area, bitmap, { result ->
                done(if (result == PixelCopy.SUCCESS) bitmap.getPixel(SIDE / 2, SIDE / 2) or 0xFF000000.toInt() else null)
            }, Handler(Looper.getMainLooper()))
        } catch (e: IllegalArgumentException) {
            Log.e("Wanki", "no colour taken", e) // the window has no surface
            done(null)
        }
    }

    private tailrec fun activity(c: Context?): Activity? = when (c) {
        is Activity -> c
        is ContextWrapper -> activity(c.baseContext)
        else -> null
    }
}
