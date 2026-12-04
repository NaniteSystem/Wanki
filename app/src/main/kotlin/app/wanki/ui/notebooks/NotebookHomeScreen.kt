package app.wanki.ui.notebooks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wanki.R
import app.wanki.data.EndlessPagesException
import app.wanki.data.EntryEntity
import app.wanki.data.EntryWithCount
import app.wanki.data.LessonSchedule
import app.wanki.data.LessonTitles
import app.wanki.reminders.Reminders
import kotlinx.coroutines.launch
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import app.wanki.data.PageEntity
import app.wanki.data.PageSize
import app.wanki.data.SectionChoice
import app.wanki.data.SectionEntity
import app.wanki.data.SubjectColor
import app.wanki.data.TrashKind
import app.wanki.graph
import app.wanki.ui.common.AppDialog
import app.wanki.ui.common.HeaderAction
import app.wanki.ui.common.ItemMenu
import app.wanki.ui.common.ListCard
import app.wanki.ui.common.ListState
import app.wanki.ui.common.LocalUndo
import app.wanki.ui.common.PageThumbnail
import app.wanki.ui.common.RenameDialog
import app.wanki.ui.common.ScreenHeader
import app.wanki.ui.common.listAction
import app.wanki.ui.common.rememberUiScope
import app.wanki.ui.common.ui
import app.wanki.ui.theme.OnSubject
import app.wanki.ui.theme.fill
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState

/**
 * A notebook: its sections as coloured tabs (on the left, on top on phones) and the entries of the chosen one.
 * Long press on a tab or an entry opens its menu; the handle of an entry drags it to a new place.
 */
@Composable
fun NotebookHomeScreen(
    notebookId: String,
    initialSectionId: String?,
    onBack: () -> Unit,
    /** The chosen section changed. */
    onSection: (sectionId: String) -> Unit,
    onOpenPage: (pageId: String) -> Unit,
) {
    val graph = LocalContext.current.graph
    val repository = graph.repository
    val undo = LocalUndo.current
    val scope = rememberUiScope()
    val notebook by remember(notebookId) { repository.observeNotebook(notebookId) }.collectAsState(null)
    val sections by remember(notebookId) { repository.observeSections(notebookId) }.collectAsState<List<SectionEntity>, List<SectionEntity>?>(null)
    val entries by remember(notebookId) { repository.observeEntries(notebookId) }.collectAsState<List<EntryWithCount>, List<EntryWithCount>?>(null)
    val firstPages by remember(notebookId) { repository.observeFirstPages(notebookId) }.collectAsState(emptyList())
    var selectedId by rememberSaveable(notebookId) { mutableStateOf(initialSectionId) }
    val selected = sections?.let { s -> s.firstOrNull { it.id == selectedId } ?: s.firstOrNull() }
    var sectionDialog by remember { mutableStateOf<SectionDialogFor?>(null) }
    var renaming by remember { mutableStateOf<EntryEntity?>(null) }
    var moving by remember { mutableStateOf<EntryEntity?>(null) }
    var settings by remember { mutableStateOf(false) }
    var timetable by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) scope.launch { undo.say("Без разрешения на уведомления напоминаний о парах не будет") }
    }
    val lessons = remember(notebook?.schedule) { LessonSchedule.decode(notebook?.schedule.orEmpty()) }

    fun select(id: String) { selectedId = id; onSection(id) }
    fun act(failure: String, block: suspend () -> Unit) = scope.listAction(undo, failure, block)
    fun startLesson() = act("Не удалось начать пару") {
        val (entry, page) = repository.startLesson(notebookId, selected?.id)
        ui { select(entry.sectionId); onOpenPage(page.id) }
    }
    fun newEntry() = selected?.let { s ->
        act("Не удалось создать запись") {
            val (_, page) = repository.createEntry(s.id)
            ui { onOpenPage(page.id) }
        }
    }
    fun openEntry(id: String) = act("Не удалось открыть запись") {
        val page = repository.openEntry(id)
        ui { onOpenPage(page.id) }
    }
    fun sectionMenu(s: SectionEntity, wide: Boolean): List<HeaderAction> {
        val all = sections.orEmpty()
        val i = all.indexOf(s)
        return listOf(
            HeaderAction(R.drawable.ic_edit, "Название и цвет", "section-edit") { sectionDialog = SectionDialogFor(s) },
            HeaderAction(if (wide) R.drawable.ic_arrow_upward else R.drawable.ic_chevron_left, if (wide) "Выше" else "Левее", "section-before", enabled = i > 0) {
                act("Не удалось переставить раздел") { repository.moveSection(notebookId, i, i - 1) }
            },
            HeaderAction(
                if (wide) R.drawable.ic_arrow_downward else R.drawable.ic_chevron_right, if (wide) "Ниже" else "Правее", "section-after",
                enabled = i in 0 until all.lastIndex,
            ) { act("Не удалось переставить раздел") { repository.moveSection(notebookId, i, i + 1) } },
            HeaderAction(R.drawable.ic_delete, "Удалить", "section-delete") { undo.deleted(TrashKind.SECTION, s.id) },
        )
    }

    val shown = entries?.filter { it.entry.sectionId == selected?.id }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                notebook?.title.orEmpty(), onBack = onBack, subtitleMaxLines = 1,
                subtitle = listOfNotNull(notebook?.term?.takeIf { it.isNotBlank() }, LessonSchedule.summary(lessons).takeIf { it.isNotEmpty() })
                    .joinToString(" · ").takeIf { it.isNotEmpty() },
                primary = listOf(HeaderAction(R.drawable.ic_add, "Новая запись", "entry-new", enabled = selected != null) { newEntry() }),
                menu = listOfNotNull(
                    HeaderAction(R.drawable.ic_add, "Новый раздел", "menu-section-new") { sectionDialog = SectionDialogFor(null) },
                    selected?.let { s -> HeaderAction(R.drawable.ic_edit, "Изменить раздел", "menu-section-edit") { sectionDialog = SectionDialogFor(s) } },
                    HeaderAction(R.drawable.ic_settings, "Настройки тетради", "menu-notebook-settings", enabled = notebook != null) { settings = true },
                    HeaderAction(R.drawable.ic_calendar_month, "Расписание пар", "menu-schedule", enabled = notebook != null) { timetable = true },
                    notebook?.let { nb ->
                        HeaderAction(if (nb.archived) R.drawable.ic_unarchive else R.drawable.ic_archive, if (nb.archived) "Вернуть из архива" else "В архив", "menu-archive") {
                            act("Не удалось изменить архив") { repository.setArchived(nb.id, !nb.archived) }
                        }
                    },
                ),
            )
            val tabs: @Composable () -> Unit = {
                sections.orEmpty().forEach { s ->
                    SectionTab(s, s.id == selected?.id, wide, sectionMenu(s, wide), count = entries.orEmpty().count { it.entry.sectionId == s.id }) { select(s.id) }
                }
                TextButton(onClick = { sectionDialog = SectionDialogFor(null) }, modifier = Modifier.heightIn(min = 48.dp).testTag("section-new")) { Text("+ Раздел") }
            }
            val list: @Composable () -> Unit = {
                ListState(
                    loading = sections == null || shown == null,
                    isEmpty = sections.orEmpty().isEmpty() || shown.orEmpty().isEmpty(),
                    emptyTitle = if (selected == null) "Нет разделов" else "В разделе «${selected.title}» пока пусто",
                    emptyHint = "«Начать пару» создаст запись с номером и датой и откроет её",
                    emptyAction = HeaderAction(R.drawable.ic_play_circle, "Начать пару", "start-lesson-empty") { startLesson() },
                ) {
                    EntryGrid(
                        sectionId = selected!!.id, stored = shown.orEmpty(), firstPages = firstPages.associateBy { it.entryId },
                        pageSize = notebook?.let { runCatching { PageSize.valueOf(it.pageSize) }.getOrNull() } ?: PageSize.A4,
                        onOpen = ::openEntry,
                        onMove = { from, to, onFailed ->
                            act("Не удалось переставить запись") {
                                try {
                                    repository.moveEntryWithin(selected.id, from, to)
                                } catch (e: Exception) {
                                    ui { onFailed() } // show the stored order again
                                    throw e
                                }
                            }
                        },
                        menu = { e ->
                            listOf(
                                HeaderAction(R.drawable.ic_edit, "Переименовать", "rename") { renaming = e },
                                HeaderAction(R.drawable.ic_move_item, "Перенести…", "move") { moving = e },
                                HeaderAction(R.drawable.ic_delete, "Удалить", "delete") { undo.deleted(TrashKind.ENTRY, e.id) },
                            )
                        },
                    )
                }
            }
            if (wide) Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.width(208.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 4.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) { tabs() }
                Box(Modifier.weight(1f)) { list() }
            } else {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                ) { tabs() }
                Box(Modifier.weight(1f)) { list() }
            }
        }
        if (!shown.isNullOrEmpty()) ExtendedFloatingActionButton(
            onClick = { startLesson() },
            icon = { Icon(painterResource(R.drawable.ic_play_circle), contentDescription = null) },
            text = { Text("Начать пару") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("start-lesson"),
        )
    }

    sectionDialog?.let { d ->
        SectionDialog(d.section, next = SubjectColor.at(sections.orEmpty().size), onDismiss = { sectionDialog = null }) { title, color ->
            sectionDialog = null
            act("Не удалось сохранить раздел") {
                if (d.section != null) repository.setSection(d.section.id, title, color.name)
                else repository.createSection(notebookId, title, color.name).let { s -> ui { select(s.id) } }
            }
        }
    }
    renaming?.let { e ->
        RenameDialog(e.title, onDismiss = { renaming = null }) { title ->
            renaming = null
            act("Не удалось переименовать") { repository.renameEntry(e.id, title) }
        }
    }
    moving?.let { e ->
        MoveEntryDialog(e, onDismiss = { moving = null }) { target ->
            moving = null
            act("Не удалось перенести запись") {
                try {
                    repository.moveEntry(e.id, target.section.id)
                } catch (x: EndlessPagesException) {
                    undo.say("Бесконечные страницы можно перенести только в тетрадь с бесконечными страницами")
                }
            }
        }
    }
    if (timetable) {
        ScheduleDialog(lessons, sections.orEmpty(), onDismiss = { timetable = false }) { slots ->
            timetable = false
            if (slots.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Reminders.canNotify(context)) {
                notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            graph.appScope.listAction(undo, "Не удалось сохранить расписание") {
                repository.setSchedule(notebookId, slots)
                Reminders.schedule(context.applicationContext)
            }
        }
    }
    notebook?.takeIf { settings }?.let { nb ->
        NotebookSettingsDialog(nb, onDismiss = { settings = false }) { f ->
            settings = false
            graph.appScope.listAction(undo, "Не удалось сохранить настройки") { repository.saveNotebookForm(nb.id, f) }
        }
    }
}

/** The section dialog is open for a new section ([section] null) or an existing one. */
private class SectionDialogFor(val section: SectionEntity?)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SectionTab(section: SectionEntity, selected: Boolean, wide: Boolean, menu: List<HeaderAction>, count: Int, onClick: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val color = SubjectColor.of(section.color, section.id).fill
    val shape = MaterialTheme.shapes.small
    Box {
        Row(
            (if (wide) Modifier.fillMaxWidth() else Modifier.widthIn(max = 220.dp))
                .heightIn(min = 48.dp).clip(shape)
                .background(if (selected) color else MaterialTheme.colorScheme.surfaceContainer)
                .combinedClickable(onClick = onClick, onLongClick = { open = true })
                .semantics { this.selected = selected; role = Role.Tab }
                .testTag("section-${section.id}")
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // the section's colour on a tab that is not chosen
            Box(Modifier.padding(end = 10.dp).width(6.dp).heightIn(min = 48.dp).background(color))
            val text = if (selected) OnSubject else MaterialTheme.colorScheme.onSurface
            Text(
                section.title, color = text, style = MaterialTheme.typography.labelLarge, maxLines = if (wide) 2 else 1, overflow = TextOverflow.Ellipsis,
                modifier = if (wide) Modifier.weight(1f) else Modifier.weight(1f, fill = false),
            )
            if (count > 0) Text("$count", color = text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 8.dp))
        }
        ItemMenu(expanded = open, onDismiss = { open = false }, items = menu)
    }
}

/** The entries of a section as cards; opens at the newest (last) one. */
@Composable
private fun EntryGrid(
    sectionId: String, stored: List<EntryWithCount>, firstPages: Map<String?, PageEntity>, pageSize: PageSize,
    onOpen: (String) -> Unit, onMove: (from: Int, to: Int, onFailed: () -> Unit) -> Unit, menu: (EntryEntity) -> List<HeaderAction>,
) {
    // the order on screen while dragging; the database order replaces it once the move is stored
    val shown = remember(sectionId, stored) { mutableStateListOf<EntryWithCount>().apply { addAll(stored) } }
    var drag by remember { mutableStateOf<PageDrag?>(null) }
    val grid = rememberLazyGridState()
    LaunchedEffect(sectionId) { grid.scrollToItem(stored.lastIndex.coerceAtLeast(0)) }
    val reorder = rememberReorderableLazyGridState(grid) { from, to -> shown.add(to.index, shown.removeAt(from.index)) }
    LazyVerticalGrid(
        GridCells.Adaptive(280.dp),
        Modifier.fillMaxSize().testTag("entries"),
        state = grid,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 88.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(shown, key = { _, e -> e.entry.id }) { index, e ->
            ReorderableItem(reorder, key = e.entry.id) {
                ListCard("entry-${e.entry.id}", pinned = false, menu = menu(e.entry), onClick = { onOpen(e.entry.id) }) {
                    Row(Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(56.dp, 76.dp), contentAlignment = Alignment.Center) {
                            firstPages[e.entry.id]?.let { PageThumbnail(it, Modifier.fillMaxWidth().heightIn(max = 76.dp), pageSize) }
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(e.entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                LessonTitles.details(e.entry, e.pageCount), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            Modifier.size(48.dp).testTag("entry-drag-$index")
                                .onPointersLifted { drag?.lift() }
                                .draggableHandle(
                                    onDragStarted = { drag = PageDrag(index) },
                                    onDragStopped = {
                                        val end = drag?.end(shown.indexOfFirst { it.entry.id == e.entry.id })
                                        drag = null
                                        when (end) {
                                            // a cancelled gesture stores nothing: back to the stored order
                                            PageDragEnd.Restore -> { shown.clear(); shown.addAll(stored) }
                                            is PageDragEnd.Move -> onMove(end.from, end.to) { shown.clear(); shown.addAll(stored) }
                                            PageDragEnd.Stay, null -> {}
                                        }
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_drag_indicator), contentDescription = "Переставить запись ${index + 1}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Name and colour of a section ([initial] null = a new one, in colour [next]). */
@Composable
private fun SectionDialog(initial: SectionEntity?, next: SubjectColor, onDismiss: () -> Unit, onSave: (String, SubjectColor) -> Unit) {
    var title by rememberSaveable { mutableStateOf(initial?.title ?: "") }
    var color by rememberSaveable { mutableStateOf(initial?.let { SubjectColor.of(it.color, it.id) } ?: next) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Новый раздел" else "Раздел") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Название") }, singleLine = true, modifier = Modifier.testTag("section-title"))
                Text("Цвет", style = MaterialTheme.typography.labelLarge)
                SubjectColorPicker(color, { color = it }, "section-color")
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title.trim(), color) }, enabled = title.isNotBlank(), modifier = Modifier.testTag("section-save")) {
                Text(if (initial == null) "Создать" else "Сохранить")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** «Перенести запись»: every section of every notebook but the entry's own. */
@Composable
private fun MoveEntryDialog(entry: EntryEntity, onDismiss: () -> Unit, onPick: (SectionChoice) -> Unit) {
    val repository = LocalContext.current.graph.repository
    val choices by produceState<List<SectionChoice>?>(null) { value = ui { repository.sectionChoices().filter { it.section.id != entry.sectionId } } }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Перенести запись") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                choices.orEmpty().groupBy { it.section.notebookId }.forEach { (id, list) ->
                    item(key = "nb-$id") {
                        Text(list[0].notebookTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                    }
                    items(list, key = { it.section.id }) { c ->
                        TextButton(
                            onClick = { onPick(c) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("move-entry-${c.section.id}"),
                        ) { Text(c.section.title, modifier = Modifier.fillMaxWidth()) }
                    }
                }
                if (choices?.isEmpty() == true) item { Text("Больше нет разделов") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
