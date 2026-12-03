package app.wanki.ui.notebooks

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.wanki.R
import app.wanki.data.NotebookEntity
import app.wanki.data.PageSize
import app.wanki.graph
import app.wanki.ui.common.HeaderAction
import app.wanki.ui.common.LocalUndo
import app.wanki.ui.common.ScreenHeader
import app.wanki.ui.common.ui
import kotlinx.coroutines.flow.flowOf

/** The pages of one entry as thumbnails ([PagesPane]). [onOpen] gets a page's id. */
@Composable
fun PageGridScreen(notebookId: String, pageId: String?, onBack: () -> Unit, onOpen: (pageId: String) -> Unit) {
    val graph = LocalContext.current.graph
    val repository = graph.repository
    val undo = LocalUndo.current
    val actions = remember(undo) { PageActions(graph, undo) }
    val notebookRow by produceState<NotebookEntity?>(null, notebookId) { value = repository.notebook(notebookId) }
    val entryId by produceState<String?>(null, notebookId, pageId) { value = ui { repository.openingPages(notebookId, pageId).firstOrNull()?.entryId } }
    val entry by remember(entryId) { entryId?.let { repository.observeEntry(it) } ?: flowOf(null) }.collectAsState(null)
    val pageSize = notebookRow?.let { runCatching { PageSize.valueOf(it.pageSize) }.getOrNull() } ?: PageSize.A4
    val pages by remember(entryId) { entryId?.let { repository.observeEntryPages(it) } ?: flowOf(null) }.collectAsState(null)
    val bookmarks by remember(notebookId) { repository.notebookPages.observeBookmarks(notebookId) }.collectAsState(emptyList())
    var bookmarking by remember { mutableStateOf<String?>(null) }
    var scrollToEnd by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val count = pages?.size ?: 0
    LaunchedEffect(count, scrollToEnd) {
        if (scrollToEnd && count > 0) { gridState.animateScrollToItem(count - 1); scrollToEnd = false }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            "Страницы", onBack = onBack, subtitle = entry?.title ?: notebookRow?.title,
            primary = listOf(
                HeaderAction(R.drawable.ic_add, "Добавить страницу", "add-page") {
                    entryId?.let { actions.insert(it, Int.MAX_VALUE) { scrollToEnd = true } }
                },
            ),
        )
        val id = entryId
        if (id != null) PagesPane(
            id, pages.orEmpty(), pageSize, actions, onOpen, Modifier.fillMaxSize(), currentId = pageId,
            bookmarks = bookmarks.associate { it.bookmark.pageId to it.bookmark }, onBookmark = { bookmarking = it }, gridState = gridState,
        )
    }
    bookmarking?.let { BookmarkDialog(it, onDismiss = { bookmarking = null }) }
}
