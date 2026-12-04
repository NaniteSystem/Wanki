package app.wanki.ui.notebooks

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wanki.R
import app.wanki.data.BookmarkEntity
import app.wanki.data.EntryChoice
import app.wanki.data.NotebookEntity
import app.wanki.data.PageEntity
import app.wanki.data.PageOrder
import app.wanki.data.PageSize
import app.wanki.data.PageTemplate
import app.wanki.data.RussianCount
import app.wanki.data.SubjectColor
import app.wanki.graph
import app.wanki.search.SearchMatch
import app.wanki.ui.common.AppBar
import app.wanki.ui.common.AppDialog
import app.wanki.ui.common.AppMenu
import app.wanki.ui.common.HeaderAction
import app.wanki.ui.common.PageThumbnail
import app.wanki.ui.common.label
import app.wanki.ui.common.ui
import app.wanki.ui.theme.AppTheme
import app.wanki.ui.theme.fill
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState

/** The pages chosen by long press and taps. */
class PageSelection(ids: Set<String> = emptySet()) {
    var ids by mutableStateOf(ids)

    fun toggle(id: String) { ids = if (id in ids) ids - id else ids + id }
    fun clear() { ids = emptySet() }

    companion object {
        val Saver = listSaver<PageSelection, String>(save = { it.ids.toList() }, restore = { PageSelection(it.toSet()) })
    }
}

/**
 * An entry's pages as thumbnails: tap opens one, long press starts choosing several (their actions are in the bar above),
 * the handle under a thumbnail drags it — with the other chosen ones, when it is one of them — to another place.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PagesPane(
    entryId: String,
    pages: List<PageEntity>,
    pageSize: PageSize,
    actions: PageActions,
    onOpen: (pageId: String) -> Unit,
    modifier: Modifier = Modifier,
    /** The page being read: highlighted. */
    currentId: String? = null,
    bookmarks: Map<String, BookmarkEntity> = emptyMap(),
    onBookmark: (pageId: String) -> Unit = {},
    cell: Dp = 120.dp,
    gridTag: String = "page-grid",
    gridState: LazyGridState = rememberLazyGridState(),
    /** Thumbnails of pages being written on wait for a pause. */
    settleMs: Long = 0,
) {
    val selection = rememberSaveable(entryId, saver = PageSelection.Saver) { PageSelection() }
    val chosen = remember(selection.ids, pages) { pages.mapTo(LinkedHashSet()) { it.id }.filterTo(LinkedHashSet()) { it in selection.ids } }
    // the order on screen while dragging; the database order replaces it once the move is stored
    val shown = remember(pages) { mutableStateListOf<PageEntity>().apply { addAll(pages) } }
    var drag by remember { mutableStateOf<PageDrag?>(null) }
    val reorder = rememberReorderableLazyGridState(gridState) { from, to -> shown.add(to.index, shown.removeAt(from.index)) }
    BackHandler(chosen.isNotEmpty()) { selection.clear() }

    Column(modifier) {
        if (chosen.isNotEmpty()) PageSelectionBar(entryId, pages, chosen, pageSize, actions, onBookmark, onAll = { selection.ids = pages.mapTo(HashSet()) { it.id } }, onClear = selection::clear)
        LazyVerticalGrid(
            GridCells.Adaptive(cell),
            Modifier.fillMaxSize().testTag(gridTag),
            state = gridState,
            contentPadding = PaddingValues(AppTheme.tokens.spacing.m),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(shown, key = { _, p -> p.id }) { index, page ->
                ReorderableItem(reorder, key = page.id) { dragging ->
                    val isChosen = page.id in chosen
                    val strong = dragging || isChosen || page.id == currentId
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.fillMaxWidth()) {
                            PageThumbnail(
                                page,
                                Modifier.fillMaxWidth()
                                    .border(
                                        if (strong) AppTheme.tokens.lines.focus + 1.dp else 1.dp,
                                        if (strong) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    )
                                    .testTag("page-thumb-$index")
                                    .combinedClickable(
                                        onClick = { if (chosen.isEmpty()) onOpen(page.id) else selection.toggle(page.id) },
                                        onLongClick = { selection.toggle(page.id) },
                                    )
                                    .semantics { selected = isChosen },
                                pageSize, settleMs,
                            )
                            bookmarks[page.id]?.let { b ->
                                Icon(
                                    painterResource(R.drawable.ic_bookmark_filled), contentDescription = "Закладка",
                                    tint = SubjectColor.of(b.color, b.pageId).fill,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(end = 4.dp).size(24.dp).testTag("page-bookmark-$index"),
                                )
                            }
                            if (isChosen) Box(
                                Modifier.align(Alignment.TopStart).padding(6.dp).size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(R.drawable.ic_check), contentDescription = "Выбрана", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${index + 1}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                                color = if (page.id == currentId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            Box(
                                Modifier.size(48.dp).testTag("page-drag-$index")
                                    .onPointersLifted { drag?.lift() }
                                    .draggableHandle(
                                        onDragStarted = { drag = PageDrag(index) },
                                        onDragStopped = {
                                            val end = drag?.end(shown.indexOfFirst { it.id == page.id })
                                            drag = null
                                            fun back() { shown.clear(); shown.addAll(pages) }
                                            when (end) {
                                                // a cancelled gesture (ACTION_CANCEL) stores nothing: back to the stored order
                                                PageDragEnd.Restore -> back()
                                                is PageDragEnd.Move -> {
                                                    val order = shown.map { it.id }
                                                    actions.reorder(entryId, if (isChosen) PageOrder.gathered(order, chosen, page.id) else order, onFailed = ::back)
                                                }
                                                PageDragEnd.Stay, null -> {}
                                            }
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(R.drawable.ic_drag_indicator), contentDescription = "Перетащить страницу ${index + 1}")
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The chosen pages: how many, and what to do with them. */
@Composable
private fun PageSelectionBar(
    entryId: String, pages: List<PageEntity>, chosen: Set<String>, pageSize: PageSize, actions: PageActions,
    onBookmark: (String) -> Unit, onAll: () -> Unit, onClear: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var paper by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf<Set<String>?>(null) }
    val repository = LocalContext.current.graph.repository
    // what a page goes to another entry as
    var target by remember { mutableStateOf<PageTarget?>(null) }
    val all = chosen.size == pages.size
    val first = pages.indexOfFirst { it.id in chosen }
    val last = pages.indexOfLast { it.id in chosen }
    fun act(block: () -> Unit) { block(); onClear() }
    val items = listOfNotNull(
        HeaderAction(R.drawable.ic_add, "Вставить перед", "insert-before") { act { actions.insert(entryId, first) } },
        HeaderAction(R.drawable.ic_add, "Вставить после", "insert-after") { act { actions.insert(entryId, last + 1) } },
        HeaderAction(R.drawable.ic_content_copy, "Дублировать", "duplicate") { act { actions.duplicate(chosen) } },
        // an endless sheet is always upright
        HeaderAction(R.drawable.ic_rotate_right, "Повернуть на 90°", "turn", enabled = pageSize != PageSize.ENDLESS) { act { actions.turn(chosen) } },
        HeaderAction(R.drawable.ic_article, "Бумага…", "paper") { paper = true },
        HeaderAction(R.drawable.ic_move_item, "Перенести в запись…", "move") { target = PageTarget.MOVE },
        HeaderAction(R.drawable.ic_content_paste, "Копировать в запись…", "copy") { target = PageTarget.COPY },
        chosen.singleOrNull()?.let { id -> HeaderAction(R.drawable.ic_bookmark, "Закладка…", "bookmark") { act { onBookmark(id) } } },
        HeaderAction(R.drawable.ic_picture_as_pdf, "Экспорт и печать…", "export") { exporting = chosen.toSet() },
        HeaderAction(R.drawable.ic_check, "Выбрать все", "all", enabled = !all) { onAll() },
        // the last page of an entry stays
        HeaderAction(R.drawable.ic_delete, "Удалить", "delete", enabled = !all) { act { actions.trash(chosen) } },
    )
    AppBar(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).testTag("page-selection")) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClear, modifier = Modifier.testTag("pages-clear")) { Icon(painterResource(R.drawable.ic_close), contentDescription = "Снять выделение") }
            Text(
                "${chosen.size}", Modifier.weight(1f).semantics { contentDescription = "Выбрано: ${RussianCount.pages(chosen.size)}" }.testTag("pages-count"),
                style = MaterialTheme.typography.titleMedium,
            )
            IconButton(onClick = { act { actions.duplicate(chosen) } }, modifier = Modifier.testTag("pages-duplicate")) {
                Icon(painterResource(R.drawable.ic_content_copy), contentDescription = "Дублировать")
            }
            IconButton(onClick = { act { actions.trash(chosen) } }, enabled = !all, modifier = Modifier.testTag("pages-delete")) {
                Icon(painterResource(R.drawable.ic_delete), contentDescription = "Удалить")
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.testTag("pages-more")) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Ещё") }
                AppMenu(menu, { menu = false }) {
                    items.forEach { a ->
                        DropdownMenuItem(
                            text = { Text(a.label) }, enabled = a.enabled,
                            leadingIcon = { Icon(painterResource(a.icon), contentDescription = null) },
                            onClick = { menu = false; a.onClick() }, modifier = Modifier.testTag("item-${a.tag}"),
                        )
                    }
                }
            }
        }
    }
    exporting?.let { ids ->
        val first = pages.firstOrNull { it.id in ids }
        val notebook by produceState<NotebookEntity?>(null, first?.notebookId) { value = first?.let { repository.notebook(it.notebookId) } }
        val nb = notebook
        if (first == null) exporting = null
        else if (nb != null) ExportDialog(
            nb, first, allPages = { repository.pages(nb.id) }, entryPages = { repository.entryPages(entryId) }, selected = ids,
            beforeExport = { actions.store(ids) },
            onDismiss = { exporting = null; onClear() },
        )
    }
    if (paper) PaperDialog(
        pages.filter { it.id in chosen }.map { it.template }.distinct().singleOrNull(),
        onPick = { t -> paper = false; act { actions.setTemplate(chosen, t) } }, onDismiss = { paper = false },
    )
    target?.let { how ->
        EntryPickerDialog(
            if (how == PageTarget.MOVE) "Перенести в запись" else "Копировать в запись", entryId, includeCurrent = how == PageTarget.COPY,
            onDismiss = { target = null },
        ) { to ->
            target = null
            act { if (how == PageTarget.MOVE) actions.move(chosen, to) else actions.copy(chosen, to) }
        }
    }
}

private enum class PageTarget { MOVE, COPY }

/** One paper for several pages; [current] is marked when they share it. */
@Composable
private fun PaperDialog(current: String?, onPick: (PageTemplate) -> Unit, onDismiss: () -> Unit) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Бумага") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(PageTemplate.entries) { t ->
                    TextButton(onClick = { onPick(t) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("paper-${t.name}")) {
                        Text((if (t.name == current) "✓ " else "") + t.label(), Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Every entry of every notebook, the current notebook's first. */
@Composable
private fun EntryPickerDialog(title: String, currentEntryId: String, includeCurrent: Boolean, onDismiss: () -> Unit, onPick: (EntryChoice) -> Unit) {
    val repository = LocalContext.current.graph.repository
    var query by remember { mutableStateOf("") }
    val choices by produceState<List<EntryChoice>?>(null) {
        value = ui {
            val all = repository.notebookPages.entryChoices()
            val here = all.firstOrNull { it.entryId == currentEntryId }?.notebookId
            all.filter { includeCurrent || it.entryId != currentEntryId }.sortedBy { if (it.notebookId == here) 0 else 1 }
        }
    }
    val found = choices.orEmpty().filter { c -> query.isBlank() || listOf(c.title, c.sectionTitle, c.notebookTitle).any { SearchMatch.matches(it, query) } }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Поиск записи") }, modifier = Modifier.fillMaxWidth().testTag("entry-query"))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    found.groupBy { it.notebookId to it.sectionTitle }.forEach { (key, list) ->
                        item(key = "h-$key") {
                            Text(
                                "${list[0].notebookTitle} · ${list[0].sectionTitle}", style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        items(list, key = { it.entryId }) { c ->
                            TextButton(onClick = { onPick(c) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("entry-target-${c.entryId}")) {
                                Text(c.title, Modifier.fillMaxWidth(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (choices != null && found.isEmpty()) item { Text(if (query.isBlank()) "Больше нет записей" else "Ничего не найдено", Modifier.padding(top = 12.dp)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
