package app.wanki.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore.Images
import java.io.IOException

/** Pictures saved to the device's gallery (Pictures/Wanki). */
object Gallery {
    /** Adds [bitmap] as a PNG named [name]. IO thread. */
    fun save(context: Context, bitmap: Bitmap, name: String) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(Images.Media.DISPLAY_NAME, "$name.png")
            put(Images.Media.MIME_TYPE, "image/png")
            put(Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Wanki")
            // others see it once it is written
            put(Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("no place in the gallery")
        try {
            val ok = resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (ok != true) throw IOException("picture not encoded")
            resolver.update(uri, ContentValues().apply { put(Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }
}
