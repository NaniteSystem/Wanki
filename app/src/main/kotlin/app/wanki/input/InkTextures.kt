package app.wanki.input

import android.graphics.Bitmap
import androidx.ink.brush.ExperimentalInkCustomBrushApi
import androidx.ink.brush.TextureBitmapStore
import kotlin.random.Random

/** The textures of the pens ([BrushFamilies]), for every renderer of ink. Thread-safe. */
@OptIn(ExperimentalInkCustomBrushApi::class)
object InkTextures : TextureBitmapStore {
    private const val SIDE = 128

    /** White paper grain: how much of the pencil's lead each spot takes. Always the same, it repeats without a seam. */
    private val pencil: Bitmap by lazy {
        val random = Random(20261203)
        val noise = FloatArray(SIDE * SIDE) { random.nextFloat() }
        fun at(x: Int, y: Int) = noise[Math.floorMod(y, SIDE) * SIDE + Math.floorMod(x, SIDE)]
        val pixels = IntArray(SIDE * SIDE) { i ->
            val x = i % SIDE
            val y = i / SIDE
            // grains of about two pixels
            val v = (at(x, y) * 2 + at(x + 1, y) + at(x, y + 1) + at(x + 1, y + 1)) / 5
            val lead = ((v - 0.25f) * 2.6f).coerceIn(0.25f, 1f)
            ((lead * 255).toInt() shl 24) or 0x00FFFFFF
        }
        Bitmap.createBitmap(pixels, SIDE, SIDE, Bitmap.Config.ARGB_8888)
    }

    override fun get(clientTextureId: String): Bitmap? = if (clientTextureId == BrushFamilies.PENCIL_TEXTURE) pencil else null
}
