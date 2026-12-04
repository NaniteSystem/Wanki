package app.wanki.pdf

import android.graphics.Bitmap
import android.util.Log
import app.wanki.data.PageEntity
import app.wanki.data.PageObjectEntity
import app.wanki.data.PageObjectKind
import app.wanki.data.PageTextEntity
import app.wanki.data.Repository
import app.wanki.input.PageBackgrounds
import app.wanki.media.MediaStore
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

/**
 * Reads the text of page backgrounds and pictures for the search and the smart highlighter (`page_texts`): the text layer
 * of a PDF page where Android can read it ([PageBackgrounds.pdfText]), otherwise — and for scans, photos and pictures — ML
 * Kit's on-device text recognition (through Google Play services; Latin script). Works in the background, one page at a
 * time; what could not be read now (no recogniser yet) is tried again on the next [kick].
 */
class PageTextReader(private val repository: Repository, private val media: MediaStore, private val scope: CoroutineScope) {
    private val lock = Mutex()
    private var job: Job? = null
    @Volatile private var again = false
    private val recognizer: TextRecognizer by lazy { com.google.mlkit.vision.text.TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /** Reads what has not been read yet, in the background; a kick while a sweep runs makes it look once more. */
    fun kick() {
        if (job?.isActive == true) { again = true; return }
        job = scope.launch(Dispatchers.IO) {
            do {
                again = false
                try {
                    sweep()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("Wanki", "page texts: sweep failed", e)
                }
            } while (again)
        }
    }

    private suspend fun sweep() {
        // what failed in this sweep is not asked again until the next one
        val tried = HashSet<String>()
        repeat(ROUNDS) {
            val backgrounds = repository.unreadBackgrounds(BATCH).filter { tried.add("${it.id}/${it.backgroundMedia}/${it.backgroundPage}") }
            val pictures = repository.unreadPictures(BATCH).filter { tried.add("${it.id}/${it.media}") }
            if (backgrounds.isEmpty() && pictures.isEmpty()) return
            var read = 0
            for (p in backgrounds) if (readBackground(p)) read++
            for (o in pictures) if (readPicture(o)) read++
            // the recogniser is not there (yet): the next kick tries again
            if (read == 0) return
        }
    }

    /** The background's lines of [page] as stored (unit square of the background) and its aspect; empty when not read. */
    suspend fun backgroundLines(page: PageEntity): Pair<List<TextLine>, Float>? {
        val media = page.backgroundMedia ?: return null
        val row = repository.pageTexts(page.id).firstOrNull { it.source == PageTextEntity.BACKGROUND && it.media == media } ?: run {
            readBackground(page)
            repository.pageTexts(page.id).firstOrNull { it.source == PageTextEntity.BACKGROUND && it.media == media }
        } ?: return null
        val lines = TextLayer.decode(row.lines)
        return lines to (TextLayer.aspect(row.lines) ?: 1f)
    }

    /** Reads the background of [page]; whether a row was stored. */
    suspend fun readBackground(page: PageEntity): Boolean = lock.withLock {
        val name = page.backgroundMedia ?: return false
        val pdf = page.backgroundPage
        if (pdf != null) {
            val layer = try {
                PageBackgrounds.pdfText(media, name, pdf)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Wanki", "page ${page.id}: PDF text not read", e)
                null
            }
            if (layer != null && layer.lines.isNotEmpty()) {
                save(page.id, PageTextEntity.BACKGROUND, name, pdf, PageTextEntity.PDF, layer.lines, layer.aspect)
                return true
            }
        }
        val bitmap = PageBackgrounds.render(media, name, pdf, OCR_SIDE)
        if (bitmap == null) {
            // a file that cannot be read stays so: not tried again until the background changes
            save(page.id, PageTextEntity.BACKGROUND, name, pdf, PageTextEntity.OCR, emptyList(), 0f)
            return true
        }
        val lines = ocr(bitmap) ?: return false
        save(page.id, PageTextEntity.BACKGROUND, name, pdf, PageTextEntity.OCR, lines.first, lines.second)
        true
    }

    /** Reads a picture on a page; whether a row was stored. */
    suspend fun readPicture(o: PageObjectEntity): Boolean = lock.withLock {
        val name = o.media ?: return false
        if (o.kind != PageObjectKind.IMAGE.name) return false
        val bitmap = try {
            media.bitmap(name, OCR_SIDE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e("Wanki", "picture $name not read", e)
            null
        }
        if (bitmap == null) {
            save(o.pageId, o.id, name, null, PageTextEntity.OCR, emptyList(), 0f)
            return true
        }
        val lines = ocr(bitmap) ?: return false
        save(o.pageId, o.id, name, null, PageTextEntity.OCR, lines.first, lines.second)
        true
    }

    /** The lines ML Kit reads on [bitmap] (recycled after), with its aspect; null when the recogniser is not available. */
    private suspend fun ocr(bitmap: Bitmap): Pair<List<TextLine>, Float>? = try {
        val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val rows = text.textBlocks.flatMap { b -> b.lines }.mapNotNull { l ->
            val r = l.boundingBox ?: return@mapNotNull null
            l.text to TextLayer.Box(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat())
        }
        TextLayer.fromBoxes(rows, w, h) to (if (h > 0f) w / h else 1f)
    } catch (e: CancellationException) {
        throw e
    } catch (e: MlKitException) {
        // the model is still being downloaded, or there are no Play services
        Log.w("Wanki", "text recognition unavailable: ${e.message}")
        null
    } catch (e: Exception) {
        Log.e("Wanki", "text recognition failed", e)
        null
    } finally {
        bitmap.recycle()
    }

    private suspend fun save(pageId: String, source: String, name: String, pdfPage: Int?, method: String, lines: List<TextLine>, aspect: Float) {
        repository.savePageText(
            PageTextEntity(
                pageId = pageId, source = source, media = name, mediaPage = pdfPage, method = method,
                lines = TextLayer.encode(lines, aspect), text = TextLayer.text(lines), updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    companion object {
        private const val BATCH = 8
        private const val ROUNDS = 50
        /** The long side a page or picture is rendered at for recognition. */
        private const val OCR_SIDE = 2048
    }
}
