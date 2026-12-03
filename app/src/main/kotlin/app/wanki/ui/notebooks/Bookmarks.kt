package app.wanki.ui.notebooks

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wanki.R
import app.wanki.data.BookmarkEntity
import app.wanki.data.BookmarkPlace
import app.wanki.data.SubjectColor
import app.wanki.graph
import app.wanki.ui.common.AppDialog
import app.wanki.ui.common.LocalUndo
import app.wanki.ui.common.Undo
import app.wanki.ui.common.listAction
import app.wanki.ui.common.ui
import app.wanki.ui.theme.AppTheme
import app.wanki.ui.theme.fill

internal val BookmarkEntity.fill: Color get() = SubjectColor.of(color, pageId).fill

/** Name and colour of page [pageId]'s bookmark; one that is there already can be removed. */
@Composable
fun BookmarkDialog(pageId: String, onDismiss: () -> Unit) {
    val graph = LocalContext.current.graph
    val undo = LocalUndo.current
    val pages = graph.repository.notebookPages
    var ready by rememberSaveable { mutableStateOf(false) }
    var exists by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableStateOf(SubjectColor.RED) }
    LaunchedEffect(pageId) {
        if (ready) return@LaunchedEffect
        val b = ui { runCatching { pages.bookmark(pageId) }.getOrNull() }
        exists = b != null
        title = b?.title.orEmpty()
        if (b != null) color = SubjectColor.of(b.color, pageId)
        ready = true
    }
    if (!ready) return
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Закладка") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    title, { title = it }, label = { Text("Название") }, placeholder = { Text("Номер страницы") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("bookmark-title"),
                )
                Text("Цвет", style = MaterialTheme.typography.labelLarge)
                SubjectColorPicker(color, { color = it }, "bookmark-color")
                if (exists) TextButton(
                    onClick = { onDismiss(); removeBookmark(graph, undo, pageId) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("bookmark-remove"),
                ) { Text("Убрать закладку", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    graph.appScope.listAction(undo, "Не удалось поставить закладку") { pages.setBookmark(pageId, title, color) }
                },
                modifier = Modifier.testTag("bookmark-save"),
            ) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

internal fun removeBookmark(graph: app.wanki.AppGraph, undo: Undo, pageId: String) {
    val pages = graph.repository.notebookPages
    graph.appScope.listAction(undo, "Не удалось убрать закладку") {
        val b = pages.removeBookmark(pageId) ?: return@listAction
        undo.moved("Закладка убрана", "Не удалось вернуть закладку") { pages.restoreBookmark(b) }
    }
}

/** Bookmarks of the whole notebook in reading order. */
@Composable
internal fun BookmarksTab(bookmarks: List<BookmarkPlace>, currentId: String?, onOpen: (BookmarkPlace) -> Unit, onEdit: (pageId: String) -> Unit) {
    if (bookmarks.isEmpty()) {
        PanelHint("Закладок пока нет", "Поставьте закладку на страницу: значок в шапке или в меню")
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag("panel-bookmarks"), contentPadding = PaddingValues(AppTheme.tokens.spacing.s)) {
        items(bookmarks, key = { it.bookmark.pageId }) { b ->
            val page = "стр. ${b.pageIndex + 1}"
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.small).clickable { onOpen(b) }
                    .testTag("bookmark-${b.bookmark.pageId}").padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(painterResource(R.drawable.ic_bookmark_filled), contentDescription = null, tint = b.bookmark.fill)
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(
                        b.bookmark.title.ifBlank { page }, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (b.bookmark.pageId == currentId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        if (b.bookmark.title.isBlank()) b.entryTitle else "${b.entryTitle} · $page",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { onEdit(b.bookmark.pageId) }) { Icon(painterResource(R.drawable.ic_edit), contentDescription = "Изменить закладку") }
            }
        }
    }
}

/** The bookmark in the top right corner of a page on screen; it takes no touches. */
@Composable
internal fun PageBookmark(state: PageEditorState, bookmark: BookmarkEntity?) {
    if (bookmark == null) return
    val icon = painterResource(R.drawable.ic_bookmark_filled)
    val tint = remember(bookmark) { ColorFilter.tint(bookmark.fill) }
    Canvas(Modifier.fillMaxSize().testTag("page-bookmark")) {
        val vp = state.viewport
        if (!vp.hasLayout) return@Canvas
        val side = 32.dp.toPx()
        // hung over the page's top edge, so it is there at any zoom
        val at = Offset(state.bounds.right * vp.scale + vp.offsetX - side - 12.dp.toPx(), vp.offsetY - 4.dp.toPx())
        if (at.x > size.width || at.y > size.height || at.x < -side || at.y < -side) return@Canvas
        translate(at.x, at.y) { with(icon) { draw(Size(side, side), colorFilter = tint) } }
    }
}
