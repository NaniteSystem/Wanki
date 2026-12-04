package app.wanki.ui.notebooks

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.wanki.AppGraph
import app.wanki.R
import app.wanki.ink.InkRect
import app.wanki.media.Gallery
import app.wanki.media.PictureImport
import app.wanki.ui.common.AppBar
import app.wanki.ui.common.AppDialog
import app.wanki.ui.common.Undo
import app.wanki.ui.common.renderArea
import app.wanki.ui.common.ui
import app.wanki.ui.theme.PagePaint
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the picture of an area goes. */
internal enum class SnapshotTo { PAGE, GALLERY }

/** The area around a selection, cut at the edges of the sheet ([sheet] null: a board). */
internal fun snapshotArea(selection: InkRect, sheet: InkRect?, pad: Float = 8f): InkRect? {
    val r = InkRect(selection.left - pad, selection.top - pad, selection.right + pad, selection.bottom + pad)
    if (sheet == null) return r
    val cut = InkRect(maxOf(r.left, sheet.left), maxOf(r.top, sheet.top), minOf(r.right, sheet.right), minOf(r.bottom, sheet.bottom))
    return cut.takeIf { it.width >= 1f && it.height >= 1f }
}

/** «Снимок выделения»: onto the page as a picture ([onPage]: it takes pictures), or into the gallery. */
@Composable
internal fun SnapshotDialog(onPage: Boolean, onPick: (SnapshotTo) -> Unit, onDismiss: () -> Unit) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Снимок выделения") },
        text = {
            Column {
                if (onPage) PictureSource("Вставить как картинку", R.drawable.ic_image, "snapshot-page") { onPick(SnapshotTo.PAGE) }
                PictureSource("Сохранить в галерею", R.drawable.ic_photo_library, "snapshot-gallery") { onPick(SnapshotTo.GALLERY) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Shown while an area with nothing to select in it is circled. */
@Composable
internal fun AreaBar(onSnapshot: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier, onCopyText: (() -> Unit)? = null) {
    AppBar(modifier) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Область", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp))
            TextButton(onClick = onSnapshot, modifier = Modifier.heightIn(min = 48.dp).testTag("area-snapshot")) { Text("Снимок") }
            if (onCopyText != null) TextButton(onClick = onCopyText, modifier = Modifier.heightIn(min = 48.dp).testTag("area-copy-text")) { Text("Копировать текст") }
            IconButton(onClick = onClose, modifier = Modifier.testTag("area-close")) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Снять выделение")
            }
        }
    }
}

/** Draws the stored page inside [area] (what is not stored yet is stored first) and puts the picture where it goes. */
internal fun takeSnapshot(context: Context, graph: AppGraph, undo: Undo, state: PageEditorState, area: InkRect, to: SnapshotTo, paint: PagePaint) {
    graph.appScope.launch {
        try {
            ui {
                state.layer.settle()
                state.saver.request()
                state.saver.flush()
                state.saver.error.value?.let { throw IllegalStateException("page not saved", it) }
            }
            val bitmap = renderArea(graph, state.page, state.pageSize, state.infinite, area, state.openMasks, paint)
            val name = try {
                withContext(Dispatchers.IO) {
                    if (to == SnapshotTo.PAGE) PictureImport.store(bitmap, graph.media, png = true)
                    else {
                        Gallery.save(context, bitmap, "Wanki " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss")))
                        null
                    }
                }
            } finally {
                bitmap.recycle()
            }
            ui {
                when {
                    name == null -> undo.say("Снимок сохранён в галерею")
                    !state.editable || !state.insertPictureAt(name, area) -> undo.say("Картинка не вставлена: страница закрыта")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // out of memory too
            Log.e("Wanki", "page ${state.page.id}: no snapshot", e)
            ui { undo.say(if (to == SnapshotTo.PAGE) "Не удалось вставить снимок" else "Не удалось сохранить снимок") }
        }
    }
}
