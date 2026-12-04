package app.wanki.ui.notebooks

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import app.wanki.input.CropBox
import com.google.mlkit.vision.documentscanner.GmsDocumentScanner
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * «Сканировать»: ML Kit's document scanner (through Google Play services: finds the sheet's edges, straightens it, more
 * pages in a row, JPEG pages) gives [onScanned] the pages; where it is not there, the camera takes a photo and
 * [onPhoto] gets the file for a manual crop ([CropDialog]). [onError] gets a message for the snackbar. Returns what
 * starts it, or null without an activity.
 */
@Composable
internal fun rememberScanner(onScanned: (List<Uri>) -> Unit, onPhoto: (File) -> Unit, onError: (String) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val activity = context.findActivity() ?: return null
    val scanned by rememberUpdatedState(onScanned)
    val photo by rememberUpdatedState(onPhoto)
    val error by rememberUpdatedState(onError)
    val scanner = remember { scannerClient() }
    val scan = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val pages = GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pages.orEmpty().map { it.imageUri }
        if (pages.isNotEmpty()) scanned(pages)
    }
    // the camera's file, kept across recreation while the camera app is open
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = shot?.let(::File)
        shot = null
        if (file == null) return@rememberLauncherForActivityResult
        if (taken && file.length() > 0) photo(file) else file.delete()
    }
    fun takePhoto() {
        try {
            val file = File(context.cacheDir, "camera/scan-${UUID.randomUUID()}.jpg").apply { parentFile?.mkdirs() }
            shot = file.path
            camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
        } catch (e: ActivityNotFoundException) {
            shot = null
            error("Нет приложения камеры")
        }
    }
    return {
        scanner.getStartScanIntent(activity)
            .addOnSuccessListener { sender ->
                try {
                    scan.launch(IntentSenderRequest.Builder(sender).build())
                } catch (e: ActivityNotFoundException) {
                    Log.w("Wanki", "document scanner not started", e)
                    takePhoto()
                }
            }
            .addOnFailureListener { e ->
                // no Play services or no scanner module: a photo cropped by hand
                Log.w("Wanki", "document scanner unavailable: ${e.message}")
                takePhoto()
            }
    }
}

private fun scannerClient(): GmsDocumentScanner = GmsDocumentScanning.getClient(
    GmsDocumentScannerOptions.Builder()
        .setGalleryImportAllowed(true)
        .setPageLimit(SCAN_PAGE_LIMIT)
        .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
        .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
        .build(),
)

private const val SCAN_PAGE_LIMIT = 50

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * The manual crop of a photo taken instead of a scan: the photo with a frame ([CropBox]) dragged by its corners or moved
 * as a whole, «Повернуть» a quarter turn clockwise. [onDone] gets the cut picture (the caller owns it); the photo file is
 * deleted when the dialog goes.
 */
@Composable
internal fun CropDialog(file: File, onDone: (Bitmap) -> Unit, onDismiss: () -> Unit) {
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var box by remember { mutableStateOf<CropBox?>(null) }
    LaunchedEffect(file) {
        val b = withContext(Dispatchers.IO) { decodePhoto(file) }
        if (b == null) failed = true else { photo = b; box = CropBox.start(b.width.toFloat(), b.height.toFloat()) }
    }
    fun close() {
        file.delete()
        onDismiss()
    }
    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(8.dp)) {
            Text("Обрезка", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(8.dp))
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val b = photo
                val frame = box
                when {
                    failed -> Text("Не удалось открыть снимок", color = MaterialTheme.colorScheme.error)
                    b == null || frame == null -> CircularProgressIndicator(Modifier.size(40.dp))
                    else -> CropArea(b, frame) { box = it }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = ::close, modifier = Modifier.testTag("crop-cancel")) { Text("Отмена") }
                TextButton(
                    onClick = {
                        val b = photo ?: return@TextButton
                        // the shown photo is not recycled: it may still be drawn once
                        val turned = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f) }, true)
                        photo = turned
                        box = CropBox.start(turned.width.toFloat(), turned.height.toFloat())
                    },
                    enabled = photo != null, modifier = Modifier.testTag("crop-turn"),
                ) { Text("Повернуть") }
                TextButton(
                    onClick = {
                        val b = photo ?: return@TextButton
                        val frame = box ?: return@TextButton
                        val (x, y, w, h) = frame.pixels().toList()
                        val cut = if (frame.whole) b else Bitmap.createBitmap(b, x, y, w, h)
                        photo = null
                        file.delete()
                        onDone(cut)
                    },
                    enabled = photo != null, modifier = Modifier.testTag("crop-done"),
                ) { Text("Готово") }
            }
        }
    }
}

/** The photo with its frame; drags move a corner or the whole frame. */
@Composable
private fun CropArea(photo: Bitmap, box: CropBox, onChange: (CropBox) -> Unit) {
    val image = remember(photo) { photo.asImageBitmap() }
    val current by rememberUpdatedState(box)
    val reach = with(LocalDensity.current) { 32.dp.toPx() }
    val tint = MaterialTheme.colorScheme.primary
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val k = minOf(constraints.maxWidth / photo.width.toFloat(), constraints.maxHeight / photo.height.toFloat())
        val w = photo.width * k
        val h = photo.height * k
        val density = LocalDensity.current
        Box(Modifier.size(with(density) { w.toDp() }, with(density) { h.toDp() })) {
            Image(image, contentDescription = "Снимок", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            Canvas(
                Modifier.fillMaxSize().testTag("crop-area").pointerInput(photo) {
                    var handle: CropBox.Handle? = null
                    detectDragGestures(
                        onDragStart = { at -> handle = current.handleAt(at.x / k, at.y / k, reach / k) },
                        onDragEnd = { handle = null },
                        onDragCancel = { handle = null },
                    ) { change, drag ->
                        val hd = handle ?: return@detectDragGestures
                        change.consume()
                        onChange(current.drag(hd, drag.x / k, drag.y / k))
                    }
                },
            ) {
                val l = box.left * k
                val t = box.top * k
                val r = box.right * k
                val bt = box.bottom * k
                val shade = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f)
                // the part that is cut off, darkened
                drawRect(shade, Offset.Zero, Size(size.width, t))
                drawRect(shade, Offset(0f, bt), Size(size.width, size.height - bt))
                drawRect(shade, Offset(0f, t), Size(l, bt - t))
                drawRect(shade, Offset(r, t), Size(size.width - r, bt - t))
                drawRect(tint, Offset(l, t), Size(r - l, bt - t), style = Stroke(2.dp.toPx()))
                for ((x, y) in listOf(l to t, r to t, l to bt, r to bt)) drawCircle(tint, 9.dp.toPx(), Offset(x, y))
            }
        }
    }
}

/** The photo as it was taken (EXIF orientation applied), at most [CROP_MAX_SIDE] on the long side; null when it cannot be read. */
private fun decodePhoto(file: File): Bitmap? = try {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        val side = maxOf(info.size.width, info.size.height)
        if (side > CROP_MAX_SIDE) {
            val k = CROP_MAX_SIDE.toFloat() / side
            decoder.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
} catch (e: Exception) {
    Log.e("Wanki", "photo ${file.name} not read", e)
    null
} catch (e: OutOfMemoryError) {
    Log.e("Wanki", "photo ${file.name} too big", e)
    null
}

/** Pages keep pictures up to 2048 px; a little more leaves room for the crop. */
private const val CROP_MAX_SIDE = 3072
