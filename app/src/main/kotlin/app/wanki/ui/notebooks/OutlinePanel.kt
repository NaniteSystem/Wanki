package app.wanki.ui.notebooks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wanki.R
import app.wanki.data.Outline
import app.wanki.data.OutlinePlace
import app.wanki.graph
import app.wanki.ink.InkRect
import app.wanki.ui.common.AppDialog
import app.wanki.ui.common.HeaderAction
import app.wanki.ui.common.ItemMenu
import app.wanki.ui.common.LocalUndo
import app.wanki.ui.common.RenameDialog
import app.wanki.ui.common.listAction
import app.wanki.ui.common.ui
import app.wanki.ui.theme.AppTheme
import kotlinx.coroutines.CancellationException
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** What a new outline item is made from. */
internal class OutlineDraft(
    val pageId: String,
    /** World units; null = the whole page. */
    val area: InkRect?,
    /** The suggested title, e.g. the recognised text of the selection; null = none. */
    val title: suspend () -> String?,
)

/** «В оглавление»: the title (recognised, can be corrected) and the level. */
@Composable
internal fun OutlineItemDialog(draft: OutlineDraft, onDismiss: () -> Unit) {
    val graph = LocalContext.current.graph
    val undo = LocalUndo.current
    var title by remember { mutableStateOf("") }
    var level by remember { mutableIntStateOf(1) }
    var reading by remember { mutableStateOf(true) }
    LaunchedEffect(draft) {
        val suggested = try {
            ui { draft.title() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null // no model, no text: the title is typed
        }
        // what was typed meanwhile stays
        if (title.isEmpty()) title = Outline.title(suggested.orEmpty())
        reading = false
    }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("В оглавление") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    title, { title = it }, label = { Text("Название") }, maxLines = 3,
                    trailingIcon = if (reading) ({ CircularProgressIndicator(Modifier.size(20.dp)) }) else null,
                    modifier = Modifier.fillMaxWidth().testTag("outline-title"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Уровень", style = MaterialTheme.typography.labelLarge)
                    for (l in 1..Outline.LEVELS) FilterChip(
                        level == l, { level = l }, { Text("$l") }, modifier = Modifier.heightIn(min = 48.dp).testTag("outline-level-$l"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    val (t, l) = title to level
                    graph.appScope.listAction(undo, "Не удалось добавить в оглавление") { graph.repository.notebookPages.addOutlineItem(draft.pageId, t, l, draft.area) }
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("outline-save"),
            ) { Text("Добавить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

private val LEVEL_INDENT = 14.dp
private val FOLD_WIDTH = 36.dp

/** The entry's table of contents: tap shows the place; the arrow folds; the handle drags an item with what is under it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OutlineTab(entryId: String, outline: List<OutlinePlace>, currentId: String?, onOpen: (OutlinePlace) -> Unit, onAdd: () -> Unit) {
    val graph = LocalContext.current.graph
    val undo = LocalUndo.current
    val pages = graph.repository.notebookPages
    var renaming by remember { mutableStateOf<OutlinePlace?>(null) }
    fun act(failure: String, block: suspend () -> Unit) = graph.appScope.listAction(undo, failure, block)

    if (outline.isEmpty()) {
        PanelHint("Оглавление пусто", "Обведите заголовок лассо и выберите «В оглавление» — или добавьте страницу целиком") {
            TextButton(onClick = onAdd, modifier = Modifier.heightIn(min = 48.dp).testTag("outline-add")) { Text("Добавить страницу") }
        }
        return
    }
    val items = outline.map { it.item }
    // the order on screen while dragging; the stored one replaces it
    val shown = remember(outline) { mutableStateListOf<OutlinePlace>().apply { addAll(Outline.visible(outline) { it.item }) } }
    val list = rememberLazyListState()
    var drag by remember { mutableStateOf<PageDrag?>(null) }
    val reorder = rememberReorderableLazyListState(list) { from, to ->
        // the «Добавить» row at the end is not one of the items
        if (to.index <= shown.lastIndex) shown.add(to.index, shown.removeAt(from.index))
    }
    LazyColumn(Modifier.fillMaxSize().testTag("panel-outline"), state = list, contentPadding = PaddingValues(AppTheme.tokens.spacing.s)) {
        itemsIndexed(shown, key = { _, o -> o.item.id }) { index, o ->
            ReorderableItem(reorder, key = o.item.id) {
                var menu by remember { mutableStateOf(false) }
                val at = items.indexOfFirst { it.id == o.item.id }
                val parent = at >= 0 && Outline.hasChildren(items, at)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onOpen(o) }.testTag("outline-item-$index")
                        .padding(start = LEVEL_INDENT * (Outline.level(o.item.level) - 1)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (parent) IconButton(
                        onClick = { act("Не удалось свернуть") { pages.setOutlineCollapsed(o.item.id, !o.item.collapsed) } },
                        modifier = Modifier.size(width = FOLD_WIDTH, height = 48.dp).testTag("outline-fold-$index"),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_expand_more), contentDescription = if (o.item.collapsed) "Развернуть" else "Свернуть",
                            modifier = Modifier.rotate(if (o.item.collapsed) -90f else 0f),
                        )
                    } else Spacer(Modifier.width(FOLD_WIDTH)) // a leaf stays right of its parent
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(
                            o.item.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = if (o.item.level == 1) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                            fontWeight = if (o.item.level == 1) FontWeight.SemiBold else null,
                            color = if (o.item.pageId == currentId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        Text("стр. ${o.pageIndex + 1}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp).testTag("outline-more-$index")) {
                            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Действия с пунктом")
                        }
                        ItemMenu(
                            menu, { menu = false },
                            listOf(
                                HeaderAction(R.drawable.ic_edit, "Переименовать", "outline-rename") { renaming = o },
                                HeaderAction(R.drawable.ic_chevron_left, "Уровень выше", "outline-up", enabled = o.item.level > 1) {
                                    act("Не удалось сменить уровень") { pages.shiftOutlineItem(entryId, o.item.id, -1) }
                                },
                                HeaderAction(R.drawable.ic_chevron_right, "Уровень ниже", "outline-down", enabled = o.item.level < Outline.LEVELS) {
                                    act("Не удалось сменить уровень") { pages.shiftOutlineItem(entryId, o.item.id, 1) }
                                },
                                HeaderAction(R.drawable.ic_delete, "Удалить", "outline-delete") {
                                    act("Не удалось удалить пункт") {
                                        val before = pages.removeOutlineItem(entryId, o.item.id)
                                        undo.moved("Пункт удалён", "Не удалось вернуть пункт") { pages.restoreOutlineItem(entryId, o.item.id, before) }
                                    }
                                },
                            ),
                        )
                    }
                    Box(
                        Modifier.size(40.dp).testTag("outline-drag-$index")
                            .onPointersLifted { drag?.lift() }
                            .draggableHandle(
                                onDragStarted = { drag = PageDrag(index) },
                                onDragStopped = {
                                    val end = drag?.end(shown.indexOfFirst { it.item.id == o.item.id })
                                    drag = null
                                    fun back() { shown.clear(); shown.addAll(Outline.visible(outline) { it.item }) }
                                    if (end is PageDragEnd.Move) {
                                        val before = Outline.dropBefore(items, shown.map { it.item.id }, o.item.id)
                                        val next = Outline.moved(items, o.item.id, before)
                                        // dropped among its own children: nothing to store
                                        if (next == items) back() else act("Не удалось переставить пункт") {
                                            try {
                                                pages.moveOutlineItem(entryId, o.item.id, before)
                                            } catch (e: Exception) {
                                                ui { back() }
                                                throw e
                                            }
                                        }
                                    } else back()
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_drag_indicator), contentDescription = "Переставить пункт", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item(key = "add") {
            TextButton(onClick = onAdd, modifier = Modifier.heightIn(min = 48.dp).testTag("outline-add")) { Text("+ Страница в оглавление") }
        }
    }
    renaming?.let { o ->
        RenameDialog(o.item.title, onDismiss = { renaming = null }) { title ->
            renaming = null
            act("Не удалось переименовать") { pages.renameOutlineItem(o.item.id, title) }
        }
    }
}
