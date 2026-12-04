package app.wanki.ui.notebooks

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import app.wanki.data.Cover
import app.wanki.data.EntryEntity
import app.wanki.data.EntryPlace
import app.wanki.data.ShelfFilter
import app.wanki.data.SubjectIcon
import app.wanki.search.SearchSources
import kotlinx.coroutines.flow.flowOf
import app.wanki.data.SourceKind
import app.wanki.ink.InkRect
import app.wanki.ink.InkStroke
import app.wanki.input.AutoPage
import app.wanki.data.PageMode
import androidx.compose.material3.ElevatedAssistChip
import androidx.compose.ui.platform.LocalDensity
import app.wanki.ui.common.ui
import app.wanki.ui.common.ErrorSnackbar
import app.wanki.ui.common.rememberUiScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.wanki.data.NotebookKind
import app.wanki.data.PageEntity
import app.wanki.data.PageSearchHit
import app.wanki.search.SearchMatch
import app.wanki.data.PageOrder
import app.wanki.data.PageSize
import app.wanki.data.PageTemplate
import app.wanki.data.area
import app.wanki.R
import androidx.compose.ui.text.style.TextOverflow
import app.wanki.data.ListOrder
import app.wanki.data.NotebookEntity
import app.wanki.data.Settings.Companion.SECTION_NOTEBOOKS
import app.wanki.data.TrashKind
import app.wanki.ui.common.ListActions
import app.wanki.ui.common.ListCard
import app.wanki.ui.common.LocalUndo
import app.wanki.ui.common.listAction
import app.wanki.ui.common.RenameDialog
import app.wanki.ui.common.itemMenu
import app.wanki.ui.common.sortMenu
import java.text.DateFormat
import java.util.Date
import app.wanki.graph
import app.wanki.ui.common.HeaderAction
import app.wanki.ui.common.ListState
import app.wanki.ui.common.NotebookLanguages
import app.wanki.ui.common.ScreenHeader
import app.wanki.ui.common.label
import app.wanki.ui.common.languageName
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import android.content.ActivityNotFoundException
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CancellationException
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import app.wanki.importer.ImportResult
import app.wanki.importer.PageImporter
import java.io.File
import app.wanki.importer.OfficeFiles
import app.wanki.input.PageMargins
import app.wanki.importer.message
import app.wanki.ui.common.AppCard
import app.wanki.ui.common.readSelection
import kotlinx.coroutines.launch

/** The shelf: notebooks as covers, filtered by semester; «Начать пару» on each. */
@Composable
fun NotebooksScreen(
    onOpen: (notebookId: String) -> Unit,
    /** An entry just made, at its page. */
    onOpenEntry: (EntryEntity, PageEntity) -> Unit,
    onOpenHit: (PageSearchHit, query: String) -> Unit,
    onOpenPlace: (EntryPlace) -> Unit,
) {
    val graph = LocalContext.current.graph
    val notebooks by remember { graph.repository.observeNotebooks(NotebookKind.NOTEBOOK) }.collectAsState(null)
    val sort = graph.settings.listSort(SECTION_NOTEBOOKS)
    var term by rememberSaveable { mutableStateOf<String?>(null) }
    var archive by rememberSaveable { mutableStateOf(false) }
    val terms = remember(notebooks) { ShelfFilter.terms(notebooks.orEmpty().map { it.notebook }) }
    val archived = notebooks.orEmpty().any { it.notebook.archived }
    // a filter whose last notebook is gone shows everything again
    val filter = ShelfFilter(term?.takeIf { it in terms }, archive && archived)
    val sorted = remember(notebooks, sort, filter) {
        ListOrder.sort(
            notebooks.orEmpty().filter { filter.shows(it.notebook) }, sort,
            { it.notebook.pinned }, { it.notebook.title }, { it.notebook.updatedAt }, { it.notebook.createdAt },
        )
    }
    val undo = LocalUndo.current
    val scope = rememberUiScope()
    val actions = remember { ListActions(graph.repository, undo, graph.appScope) }
    var renaming by remember { mutableStateOf<NotebookEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var settingsFor by remember { mutableStateOf<NotebookEntity?>(null) }
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<PageSearchHit>>(emptyList()) }
    var places by remember { mutableStateOf<List<EntryPlace>>(emptyList()) }
    LaunchedEffect(query) {
        delay(250)
        ui {
            places = graph.repository.searchEntries(query)
            hits = graph.repository.searchPages(query, NotebookKind.NOTEBOOK)
        }
    }
    fun startLesson(id: String) = scope.listAction(undo, "Не удалось начать пару") {
        val (entry, page) = graph.repository.startLesson(id)
        ui { onOpenEntry(entry, page) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                "Тетради", subtitle = "Рукописный текст распознаётся автоматически, по нему работает поиск",
                menu = sortMenu(graph.settings, SECTION_NOTEBOOKS),
            )
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("Поиск по тетрадям") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            if (query.isNotBlank()) {
                LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hits.isEmpty() && places.isEmpty()) item { Text("Ничего не найдено", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(places, key = { "entry-${it.entryId}" }) { p ->
                        AppCard(Modifier.fillMaxWidth().clickable { onOpenPlace(p) }.testTag("entry-hit-${p.entryId}")) {
                            Column(Modifier.padding(12.dp)) {
                                Text(p.title, style = MaterialTheme.typography.labelLarge)
                                Text(SearchSources.entryDetail(p), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    items(hits, key = { it.pageId }) { h ->
                        AppCard(Modifier.fillMaxWidth().clickable { onOpenHit(h, query) }) {
                            Column(Modifier.padding(12.dp)) {
                                Text(SearchSources.pageTitle(h), style = MaterialTheme.typography.labelLarge)
                                Text(SearchMatch.snippet(h.foundText(query), query), maxLines = 3)
                            }
                        }
                    }
                }
            } else ListState(
                loading = notebooks == null, isEmpty = notebooks.orEmpty().isEmpty(),
                emptyTitle = "Пока нет тетрадей", emptyHint = "Заведите тетрадь для предмета: лекции, семинары, домашние задания",
                emptyAction = HeaderAction(R.drawable.ic_book_2, "Новая тетрадь", "notebooks-empty-new") { creating = true },
            ) {
                Column(Modifier.fillMaxSize()) {
                    if (terms.isNotEmpty() || archived) LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            FilterChip(!filter.archive && filter.term == null, { term = null; archive = false }, { Text("Все") }, modifier = Modifier.testTag("term-all"))
                        }
                        items(terms) { t ->
                            FilterChip(!filter.archive && filter.term == t, { term = t; archive = false }, { Text(t) }, modifier = Modifier.testTag("term-$t"))
                        }
                        if (archived) item {
                            FilterChip(filter.archive, { archive = !filter.archive }, { Text("Архив") }, modifier = Modifier.testTag("term-archive"))
                        }
                    }
                    if (sorted.isEmpty()) Text(
                        "Все тетради в архиве", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
                    )
                    LazyVerticalGrid(
                        GridCells.Adaptive(150.dp),
                        Modifier.fillMaxSize(),
                        // the floating button must not cover the last row's «Начать пару»
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(sorted, key = { it.notebook.id }) { n ->
                            val nb = n.notebook
                            ListCard(
                                "notebook-${nb.id}", nb.pinned,
                                listOf(HeaderAction(R.drawable.ic_play_circle, "Начать пару", "start-lesson") { startLesson(nb.id) }) +
                                    itemMenu(
                                        nb.pinned,
                                        onRename = { renaming = nb },
                                        onDuplicate = { actions.duplicateNotebook(nb.id) },
                                        onPin = { actions.pin(TrashKind.NOTEBOOK, nb.id, !nb.pinned) },
                                        onDelete = { undo.deleted(TrashKind.NOTEBOOK, nb.id) },
                                        onSettings = { settingsFor = nb },
                                    ) +
                                    HeaderAction(if (nb.archived) R.drawable.ic_unarchive else R.drawable.ic_archive, if (nb.archived) "Вернуть из архива" else "В архив", "archive") {
                                        graph.appScope.listAction(undo, "Не удалось изменить архив") { graph.repository.setArchived(nb.id, !nb.archived) }
                                    },
                                onClick = { onOpen(nb.id) },
                            ) {
                                Column {
                                    NotebookCover(nb.title, nb.subjectColor, SubjectIcon.of(nb.icon), Cover.of(nb.cover), Modifier.fillMaxWidth().aspectRatio(0.9f))
                                    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                            if (nb.term.isNotBlank()) Text(nb.term, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${n.entryCount} зап. · ${n.pageCount} стр.",
                                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(nb.updatedAt)),
                                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        IconButton(onClick = { startLesson(nb.id) }, modifier = Modifier.testTag("start-lesson-${nb.id}")) {
                                            Icon(painterResource(R.drawable.ic_play_circle), contentDescription = "Начать пару", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!notebooks.isNullOrEmpty()) ExtendedFloatingActionButton(
            onClick = { creating = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Text("+ Тетрадь") }
    }

    renaming?.let { nb ->
        RenameDialog(nb.title, onDismiss = { renaming = null }) { actions.renameNotebook(nb.id, it); renaming = null }
    }

    if (creating) {
        NotebookSettingsDialog(null, onDismiss = { creating = false }, terms = terms) { f ->
            creating = false
            graph.appScope.listAction(undo, "Не удалось создать тетрадь") {
                val n = graph.repository.createNotebook(f.title, f.template, f.language, f.pageSize, f.landscape, f.look, firstEntry = false, pageMode = f.pageMode)
                onOpen(n.id)
            }
        }
    }
    settingsFor?.let { nb ->
        NotebookSettingsDialog(nb, onDismiss = { settingsFor = null }, terms = terms) { f ->
            settingsFor = null
            graph.appScope.listAction(undo, "Не удалось сохранить настройки") { graph.repository.saveNotebookForm(nb.id, f) }
        }
    }
}

/**
 * A launcher of the system's multiple-documents picker for the given MIME types, or null where results cannot be
 * received. Tests answer it through [PicturePickers.registry].
 */
@Composable
private fun rememberDocumentsPicker(onPicked: (List<Uri>) -> Unit): ((Array<String>) -> Unit)? {
    val owner = PicturePickers.registry?.let { r ->
        remember(r) { object : ActivityResultRegistryOwner { override val activityResultRegistry = r } }
    } ?: LocalActivityResultRegistryOwner.current ?: return null
    var launch: ((Array<String>) -> Unit)? = null
    CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) onPicked(uris)
        }
        launch = { types -> launcher.launch(types) }
    }
    return launch
}


/**
 * The pages of one entry of a notebook (the one [initialPageId] belongs to), as the notebook shows them: one under another
 * ([FeedState]) or one at a time, with page navigation. Writing at the bottom of the last page adds the next one.
 */
@Composable
fun NotebookScreen(
    notebookId: String, initialPageId: String?, onBack: () -> Unit, onGrid: (currentPageId: String) -> Unit,
    /** Search query whose lines are marked on the opening page. */
    highlight: String? = null,
    /** The highlight has been shown: the caller drops it from the route. */
    onHighlightShown: () -> Unit = {},
    /** A card's source area `"x,y,w,h"`, outlined on the opening page. */
    area: String? = null,
    onOpenCard: (cardId: String) -> Unit = {},
    /** A page of another entry of the notebook (a bookmark). */
    onOpenPage: (pageId: String) -> Unit = {},
    onSearch: (currentPageId: String) -> Unit = {},
) {
    val graph = LocalContext.current.graph
    app.wanki.input.OpenTrace.mark("NotebookScreen composing")
    val undo = LocalUndo.current
    var settingsRev by remember { mutableStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    // the opening page's ink is read now, with the notebook and its pages: the page composes from those, without
    // waiting for the queries and the flow below
    val scope = rememberUiScope()
    val preload = remember(notebookId) {
        scope.preloadInk(graph, notebookId, initialPageId)
    }
    val opening by produceState<Opening?>(null, preload) {
        // not read ahead: read it here, so the pages still come
        value = preload.opening.await() ?: ui { graph.repository.notebook(notebookId)?.let { nb ->
            val read = graph.repository.openingPages(notebookId, initialPageId)
            Opening(nb, read, openingEntry(graph, read))
        } }
    }
    val stored by produceState<NotebookEntity?>(null, notebookId, settingsRev) { value = ui { graph.repository.notebook(notebookId) } }
    val notebook = stored ?: opening?.notebook
    val entryId = opening?.pages?.firstOrNull()?.entryId
    val storedEntry by remember(entryId) { entryId?.let { graph.repository.observeEntry(it) } ?: flowOf(null) }.collectAsState(null)
    val entry = storedEntry ?: opening?.entry
    val flowPages by remember(entryId) { entryId?.let { graph.repository.observeEntryPages(it) } ?: flowOf<List<PageEntity>?>(null) }
        .collectAsState<List<PageEntity>?, List<PageEntity>?>(null)
    // nothing to show: a notebook without entries has no pages
    LaunchedEffect(opening) { if (opening?.pages?.isEmpty() == true) onBack() }
    val pages = flowPages ?: opening?.pages ?: emptyList()
    var index by rememberSaveable(notebookId) { mutableStateOf<Int?>(null) }
    // the page at [index]: pages put in before it, or moved, do not turn the page being read
    var shownId by rememberSaveable(notebookId) { mutableStateOf<String?>(null) }
    // a page that was just added: the current page stays on screen until it arrives through the flow
    val adder = remember(notebookId) { PageAdder(scope) }
    val addError by adder.error.collectAsState()

    if (notebook != null) app.wanki.input.OpenTrace.mark("notebook arrived")
    if (pages.isNotEmpty()) app.wanki.input.OpenTrace.mark("pages arrived")
    // the opening page is known as soon as the pages are: no frame waits for the index to be stored
    val initialIndex = if (pages.isEmpty()) null else initialPageId?.let { id -> pages.indexOfFirst { it.id == id }.takeIf { it >= 0 } } ?: 0
    androidx.compose.runtime.SideEffect { if (index == null && initialIndex != null) index = initialIndex }
    val nb = notebook ?: return
    val i = PageOrder.keep(pages.map { it.id }, shownId, index ?: initialIndex ?: return)
    val pageUi = rememberPageUi()
    val locked = nb.readOnly || entry?.readOnly == true
    androidx.compose.runtime.SideEffect { pageUi.locked = locked }
    val panelState = rememberSidePanel(graph.settings)
    val density = LocalDensity.current
    val areaOf = { id: String ->
        area.takeIf { id == initialPageId }?.split(',')?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 4 }?.let { (x, y, w, h) -> InkRect(x, y, x + w, y + h) }
    }
    val mode = PageMode.of(nb.pageMode)
    if (pages.isEmpty()) return
    val feed = if (mode == PageMode.FEED) remember(entryId, preload) {
        app.wanki.input.OpenTrace.mark("feed created")
        FeedState(graph, scope, nb, pages, pageUi, density).also { f ->
            // the marks belong to the page the search hit opened; once the reader turns away they are not shown again
            val first = pages[i.coerceIn(pages.indices)]
            f.open(first, preload, highlight.takeIf { first.id == initialPageId }, onHighlightShown, areaOf(first.id))
        }
    } else null
    if (feed != null) {
        feed.sheets() // a sheet that changed its size lays the feed out again
        androidx.compose.runtime.SideEffect { feed.update(nb, pages) }
    }
    val shownIndex = feed?.viewport?.current?.takeIf { it in pages.indices } ?: i.coerceIn(pages.indices)
    val page = pages.getOrNull(shownIndex) ?: return
    // kept for recreation and for the other way of showing the pages
    androidx.compose.runtime.SideEffect {
        if (feed == null || feed.viewport.hasLayout) { index = shownIndex; shownId = page.id }
    }
    // a page whose stored ink was rewritten under its editor gets a new one, from this row
    var reopened by remember { mutableStateOf<PageEntity?>(null) }
    val state = feed?.active?.state ?: remember(page.id, reopened?.takeIf { it.id == page.id }) {
        app.wanki.input.OpenTrace.mark("editor state created")
        PageEditorState(
            graph, nb, reopened?.takeIf { it.id == page.id && it.updatedAt > page.updatedAt } ?: page, infinite = false, ui = pageUi, preload = preload,
            highlightQuery = highlight.takeIf { page.id == initialPageId && reopened == null },
            onHighlightShown = onHighlightShown, sourceArea = areaOf(page.id).takeIf { reopened == null },
        ).also { s ->
            s.onReopen = { row -> reopened = row }
            s.startLoad(scope)
        }
    }
    fun goTo(target: Int) {
        val to = target.coerceIn(0, pages.lastIndex)
        if (feed != null) feed.scrollTo(pages[to].id) else { index = to; shownId = pages[to].id }
    }
    LaunchedEffect(pages, adder.pendingIndex) {
        adder.arrived(pages.size)?.let(::goTo)
    }
    // after a jump further than the next page: the way back, for a while
    var returnTo by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(returnTo) { if (returnTo != null) { delay(RETURN_MS); returnTo = null } }
    fun jumpFrom(id: String, to: Int) {
        if (kotlin.math.abs(pages.indexOfFirst { it.id == id } - to) > 1) returnTo = id
    }
    fun addPage() = adder.add(pages.size) { graph.repository.addPage(nb, entryId = page.entryId) }
    fun newEntry() = graph.appScope.listAction(undo, "Не удалось создать запись") {
        val section = page.entryId?.let { graph.repository.entry(it) }?.sectionId ?: error("page ${page.id} has no entry")
        val (_, first) = graph.repository.createEntry(section)
        ui { onOpenPage(first.id) }
    }
    // a page that adds itself is like the one it follows
    fun addLike(last: PageEntity, jump: Boolean) = adder.add(pages.size, jump) {
        graph.repository.addPage(nb, runCatching { PageTemplate.valueOf(last.template) }.getOrNull(), entryId = last.entryId, landscape = last.landscape)
    }
    fun onWritten(s: PageEditorState, stroke: InkStroke) {
        val at = pages.indexOfFirst { it.id == s.page.id }
        val written = stroke.bounds() ?: return
        if (AutoPage.afterStroke(at, pages.size, written, s.bounds, s.endless, adder.pendingIndex != null)) addLike(s.page, jump = false)
    }
    androidx.compose.runtime.SideEffect {
        if (feed != null) {
            feed.onWritten = ::onWritten
            feed.adding = { adder.pendingIndex != null }
            feed.onPulled = { (feed.loaded[pages.last().id]?.state?.page ?: pages.last()).let { addLike(it, jump = true) } }
            feed.scrub.onJump = { from -> jumpFrom(from, feed.viewport.current) }
        } else {
            state.notebook = nb
            state.adopt(page)
            state.layer.onWritten = { onWritten(state, it) }
        }
    }
    androidx.compose.runtime.SideEffect {
        pageUi.carry = { s, spaced -> carryOver(graph, undo, s, nb, pages.getOrNull(pages.indexOfFirst { it.id == s.page.id } + 1), spaced) }
        pageUi.flow = { s, tail, size, color ->
            flowText(graph, undo, s.page, nb, pages.getOrNull(pages.indexOfFirst { it.id == s.page.id } + 1), tail, size, color)
        }
    }
    var moving by remember { mutableStateOf(false) }
    var bookmarking by rememberSaveable { mutableStateOf<String?>(null) }
    var outlining by remember { mutableStateOf<OutlineDraft?>(null) }
    val bookmarks by remember(notebookId) { graph.repository.notebookPages.observeBookmarks(notebookId) }.collectAsState(emptyList())
    val bookmarkOf = remember(bookmarks) { bookmarks.associate { it.bookmark.pageId to it.bookmark } }
    val outline by remember(entryId) { entryId?.let { graph.repository.notebookPages.observeOutline(it) } ?: flowOf(emptyList()) }.collectAsState(emptyList())
    val pageActions = remember(undo) { PageActions(graph, undo) }
    // an outline item's area, shown once its page is open
    var place by remember { mutableStateOf<Pair<String, InkRect>?>(null) }
    val editorOnScreen by rememberUpdatedState(state)
    LaunchedEffect(place) {
        val (id, r) = place ?: return@LaunchedEffect
        val editor = snapshotFlow { if (feed != null) feed.loaded[id]?.state else editorOnScreen.takeIf { it.page.id == id } }.filterNotNull().first()
        snapshotFlow { editor.loaded }.first { it }
        ui { editor.showArea(r) }
        if (place?.first == id && place?.second == r) place = null
    }
    fun addPageToOutline() {
        // the first line of the page as recognised
        outlining = OutlineDraft(page.id, null) { graph.repository.pageLines(page.id).minByOrNull { it.lineIndex }?.shown }
    }
    fun addSelectionToOutline() {
        val area = state.layer.selectionBounds() ?: return
        outlining = OutlineDraft(state.page.id, area) { readSelection(graph, state.layer, nb.language)?.text }
    }
    fun show(id: String, area: InkRect? = null) {
        val to = pages.indexOfFirst { it.id == id }
        if (to < 0) return
        panelState.picked()
        jumpFrom(page.id, to)
        goTo(to)
        place = area?.let { id to it }
    }
    val panel = SidePanel(panelState) { tab ->
        when (tab) {
            PanelTab.PAGES -> if (entryId != null) {
                val grid = rememberLazyGridState(initialFirstVisibleItemIndex = shownIndex)
                PagesPane(
                    entryId, pages, runCatching { PageSize.valueOf(nb.pageSize) }.getOrDefault(PageSize.A4), pageActions, onOpen = { show(it) },
                    currentId = page.id, bookmarks = bookmarkOf, onBookmark = { bookmarking = it }, cell = 104.dp, gridTag = "panel-pages",
                    gridState = grid, settleMs = 1500,
                )
                LaunchedEffect(page.id) {
                    if (grid.layoutInfo.visibleItemsInfo.none { it.key == page.id }) grid.animateScrollToItem(shownIndex)
                }
            }
            PanelTab.OUTLINE -> if (entryId != null) OutlineTab(
                entryId, outline, page.id, onOpen = { o -> show(o.item.pageId, o.item.area()) }, onAdd = ::addPageToOutline,
            )
            PanelTab.BOOKMARKS -> BookmarksTab(
                bookmarks, page.id,
                onOpen = { b -> if (b.entryId == entryId) show(b.bookmark.pageId) else { panelState.picked(); onOpenPage(b.bookmark.pageId) } },
                onEdit = { bookmarking = it },
            )
        }
    }
    var showCards by remember { mutableStateOf(false) }
    val cardsHere by remember(page.id) { graph.repository.observeCardsFrom(SourceKind.PAGE, page.id) }.collectAsState(emptyList())
    var renaming by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    // the first imported page, shown once it arrives through the flow
    var jumpTo by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(pages, jumpTo) {
        jumpTo?.let { if (it < pages.size) { goTo(it); jumpTo = null } }
    }
    val appContext = LocalContext.current.applicationContext
    fun importUris(uris: List<Uri>) {
        importing = true
        val after = shownIndex
        graph.appScope.launch {
            // whatever happens, the progress dialog ends with a message
            val r = try {
                PageImporter(appContext, graph.repository, graph.media).import(uris, page.entryId ?: error("page ${page.id} has no entry"), after)
            } catch (e: CancellationException) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { ui { importing = false } }
                throw e
            } catch (e: Throwable) {
                Log.e("Wanki", "notebook ${nb.id}: import failed", e)
                ImportResult.Failed("Не удалось добавить страницы")
            }
            ui {
                importing = false
                if (r is ImportResult.Added && r.pages > 0) { jumpTo = after + 1; graph.pageTexts.kick() }
                undo.say(r.message())
            }
        }
    }

    val pick = rememberDocumentsPicker { uris -> importUris(uris) }

    // «Сканировать»: the scanner's pages go in like an import; a photo is cropped by hand first
    var cropping by rememberSaveable { mutableStateOf<String?>(null) }
    val scan = rememberScanner(
        onScanned = { uris -> importUris(uris) },
        onPhoto = { cropping = it.path },
        onError = { msg -> scope.launch { undo.say(msg) } },
    )
    fun addCropped(bitmap: android.graphics.Bitmap) {
        importing = true
        val after = shownIndex
        val entryOf = page.entryId
        val wide = bitmap.width > bitmap.height
        graph.appScope.launch {
            val ok = try {
                val name = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    try { app.wanki.media.PictureImport.store(bitmap, graph.media, png = false) } finally { bitmap.recycle() }
                }
                graph.repository.insertPages(entryOf ?: error("page has no entry"), after + 1, listOf(app.wanki.data.Repository.NewPage(wide, name, null)))
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e("Wanki", "notebook ${nb.id}: scan not added", e)
                false
            }
            ui {
                importing = false
                if (ok) { jumpTo = after + 1; graph.pageTexts.kick() }
                undo.say(if (ok) "Скан добавлен" else "Не удалось добавить скан")
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        val title = entry?.title ?: nb.title
        val subtitle = nb.title.takeIf { entry != null }
        val nav = PageNav(shownIndex, pages.size) { to -> jumpFrom(page.id, to); goTo(to) }
        fun allowEditing() = graph.appScope.listAction(undo, "Не удалось разрешить правку") {
            entryId?.let { graph.repository.allowEditing(nb.id, it) }
            ui { settingsRev++ }
        }
        fun forbidEditing() = graph.appScope.listAction(undo, "Не удалось запретить правку") { entryId?.let { graph.repository.setEntryReadOnly(it, true) } }
        val pageItems = listOf(
            HeaderAction(R.drawable.ic_grid_view, "Все страницы", "pages-grid") { onGrid(page.id) },
            HeaderAction(R.drawable.ic_add, "Добавить страницу", "add-page", enabled = adder.pendingIndex == null && !locked) { addPage() },
            bookmarkOf[page.id].let { b ->
                HeaderAction(if (b == null) R.drawable.ic_bookmark else R.drawable.ic_bookmark_filled, if (b == null) "Добавить закладку" else "Закладка…", "bookmark") {
                    bookmarking = page.id
                }
            },
            state.textAction(),
        )
        val otherMode = if (mode == PageMode.FEED) PageMode.SINGLE else PageMode.FEED
        val menu = pageItems + listOf(
            HeaderAction(R.drawable.ic_edit, "Переименовать запись", "menu-rename-entry", enabled = entry != null) { renaming = true },
            HeaderAction(R.drawable.ic_article, if (otherMode == PageMode.SINGLE) "Показывать по одной странице" else "Показывать лентой", "menu-page-mode") {
                graph.appScope.listAction(undo, "Не удалось сменить вид") {
                    graph.repository.setPageMode(nb.id, otherMode)
                    ui { settingsRev++ }
                }
            },
            HeaderAction(
                R.drawable.ic_lock, if (!locked) "Только чтение" else if (nb.readOnly) "Разрешить правку тетради" else "Разрешить правку",
                "menu-read-only", enabled = entryId != null,
            ) { if (locked) allowEditing() else forbidEditing() },
            HeaderAction(R.drawable.ic_settings, "Настройки тетради", "menu-notebook-settings") { showSettings = true },
            HeaderAction(R.drawable.ic_toc, "В оглавление", "menu-outline") { addPageToOutline() },
            HeaderAction(R.drawable.ic_rotate_right, "Повернуть страницу", "menu-turn", enabled = !state.endless && !locked && !state.page.hasMargins) { pageActions.turn(setOf(state.page.id)) },
            HeaderAction(R.drawable.ic_margin, "Добавить поле справа", "menu-margin-right", enabled = !locked && PageMargins.canGrowRight(state.page.marginRight)) {
                state.page.let { p -> pageActions.setMargins(p, PageMargins.grown(p.marginRight) ?: p.marginRight, p.marginBottom) }
            },
            HeaderAction(R.drawable.ic_margin, "Добавить поле снизу", "menu-margin-bottom", enabled = !locked && PageMargins.canGrowBottom(state.endless, state.page.marginBottom)) {
                state.page.let { p -> pageActions.setMargins(p, p.marginRight, PageMargins.grown(p.marginBottom) ?: p.marginBottom) }
            },
            state.paperAction(enabled = !locked), state.fitAction(),
            HeaderAction(R.drawable.ic_picture_as_pdf, "Экспорт и печать", "menu-export-pdf") { exporting = true },
        ) + listOfNotNull(
            HeaderAction(R.drawable.ic_close, "Убрать поля", "menu-margins-off", enabled = !locked) { pageActions.setMargins(state.page, 0f, 0f) }.takeIf { state.page.hasMargins },
            scan?.let { s -> HeaderAction(R.drawable.ic_document_scanner, "Сканировать", "menu-scan", enabled = !locked && entryId != null) { s() } },
        ) + listOfNotNull(cardsHere.takeIf { it.isNotEmpty() }?.let {
            HeaderAction(R.drawable.ic_style, "Карточки отсюда (${it.size})", "menu-cards-here") { showCards = true }
        }) + listOfNotNull(pick?.let { p ->
            HeaderAction(R.drawable.ic_upload_file, "Импорт PDF или картинок", "menu-import", enabled = !locked) {
                try {
                    p(arrayOf("application/pdf", "image/*") + OfficeFiles.MIME_TYPES)
                } catch (e: ActivityNotFoundException) {
                    scope.launch { undo.say("Нет приложения для выбора файлов") }
                }
            }
        })
        if (feed != null) PageChrome(
            state, feed.savers, title, onBack, { onSearch(page.id) }, Modifier.fillMaxSize(), subtitle, menu, nav,
            onMoveSelection = { moving = true }, history = feed, onOutlineSelection = ::addSelectionToOutline, panel = panel, bookmark = bookmarkOf[page.id],
            onUnlock = ::allowEditing, onUsed = { feed.used(it.page.id) },
            onNewPage = { if (adder.pendingIndex == null) addPage() }, onNewEntry = ::newEntry,
        ) { calls -> FeedCanvas(feed, Modifier.fillMaxSize().testTag("page-canvas"), bookmarkOf, calls) }
        else PageEditor(
            state, title, onBack, { onSearch(page.id) }, Modifier.fillMaxSize(), subtitle, menu, nav,
            // a fling past the last (or before the first) page does nothing
            onPageSwipe = { dir -> goTo(shownIndex + dir) },
            onMoveSelection = { moving = true }, onOutlineSelection = ::addSelectionToOutline, panel = panel, bookmark = bookmarkOf[page.id], onUnlock = ::allowEditing,
            onNewPage = { if (adder.pendingIndex == null) addPage() }, onNewEntry = ::newEntry,
        )
        val back = returnTo?.let { id -> pages.indexOfFirst { it.id == id } }?.takeIf { it >= 0 && it != shownIndex }
        if (back != null) ElevatedAssistChip(
            onClick = { returnTo = null; goTo(back) },
            label = { Text("Вернуться на стр. ${back + 1}") },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp).testTag("page-return"),
        )
        if (exporting) ExportDialog(
            nb, page,
            allPages = { graph.repository.pages(nb.id) },
            entryPages = page.entryId?.let { id -> { graph.repository.entryPages(id) } },
            beforeExport = { if (feed != null) feed.saveAll() else { state.saver.request(); state.saver.flush() } },
            onDismiss = { exporting = false },
        )
        bookmarking?.let { BookmarkDialog(it, onDismiss = { bookmarking = null }) }
        outlining?.let { OutlineItemDialog(it, onDismiss = { outlining = null }) }
        if (showCards) CardsFromHereSheet(cardsHere, onOpen = { showCards = false; onOpenCard(it) }, onDismiss = { showCards = false })
        if (importing) ProgressDialog("Добавляю страницы…", "import-progress")
        cropping?.let { path ->
            CropDialog(File(path), onDone = { b -> cropping = null; addCropped(b) }, onDismiss = { cropping = null })
        }
        if (moving) MoveToPageDialog(pages, state.page.id, onPick = { target ->
            moving = false
            moveSelectionToPage(graph, undo, state, nb, target)
        }, onDismiss = { moving = false })
        entry?.takeIf { renaming }?.let { e ->
            RenameDialog(e.title, onDismiss = { renaming = false }) { title ->
                renaming = false
                graph.appScope.listAction(undo, "Не удалось переименовать") { graph.repository.renameEntry(e.id, title) }
            }
        }
        if (showSettings) NotebookSettingsDialog(nb, onDismiss = { showSettings = false }) { form ->
            showSettings = false
            graph.appScope.listAction(undo, "Не удалось сохранить настройки") {
                graph.repository.saveNotebookForm(nb.id, form)
                ui { settingsRev++ }
            }
        }
        ErrorSnackbar(addError, "Не удалось добавить страницу", ::addPage, Modifier.align(Alignment.BottomCenter), adder::dismissError)
    }
}

/** How long «Вернуться на стр. N» is offered. */
private const val RETURN_MS = 8000L
