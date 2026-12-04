package app.wanki.ui.notebooks

import androidx.compose.foundation.background

import android.util.Log
import android.widget.Toast
import app.wanki.ui.common.LocalUndo
import app.wanki.ui.common.listAction
import app.wanki.ui.common.ui
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.wanki.AppGraph
import app.wanki.R
import app.wanki.ui.common.HeaderAction
import app.wanki.data.BookmarkEntity
import app.wanki.data.EntryEntity
import app.wanki.data.NotebookEntity
import app.wanki.data.PageEntity
import app.wanki.data.PageLineEntity
import app.wanki.recognition.LineMatch
import app.wanki.recognition.MovedLines
import app.wanki.recognition.PageRecognizer
import app.wanki.recognition.SearchText
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import app.wanki.data.PageSize
import app.wanki.data.Settings
import app.wanki.data.PageTemplate
import androidx.compose.runtime.mutableFloatStateOf
import app.wanki.graph
import app.wanki.ink.BrushKind
import app.wanki.ink.InkRect
import app.wanki.ink.InkStroke
import app.wanki.input.StrokeConversion
import kotlinx.coroutines.isActive
import app.wanki.input.CanvasCalls
import app.wanki.input.InkLayer
import app.wanki.input.InkTiles
import app.wanki.input.LoadedInk
import app.wanki.input.OpenTrace
import app.wanki.input.InkSurface
import app.wanki.input.EraserSettings
import app.wanki.input.LassoSettings
import app.wanki.input.EraserTarget
import app.wanki.input.InkSection
import app.wanki.input.ToolSelection
import app.wanki.input.ToolKind
import app.wanki.input.Hotkey
import app.wanki.input.InkClipboard
import app.wanki.input.InkClip
import app.wanki.input.PageLinks
import app.wanki.input.PageObject
import app.wanki.input.textOffset
import app.wanki.input.RichText
import app.wanki.input.RichTextCodec
import app.wanki.input.TextFlow
import app.wanki.input.checkboxAt
import app.wanki.input.richBlockHeight
import app.wanki.input.richLayout
import app.wanki.input.toEntity
import app.wanki.input.toModelOrNull
import app.wanki.data.NotebookKind
import app.wanki.data.PageObjectEntity
import app.wanki.data.PageObjectKind
import app.wanki.pdf.SmartHighlight
import app.wanki.pdf.TextLayer
import app.wanki.pdf.WorldLine
import app.wanki.input.FeedPageViewport
import app.wanki.input.FeedViewport
import app.wanki.input.Viewport
import app.wanki.input.PageBackgrounds
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import app.wanki.recognition.ModelStatus
import app.wanki.ui.common.LocalFocusMode
import app.wanki.ui.common.ErrorSnackbar
import app.wanki.ui.common.SaveErrorSnackbar
import app.wanki.ui.common.SerialSaver
import app.wanki.ui.common.SelectionBar
import app.wanki.ui.common.UndoRedo
import app.wanki.ui.common.TextActionsDialog
import app.wanki.ui.common.CardFromSelectionDialog
import app.wanki.ui.common.CardSource
import app.wanki.ui.common.SelectionContent
import app.wanki.data.SourceKind
import app.wanki.ui.common.finalSave
import app.wanki.ui.common.rememberGuardedBack
import app.wanki.ui.common.copyToClipboard
import app.wanki.ui.common.PageGeometry
import app.wanki.ui.common.drawBoard
import app.wanki.ui.common.drawPage
import app.wanki.ui.common.label
import app.wanki.data.InkLoad
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.painterResource
import androidx.core.content.FileProvider
import app.wanki.media.PictureImport
import app.wanki.ui.common.AppDialog
import app.wanki.ui.common.Undo
import app.wanki.ui.theme.AppTheme
import app.wanki.ui.theme.underInversion
import app.wanki.ui.toolbar.BarState
import app.wanki.ui.toolbar.EditorSettingsDialog
import app.wanki.ui.toolbar.FloatingToolbar
import java.io.File

/** How long a search highlight stays on the page. */
const val HIGHLIGHT_MS = 4000L
/** How long a card's source area stays outlined. */
const val AREA_MS = 3000L

/** The tool and the eraser of a kind of page, remembered in the settings. */
class PageTools(private val settings: Settings, notebookKind: String) {
    private val section = InkSection.ofNotebookKind(notebookKind)

    var tool by mutableStateOf(settings.tool(section))
        private set
    var eraser by mutableStateOf(settings.eraser(section))
        private set

    /** What was in hand before: another tool, or another pen. */
    private var before: Pair<ToolKind, BrushKind>? by mutableStateOf(null)

    /** The tool before the one in hand; a pen (the eraser, when a pen is in hand) if there was none. */
    val previous: ToolSelection
        get() = before?.let { (kind, pen) -> tool.pick(kind, pen) } ?: tool.pick(if (tool.kind == ToolKind.PEN) ToolKind.ERASER else ToolKind.PEN)

    /** The pipette is in hand: the next touch on the page takes the colour there. */
    var pipette by mutableStateOf(false)

    fun selectTool(t: ToolSelection) {
        pipette = false
        if (t.kind != tool.kind || t.pen != tool.pen) before = tool.kind to tool.pen
        tool = t
        settings.setTool(section, t)
    }

    fun back() = selectTool(previous)

    fun selectEraser(e: EraserSettings) {
        eraser = e
        settings.setEraser(section, e)
    }

    var lasso by mutableStateOf(settings.lasso(section))
        private set

    fun selectLasso(l: LassoSettings) {
        lasso = l
        settings.setLasso(section, l)
    }
}

/**
 * Open panels of a page screen. Lives in the screen (not in the per-page [PageEditorState]), so turning a
 * page keeps the text panel open; saved across recreation.
 */
class PageUiState {
    var showText by mutableStateOf(false)
    var showPaper by mutableStateOf(false)

    /** «Только чтение» (of the entry or its notebook): the pages can be read, scrolled and searched, nothing is written. */
    var locked by mutableStateOf(false)
    /** The text block being typed in (the editor under the page); null: none. */
    var textTap by mutableStateOf<TextTap?>(null)

    /** The editor on [tap]: what was typed in another block is stored first. */
    fun openText(tap: TextTap) {
        textTap?.let { if (it.id == null || it.id != tap.id || it.page !== tap.page) it.commit() else return }
        textTap = tap
    }

    /** Stores the block being typed and closes the editor. */
    fun closeText() {
        val t = textTap ?: return
        textTap = null
        t.commit()
    }

    /** «Печатать страницу»: text past the sheet goes to the next page's column; null: there are no next pages. */
    var flow: ((PageEditorState, app.wanki.input.RichText, Float, Int) -> Unit)? = null
    /** An address tapped while reading: opened by the screen. */
    var link by mutableStateOf<String?>(null)
    /** «Лупа письма» is open. */
    var zoomBox by mutableStateOf(false)

    /** «Вставить место» pushed things off the page, whose saves are held until the next one has them; null: there are no next pages. */
    var carry: ((PageEditorState, InkLayer.Spaced) -> Unit)? = null

    companion object {
        val Saver = androidx.compose.runtime.saveable.listSaver<PageUiState, Boolean>(
            save = { listOf(it.showText, it.showPaper, it.zoomBox) },
            restore = { PageUiState().apply { showText = it[0]; showPaper = it[1]; zoomBox = it.getOrElse(2) { false } } },
        )
    }
}

/**
 * The text editor's block on [page]: the text block [id], or (null) a new one whose first line starts at ([x], [y]) (world
 * units), at the centre of the view when [centred], or the page's text column when [column]. [fromTool]: opened by a tap of
 * the «Текст» tool (finishing a new block gives the tool before it back, unless the tool is pinned).
 */
class TextTap(
    val page: PageEditorState, val id: String?, val x: Float, val y: Float,
    val centred: Boolean = false, val column: Boolean = false, val fromTool: Boolean = false,
) {
    /** Reads what the editor holds (text, size, colour); set by the editor while it is open. */
    var read: (() -> Triple<RichText, Float, Int>?)? = null

    /** Stores what the editor holds; the id of the block (null: none). */
    fun commit(): String? = read?.invoke()?.let { (r, size, color) -> page.saveText(this, r, size, color) }
}

/**
 * A page's stored ink, read and decoded before its editor exists. [prepared] fills up (on background threads) with
 * the strokes already converted for drawing ([LoadedInk.offerConverted]), so the page's tiles need not convert them again.
 */
class InkPreload(
    val pageId: String,
    val ink: InkLoad,
    /** The strokes with their bounds and grid, built alongside the read (null when the ink is unreadable). */
    val prepared: LoadedInk?,
    /** [PageWrites.mark] taken before the read. */
    val writeMark: Long,
)

/** The notebook and the pages of the entry a notebook screen opens, read with its first page's ink ([preloadInk]). */
class Opening(val notebook: NotebookEntity, val pages: List<PageEntity>, val entry: EntryEntity?)

/**
 * Holds a [preloadInk] result until the first editor takes it, so the screen does not keep that ink afterwards.
 * [conversion] parents the background conversion of its strokes.
 */
class InkPreloadSlot(
    private val result: Deferred<InkPreload?>,
    private val conversion: Job,
    /** The notebook and its pages (null when they could not be read: the screen's own queries show that). */
    val opening: Deferred<Opening?>,
) {
    private var pending: Deferred<InkPreload?>? = result

    /** The read-ahead ink, once: later calls (other pages of the screen) get null. Main thread. */
    fun take(): Deferred<InkPreload?>? = pending.also { pending = null }

    /** The result will not be used (another page, or its editor left): stops the read and the conversion. */
    fun discard() {
        pending = null
        result.cancel()
        conversion.cancel()
    }
}

/**
 * Starts reading the ink of the page a screen will open ([pageId], else the first of the entry it opens) on IO,
 * alongside the screen's own start-up queries, so the editor's [PageEditorState.load] does not wait for them; then
 * converts its strokes for drawing on the other cores while the screen composes.
 *
 * Nothing here may fail the receiver scope (the screen's): a failed read gives null, so the editor reads again
 * and shows the error, and a stroke that does not convert is left to the tile renderer, which handles failures.
 */
fun CoroutineScope.preloadInk(
    graph: AppGraph, notebookId: String, pageId: String?,
    /** The pages of the entry that opens. */
    readPages: suspend () -> List<PageEntity> = { graph.repository.openingPages(notebookId, pageId) },
): InkPreloadSlot {
    val scope = this
    // a child of the screen's job (cancelled with the screen) that a failing conversion cannot cancel
    val conversion = SupervisorJob(coroutineContext[Job])
    val opening = async(Dispatchers.IO) {
        try {
            val pages = readPages()
            OpenTrace.mark("preload: pages read")
            graph.repository.notebook(notebookId)?.let { Opening(it, pages, openingEntry(graph, pages)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e("Wanki", "notebook $notebookId: not read ahead", e) // the screen's own queries show the error
            null
        }
    }
    val result = async(Dispatchers.IO) {
        try {
            val pages = opening.await()?.pages ?: readPages()
            val page = pages.firstOrNull { it.id == pageId } ?: pages.firstOrNull() ?: return@async null
            val mark = PageWrites.mark(page.id)
            val ink = graph.repository.loadInkResult(page.id)
            OpenTrace.mark("preload: ink decoded")
            // the strokes indexed first: the editor waits for that, not for the conversion
            val prepared = (ink as? InkLoad.Ok)?.let { InkLayer.prepare(it.strokes) }
            OpenTrace.mark("preload: prepared")
            if (prepared != null && ink is InkLoad.Ok && ink.strokes.isNotEmpty()) {
                // the middle of the sheet first, where the tiles of a fitted page start
                val sheet = PageGeometry.bounds(page.landscape)
                val cx = (sheet.left + sheet.right) / 2
                val cy = (sheet.top + sheet.bottom) / 2
                val queue = ink.strokes.sortedBy { s -> s.points.firstOrNull()?.let { (it.x - cx) * (it.x - cx) + (it.y - cy) * (it.y - cy) } ?: 0f }
                val next = java.util.concurrent.atomic.AtomicInteger()
                // with the tiles' render threads (which convert what they draw themselves), every core but the main
                // thread's: more threads only slow the first frame and the renders down
                val cores = Runtime.getRuntime().availableProcessors()
                val workers = (cores - 1 - InkTiles.renderThreads).coerceIn(1, 3)
                // not children of this async: the ink is handed over as soon as it is read
                repeat(workers) {
                    scope.launch(Dispatchers.Default + conversion) {
                        while (isActive) {
                            val s = queue.getOrNull(next.getAndIncrement()) ?: return@launch
                            // a tile converted it already, or it was erased since the editor took the ink (the
                            // layer would not keep it: an erased stroke must not come back into its cache)
                            if (!prepared.wantsConversion(s)) continue
                            try {
                                StrokeConversion.toInk(s)?.let { prepared.offerConverted(s, it) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                // the tile that needs it converts it again, where a failure is handled
                                Log.e("Wanki", "page ${page.id}: a stroke not converted ahead", e)
                            }
                        }
                    }
                }
            }
            InkPreload(page.id, ink, prepared, mark)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e("Wanki", "notebook $notebookId: ink not read ahead", e) // the editor reads again and shows the error
            null
        } finally {
            conversion.invokeOnCompletion { OpenTrace.mark("preload: conversion done") }
            conversion.complete() // ends once the conversions started above have
        }
    }
    return InkPreloadSlot(result, conversion, opening)
}

/** The entry the pages of a notebook screen belong to. */
internal suspend fun openingEntry(graph: AppGraph, pages: List<PageEntity>): EntryEntity? =
    pages.firstOrNull()?.entryId?.let { graph.repository.entry(it) }

@Composable
fun rememberPageUi(): PageUiState = androidx.compose.runtime.saveable.rememberSaveable(saver = PageUiState.Saver) { PageUiState() }

/**
 * Loads, saves and recognizes one page. Ink is saved after every finished gesture (one
 * [InkLayer.version] step); zoom and pan are remembered per page. Lives as long as the page is on screen.
 */
class PageEditorState(
    private val graph: AppGraph,
    notebook: NotebookEntity,
    page: PageEntity,
    val infinite: Boolean,
    val ui: PageUiState = PageUiState(),
    /** Ink read ahead while the screen was still starting ([preloadInk]); used by the first [load] if it is this page's. */
    private val preload: InkPreloadSlot? = null,
    /** A search query: the lines of this page that contain it are marked for a few seconds after the page opens. */
    private val highlightQuery: String? = null,
    /** Called once the highlight has been shown (or could not be): the route forgets the query. */
    private val onHighlightShown: () -> Unit = {},
    /** A card's source area: outlined for a few seconds after the page opens, with the view on it. */
    private val sourceArea: InkRect? = null,
    /** The feed this page is part of; null: the page is the whole canvas. */
    private val feed: FeedViewport? = null,
    private val tools: PageTools = PageTools(graph.settings, notebook.kind),
) {
    /** Current notebook settings; replaced when they change, so the state (and unsaved ink) stays. */
    var notebook by mutableStateOf(notebook)
    var page by mutableStateOf(page)
        private set
    val layer = InkLayer()

    fun cardSource() = CardSource(SourceKind.PAGE, page.id, notebook.id, notebook.language)
    val viewport: Viewport = (if (infinite) null else PageGeometry.bounds(page, pageSizeOf(notebook))).let { sheet ->
        if (feed != null) FeedPageViewport(feed, page.id, sheet) else Viewport(minScale = if (infinite) 0.1f else 0.3f, bounds = sheet)
    }

    /** Saves the ink one save at a time; a failure is kept in [SerialSaver.error] until a save succeeds. */
    val saver = SerialSaver(graph.appScope) { saveIfDirty() }
    private var savedView: Triple<Float, Float, Float>? = null

    init {
        val s = page.viewScale
        val x = page.viewX
        val y = page.viewY
        if (s != null && x != null && y != null) {
            // a feed opens where its opening page was left ([FeedViewport.startAt]); its other pages follow
            if (feed == null) viewport.restore(s, x, y)
            savedView = Triple(s, x, y)
        }
    }
    val tool: ToolSelection get() = tools.tool
    val eraser: EraserSettings get() = tools.eraser
    val lasso: LassoSettings get() = tools.lasso
    /** «Вставить место». */
    internal val space = PageSpace(this)
    fun selectTool(t: ToolSelection) = tools.selectTool(t)
    fun selectEraser(e: EraserSettings) = tools.selectEraser(e)
    fun selectLasso(l: LassoSettings) = tools.selectLasso(l)
    val previousTool: ToolSelection get() = tools.previous
    /** What the canvas works with: while a text block is typed in, a tap on the page starts another one, whatever is in hand. */
    val canvasTool: ToolSelection get() = if (ui.textTap != null && objectsAllowed && !locked) tool.pick(ToolKind.TEXT) else tool
    /** The tool before the one in hand is taken again. */
    fun toolBack() = tools.back()
    var pipette: Boolean
        get() = tools.pipette
        set(v) { tools.pipette = v }

    /** «Очистить страницу»: all of it, or what the eraser takes. True when there was anything. */
    fun clearPage(target: EraserTarget?): Boolean {
        if (!writable) return false
        layer.settle()
        return layer.clearPage(target)
    }
    var loaded by mutableStateOf(false)
        private set

    /** Screen-only UI state, opened from the header menu. */
    var showText: Boolean
        get() = ui.showText
        set(v) { ui.showText = v }
    var showPaper: Boolean
        get() = ui.showPaper
        set(v) { ui.showPaper = v }
    /** The page's text as the lines show it (corrections included), one line per row. */
    var recognizedText by mutableStateOf("")
        private set

    /** The recognised lines, top to bottom. */
    var lines by mutableStateOf<List<PageLineEntity>>(emptyList())
        private set

    /** Lines the last recognition could not read; they are tried again on the next recognition. */
    var failedLines by mutableStateOf(0)
        private set

    /** Changed or left out as a whole by the correction/recognition writers; short sections only. */
    private val linesLock = Mutex()

    /** World boxes of the lines that matched the search query, shown for [HIGHLIGHT_MS]. */
    var highlight by mutableStateOf<List<InkRect>>(emptyList())
        private set

    /** The lines of the background's text (PDF text layer or OCR) where they are on the page; empty until read or without any. */
    var textLines by mutableStateOf<List<WorldLine>>(emptyList())
        private set
    private var textRead = false

    /**
     * Reads the background's text lines once (the reader may have to read them now) and lets the smart highlighter snap to
     * them. Main thread.
     */
    suspend fun readBackgroundText(): List<WorldLine> {
        if (textRead || infinite || page.backgroundMedia == null) return textLines
        val row = page
        val got = try {
            withContext(Dispatchers.IO) { graph.pageTexts.backgroundLines(row) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Wanki", "page ${row.id}: background text not read", e)
            null
        }
        textRead = true
        textLines = got?.let { (lines, aspect) -> TextLayer.placed(lines, aspect, row.backgroundTurn, PageBackgrounds.box(row.landscape, pageSize)) }.orEmpty()
        val boxes = textLines.map { it.box }
        layer.snapStroke = if (boxes.isEmpty()) null else { s -> if (graph.settings.smartHighlight) SmartHighlight.snap(s, boxes) else null }
        return textLines
    }

    /** The background's text inside [area] (copying text from a PDF). */
    fun backgroundTextIn(area: InkRect): String = if (textLines.isEmpty()) "" else TextLayer.textIn(textLines, area)
    /** The source area shown now ([sourceArea] while it is outlined). */
    var area by mutableStateOf<InkRect?>(null)
        private set
    var recognizing by mutableStateOf(false)
        private set
    private var savedRev = -1

    /** The stored ink could not be decoded: the page is shown empty, cannot be drawn on and is never saved. */
    var readOnly by mutableStateOf(false)
        private set
    /** «Только чтение». */
    val locked: Boolean get() = ui.locked
    /** The page can be written on now. */
    val writable: Boolean get() = loaded && !readOnly && !locked
    /** Undo and redo of a page alone. */
    val history = object : UndoRedo {
        override val canUndo: Boolean get() = layer.canUndo
        override val canRedo: Boolean get() = layer.canRedo
        override fun undo() { layer.undo() }
        override fun redo() { layer.redo() }
    }
    private var viewJob: Job? = null

    /** The last zoom/pan save failed; shown in a snackbar until a later view save succeeds. */
    var viewError by mutableStateOf<Throwable?>(null)
        private set

    /** A view save made for this page failed. */
    internal fun viewFailed(e: Throwable) { viewError = e }

    /** Retry from the snackbar: saves the view now. */
    fun retryViewSave() {
        graph.appScope.launch {
            try {
                saveView()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Wanki", "page ${page.id}: view not saved", e)
                viewError = e
            }
        }
    }
    private var recognizedVersion = -1

    /** The notebook's paper size; pages follow it. */
    val pageSize: PageSize get() = pageSizeOf(notebook)

    /** An endless sheet: grows downward with the content, always portrait. */
    val endless: Boolean get() = !infinite && pageSize == PageSize.ENDLESS

    /** The lowest painted point of ink and objects of an endless page (0 elsewhere); moves when a gesture ends. */
    var contentBottom by mutableFloatStateOf(0f)
        private set

    /** The sheet in world units, following the paper size and (for endless pages) the content. */
    val bounds: InkRect get() = PageGeometry.bounds(page, pageSize, contentBottom)

    /** Before the ink is read: the content is expected to end here (an endless page read again). */
    internal fun expectBottom(y: Float) {
        if (endless && !loaded) contentBottom = y
    }

    /** Recomputes [contentBottom] and the viewport limits; called when a gesture or edit ended, never per move. */
    fun refreshBounds() {
        if (infinite) return
        var low = 0f
        if (endless) {
            for (s in layer.strokes) layer.bounds(s)?.let { low = maxOf(low, it.bottom + s.brush.reach) }
            for (o in layer.objects) low = maxOf(low, o.bounds().bottom)
        }
        if (low != contentBottom) contentBottom = low
        if (viewport.bounds != bounds) viewport.bounds = bounds
    }

    val template: PageTemplate get() = runCatching { PageTemplate.valueOf(page.template) }.getOrDefault(PageTemplate.BLANK)

    /** Model status across the languages this page is recognized with. */
    val modelStatus: ModelStatus
        get() {
            val statuses = graph.textRecognition.candidateLanguages(notebook.language).map { graph.recognizers.get(it).status }
            return when {
                statuses.any { it == ModelStatus.DOWNLOADING } -> ModelStatus.DOWNLOADING
                statuses.any { it == ModelStatus.READY } -> ModelStatus.READY
                statuses.all { it == ModelStatus.UNAVAILABLE } -> ModelStatus.UNAVAILABLE
                else -> ModelStatus.UNKNOWN
            }
        }

    /** This page's editor is on screen and its ink loaded and writable: edits of its page go through its layer. */
    val editable: Boolean get() = loaded && !readOnly && !retired && openEditors[page.id] === this

    /** The stored row [page] was last taken from. */
    private var stored = page

    /**
     * The stored page changed outside this editor (its paper, orientation, entry…): what changed since the last [row] is
     * taken over, what this editor changed itself meanwhile stays.
     */
    fun adopt(row: PageEntity) {
        val old = stored
        if (row == old || row.id != page.id) return
        stored = row
        var next = page
        if (row.template != old.template) next = next.copy(template = row.template)
        if (row.landscape != old.landscape) next = next.copy(landscape = row.landscape)
        if (row.notebookId != old.notebookId || row.entryId != old.entryId) next = next.copy(notebookId = row.notebookId, entryId = row.entryId)
        if (row.pageIndex != old.pageIndex) next = next.copy(pageIndex = row.pageIndex)
        if (row.marginRight != old.marginRight || row.marginBottom != old.marginBottom) next = next.copy(marginRight = row.marginRight, marginBottom = row.marginBottom)
        if (next == page) return
        page = next
        if (!infinite && viewport.bounds != bounds) viewport.bounds = bounds
    }

    /** The stored ink was rewritten under this editor: it takes no input and saves nothing any more. */
    var retired by mutableStateOf(false)
        private set

    /** The host makes a new editor of the page (from the stored page given) in place of this one. */
    var onReopen: (PageEntity) -> Unit = {}

    /** Stores everything, then retires; an editor whose changes cannot be stored throws and stays. Main thread. */
    internal suspend fun retire() {
        layer.settle()
        while (loaded && !readOnly && (layer.strokesRev != savedRev || layer.objectsRev != savedObjectsRev)) {
            saver.request()
            saver.flush()
            saver.error.value?.let { throw IllegalStateException("page ${page.id} not saved", it) }
            if (saveHolds > 0) delay(16)
        }
        retired = true
    }

    internal fun unretire() { retired = false }

    companion object {
        /** The editor on screen for each page (main thread), so an undo from the snackbar edits the open page's layer. */
        private val openEditors = HashMap<String, PageEditorState>()

        /** The open, loaded and writable editor of [pageId], if any. Main thread. */
        fun editorOf(pageId: String): PageEditorState? = openEditors[pageId]?.takeIf { it.editable }

        /** The editor on screen for [pageId], loaded or still loading. Main thread. */
        fun openEditorOf(pageId: String): PageEditorState? = openEditors[pageId]

        /** The editor on screen for [pageId] once it has read its page (readable or not); null when there is none. Main thread. */
        suspend fun awaitLoaded(pageId: String): PageEditorState? {
            while (true) {
                val e = openEditors[pageId] ?: return null
                if (e.loaded) return e
                delay(16)
            }
        }

        /**
         * The open editor of [pageId] once its ink is loaded, waiting (up to [timeoutMs]) while one is still loading,
         * so a change meant for that page goes through its layer instead of under it into the stored page, which the
         * loading editor may have read already. Null when no editor is open or the open one cannot edit (an
         * unreadable page). Main thread; the answer holds until the caller next suspends.
         */
        suspend fun awaitEditor(pageId: String, timeoutMs: Long = 30_000): PageEditorState? {
            val end = android.os.SystemClock.uptimeMillis() + timeoutMs
            while (true) {
                val e = openEditors[pageId] ?: return null
                if (e.loaded) return e.takeIf { it.editable }
                check(android.os.SystemClock.uptimeMillis() < end) { "page $pageId still opening" }
                delay(16)
            }
        }
    }

    internal fun opened() { openEditors[page.id] = this }
    internal fun closed() { if (openEditors[page.id] === this) openEditors.remove(page.id) }

    private var loadJob: Job? = null

    /**
     * Starts [load] once, in [scope] (main thread), as soon as the state exists, so the ink is read while the screen
     * composes; later calls do nothing. The load is posted, never run inside the composition that calls this.
     */
    fun startLoad(scope: CoroutineScope) {
        if (loadJob != null) return
        loadJob = scope.launch(Dispatchers.Main) { load() }
    }

    /** The page has been read (or could not be). */
    internal var onLoaded: () -> Unit = {}

    /** The editor left before its page was read: the read stops. */
    internal fun stopLoad() { if (!loaded) loadJob?.cancel() }

    /**
     * Reads the page: ink, objects, lines. A page that cannot be read (its ink does not decode, the database fails, a
     * row too big to read) opens read-only with «Страницу не удалось прочитать», and nothing of it is ever saved.
     */
    suspend fun load() {
        OpenTrace.mark("load start")
        try {
            readPage()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Wanki", "page ${page.id}: not read", e)
            readOnly = true
        }
        loaded = true
        onLoaded()
        OpenTrace.mark("loaded")
        if (page.backgroundMedia != null) graph.appScope.launch(Dispatchers.Main) { readBackgroundText() }
    }

    /** The page's ink and objects as stored at one moment (a write, e.g. a move, changes both at once). */
    private class StoredPage(val ink: InkLoad, val prepared: LoadedInk?, val objects: List<PageObjectEntity>)

    /**
     * The page as stored now: the ink read ahead if no write of the page ran since (until its objects are read too),
     * else read again once no write runs.
     */
    private suspend fun readStored(ahead: InkPreload?): StoredPage {
        if (ahead != null && PageWrites.unchangedSince(page.id, ahead.writeMark)) {
            val objects = withContext(Dispatchers.IO) { graph.repository.pageObjects(page.id) }
            if (PageWrites.unchangedSince(page.id, ahead.writeMark)) return StoredPage(ahead.ink, ahead.prepared, objects)
        }
        return PageWrites.read(page.id) {
            // decoding thousands of strokes and indexing them is not main-thread work
            withContext(Dispatchers.IO) {
                val r = graph.repository.loadInkResult(page.id)
                StoredPage(r, (r as? InkLoad.Ok)?.let { InkLayer.prepare(it.strokes) }, graph.repository.pageObjects(page.id))
            }
        }
    }

    private suspend fun readPage() {
        val slot = preload
        val ahead = slot?.take()?.let { p ->
            try {
                p.await()?.takeIf { it.pageId == page.id } ?: run { slot.discard(); null }
            } catch (e: CancellationException) {
                slot.discard() // the editor left before the ink arrived
                throw e
            } catch (e: Exception) {
                Log.e("Wanki", "page ${page.id}: ink not read ahead", e) // read again below, where a failure is shown
                slot.discard()
                null
            }
        }
        val read = readStored(ahead)
        val ink = read.ink
        val prepared = read.prepared
        when (ink) {
            is InkLoad.Ok -> {
                OpenTrace.mark("load: ink in hand")
                OpenTrace.timed("load: adoptLoaded") { layer.adoptLoaded(prepared ?: InkLayer.prepare(ink.strokes)) }
                // encode the stroke chunks now, so the first save after an edit only encodes the new stroke; on a
                // low-priority thread, so it does not slow the tiles of the page being opened
                val encode = layer.snapshotEncoder()
                graph.appScope.launch(Background) {
                    try {
                        encode()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e("Wanki", "page ${page.id}: chunks not prepared", e) // the next save encodes again and reports it
                    }
                }
            }
            is InkLoad.Unreadable -> {
                // the stored blob stays untouched: nothing is saved or recognized from this page
                Log.e("Wanki", "page ${page.id}: ink cannot be read", ink.error)
                readOnly = true
            }
        }
        // objects are shown on an unreadable page too (they cannot be edited there either)
        val stored = read.objects
        val known = stored.mapNotNull { e -> e.toModelOrNull() }
        // a kind this version does not know is kept as it is and saved back with the others
        foreignObjects = stored.filter { it.toModelOrNull() == null }
        layer.resetObjects(known)
        val storedLines = graph.repository.pageLines(page.id)
        lines = storedLines
        // pages recognised before lines existed only have the joined text
        recognizedText = if (storedLines.isEmpty()) graph.repository.recognizedText(page.id) else joined(storedLines)
        savedObjectsRev = layer.objectsRev
        savedRev = layer.strokesRev
        // opening a page does not recognise it (a big page would cost the canvas): lines are checked after an edit
        recognizedVersion = layer.version
        refreshBounds()
        // a stored view deep down an endless page was clamped to the short sheet before the ink was read (a feed keeps
        // its own: [FeedViewport.settle])
        savedView?.let { (sc, x, y) -> if (feed == null && endless && viewport.hasLayout) viewport.restore(sc, x, y) }
    }

    /**
     * While strokes move to another page ([moveSelectionToPage]) the canvas already lacks them but the target is not
     * written yet: no save may store the source without them until the move's transaction has. A count, so overlapping
     * moves each hold until their own transaction is done. Main thread.
     */
    var saveHolds = 0

    /** Stored objects of kinds this version does not know: never shown, saved back unchanged. */
    private var foreignObjects: List<PageObjectEntity> = emptyList()
    private var savedObjectsRev = -1

    /** Text blocks and pictures go on notebook and diary pages, not on boards (Decision 10). */
    val objectsAllowed: Boolean get() = notebook.kind != NotebookKind.BOARD.name

    /** The page's objects as stored rows, [foreignObjects] included. Main thread. */
    fun objectEntities(): List<PageObjectEntity> = layer.objects.map { it.toEntity(page.id) } + foreignObjects

    /** The ink when [InkLayer.strokesRev] moved, then the objects when [InkLayer.objectsRev] moved. */
    private suspend fun saveIfDirty() {
        if (!loaded || readOnly || retired || saveHolds > 0) return
        if (layer.strokesRev != savedRev) {
            val rev = layer.strokesRev
            val encode = layer.snapshotEncoder() // the stroke list is taken here, the joining runs on IO
            PageWrites.around(page.id) { withContext(Dispatchers.IO) { graph.repository.saveInkBlob(page, encode()) } }
            savedRev = rev
        }
        if (layer.objectsRev != savedObjectsRev) {
            val rev = layer.objectsRev
            val list = objectEntities()
            PageWrites.around(page.id) { withContext(Dispatchers.IO) { graph.repository.savePageObjects(page, list) } }
            savedObjectsRev = rev
            // a new picture is read for the search
            if (list.any { it.kind == PageObjectKind.IMAGE.name }) graph.pageTexts.kick()
        }
    }

    /** Whether objects may be added or changed now. */
    private val objectsEditable: Boolean get() = loaded && !readOnly && objectsAllowed

    /** Selects just [id] with the lasso ready to move it. */
    private fun selectObject(id: String) {
        layer.clearSelection()
        layer.selectedObjects.add(id)
        selectTool(tool.pick(ToolKind.LASSO))
    }

    /**
     * Where a new object goes: the centre of the view, moved by +48, +48 world units while an object's centre is
     * within 24 of it, so consecutive inserts do not hide each other.
     */
    private fun insertCentre(): Pair<Float, Float> {
        val v = viewport.visiblePaper()
        var x = (v.left + v.right) / 2
        var y = (v.top + v.bottom) / 2
        while (layer.objects.any { kotlin.math.hypot(it.centerX - x, it.centerY - y) <= INSERT_TAKEN }) {
            x += INSERT_STEP
            y += INSERT_STEP
        }
        return x to y
    }

    /** A text block [TEXT_BLOCK_WIDTH] wide at the centre of the view, in the pen's colour; selected. */
    fun insertText(text: String, size: Float) {
        if (!objectsEditable || text.isBlank()) return
        saveText(TextTap(this, null, 0f, 0f, centred = true), RichText(text), size, tool.color)
    }

    /** A text block whose first line starts at ([x], [y]), as wide as the sheet allows there; the «Текст» tool stays. */
    fun insertTextAt(text: String, size: Float, x: Float, y: Float) {
        if (!objectsEditable || text.isBlank()) return
        saveText(TextTap(this, null, x, y), RichText(text), size, tool.color)
    }

    /** A new text and size for the text block [id] (one undo step); its height follows the text. */
    fun editText(id: String, text: String, size: Float) {
        if (!objectsEditable || text.isBlank()) return
        val o = layer.objects.firstOrNull { it.id == id && it.kind == PageObjectKind.TEXT } ?: return
        saveText(TextTap(this, id, o.x, o.y), o.richText.let { if (it.text == text) it else RichText(text, font = it.font, spacing = it.spacing, column = it.column) }, size, o.color)
    }

    /**
     * Stores what the text editor of [tap] holds (one undo step): a new block where [tap] says, or the block [TextTap.id]
     * changed. An existing block emptied is removed; nothing is made of an empty new one. The text column of
     * «Печатать страницу» keeps what fits on the sheet and gives the rest to the next page ([PageUiState.flow]).
     * Returns the block's id (null: none).
     */
    fun saveText(tap: TextTap, r: RichText, size: Float, color: Int): String? {
        if (!objectsEditable) return null
        val rich = r.normalized()
        val old = tap.id?.let { id -> layer.objects.firstOrNull { it.id == id && it.kind == PageObjectKind.TEXT } }
        if (rich.text.isBlank()) {
            if (old != null) layer.removeObjects(listOf(old.id))
            return null
        }
        val placed = when {
            old != null -> old.copy(text = rich.text, rich = RichTextCodec.encode(rich), textSize = size, color = color)
            rich.column || tap.column -> {
                val c = TextFlow.column(bounds)
                PageObject(PageObject.newId(), PageObjectKind.TEXT, c.left, c.top, c.width, size, 0f, layer.nextZ(), rich.text, color, size, null, RichTextCodec.encode(rich.copy(column = true)))
            }
            tap.centred -> {
                val (cx, cy) = insertCentre()
                val w = TEXT_BLOCK_WIDTH
                PageObject(PageObject.newId(), PageObjectKind.TEXT, cx - w / 2, cy, w, size, 0f, layer.nextZ(), rich.text, color, size, null, RichTextCodec.encode(rich))
            }
            else -> {
                val room = if (infinite) TEXT_BLOCK_WIDTH else bounds.right - tap.x - TEXT_MARGIN
                val w = room.coerceIn(TEXT_MIN_WIDTH, TEXT_BLOCK_WIDTH)
                val left = if (infinite) tap.x else tap.x.coerceAtMost(bounds.right - w).coerceAtLeast(bounds.left)
                PageObject(PageObject.newId(), PageObjectKind.TEXT, left, tap.y - size * 0.6f, w, size, 0f, layer.nextZ(), rich.text, color, size, null, RichTextCodec.encode(rich))
            }
        }
        var text = placed.richText
        var tail: RichText? = null
        // the column keeps what fits above the sheet's bottom margin (where there is a next page to take the rest)
        if (text.column && !infinite && !endless && ui.flow != null) {
            val room = TextFlow.column(bounds).bottom - placed.y
            val layout = richLayout(text, placed.w, placed.textSize, placed.color)
            val cut = TextFlow.cut((0 until layout.lineCount).map(layout::getLineStart), (0 until layout.lineCount).map { layout.getLineBottom(it).toFloat() }, room)
            if (cut != null) {
                val (head, rest) = TextFlow.split(text, cut)
                text = head
                tail = rest
            }
        }
        val o = placed.copy(text = text.text, rich = RichTextCodec.encode(text)).let { it.copy(h = richBlockHeight(text, it.w, it.textSize)) }
        val centred = if (old == null && tap.centred) o.copy(y = o.y - o.h / 2) else o
        if (old == null) layer.addObject(centred) else layer.updateObject(centred)
        if (tail != null) ui.flow?.invoke(this, tail, centred.textSize, centred.color)
        if (old == null && tap.centred) selectObject(centred.id)
        return centred.id
    }

    /** The text column of the page («Печатать страницу»), if it has one. */
    fun textColumn(): PageObject? = layer.objects.firstOrNull { it.kind == PageObjectKind.TEXT && it.rich != null && it.richText.column }

    /** «Печатать страницу»: the editor on the page's text column, a new one at the top when there is none. */
    fun typePage() {
        if (!objectsEditable || locked || infinite) return
        val c = textColumn()
        ui.textTap = TextTap(this, c?.id, c?.x ?: 0f, c?.y ?: 0f, column = true)
    }

    /** Text that did not fit on the page before: put first in this page's column (a new one at the top when there is none). */
    fun receiveFlow(tail: RichText, size: Float, color: Int) {
        val c = textColumn()
        if (c == null) saveText(TextTap(this, null, 0f, 0f, column = true), tail.copy(column = true), size, color)
        else saveText(TextTap(this, c.id, c.x, c.y), TextFlow.prepend(tail, c.richText), c.textSize, c.color)
    }

    /**
     * A tap with the «Текст» tool: a checkbox there is ticked or unticked, a link opens; otherwise the editor opens on the
     * text block under it or for a new one there. A block being typed is stored first.
     */
    fun onText(p: androidx.compose.ui.geometry.Offset) {
        if (!objectsEditable || locked) return
        val hit = layer.objects.lastOrNull { it.kind == PageObjectKind.TEXT && it.holds(p.x, p.y) }
        if (hit != null) {
            checkboxAt(hit, p.x, p.y)?.let { i ->
                val r = hit.richText
                val open = ui.textTap?.takeIf { it.id == hit.id && it.page === this }
                if (open != null) {
                    // the editor holds the block: the tick goes there too, or «Готово» would store the block without it
                    val editor = RichEditors.current ?: return
                    val j = editor.model.checkMatching(r, i) ?: return
                    editor.toggleCheck(j)
                }
                val styled = r.withPara(i, r.para(i).copy(checked = !r.para(i).checked))
                layer.updateObject(hit.copy(rich = RichTextCodec.encode(styled)))
                return
            }
            if (ui.textTap?.id != hit.id) textOffset(hit, p.x, p.y)?.let { PageLinks.at(hit.text, it) }?.let { ui.link = it; return }
        }
        ui.openText(TextTap(this, hit?.id, p.x, p.y, fromTool = true))
    }

    /** A tap while reading: opens or closes the tape under it, or opens what is linked in the text block there. */
    fun onReadTap(p: androidx.compose.ui.geometry.Offset) {
        if (toggleMask(p)) return
        val text = layer.objects.lastOrNull { it.kind == PageObjectKind.TEXT && it.holds(p.x, p.y) } ?: return
        textOffset(text, p.x, p.y)?.let { PageLinks.at(text.text, it) }?.let { ui.link = it }
    }

    /** The stored picture [media] ([width] × [height] px) fitted into 600 × 600 at the centre of the view; selected. */
    fun insertPicture(media: String, width: Int, height: Int): Boolean {
        if (!objectsEditable || width <= 0 || height <= 0) return false
        val (cx, cy) = insertCentre()
        val k = PICTURE_BOX / maxOf(width, height)
        val w = width * k
        val h = height * k
        val o = PageObject(
            PageObject.newId(), PageObjectKind.IMAGE, cx - w / 2, cy - h / 2, w, h,
            0f, layer.nextZ(), "", ToolSelection.DEFAULT_INK, 0f, media,
        )
        layer.addObject(o)
        selectObject(o.id)
        return true
    }

    /** The stored picture [media] of the page's [area], a little aside of it, as large; selected. */
    fun insertPictureAt(media: String, area: InkRect): Boolean {
        if (!objectsEditable) return false
        val b = bounds
        val x = if (infinite) area.left + PICTURE_ASIDE else (area.left + PICTURE_ASIDE).coerceAtMost(b.right - area.width).coerceAtLeast(b.left)
        val y = if (infinite) area.top + PICTURE_ASIDE else (area.top + PICTURE_ASIDE).coerceAtMost(b.bottom - area.height).coerceAtLeast(b.top)
        val o = PageObject(
            PageObject.newId(), PageObjectKind.IMAGE, x, y, area.width, area.height, 0f, layer.nextZ(), "", ToolSelection.DEFAULT_INK, 0f, media,
        )
        layer.addObject(o)
        selectObject(o.id)
        return true
    }

    /** Tape masks shown open; view state only, so every mask opens closed. */
    var openMasks by mutableStateOf(emptySet<String>())

    val hasMasks: Boolean get() = layer.objects.any { it.kind == PageObjectKind.MASK }

    fun openAllMasks(open: Boolean) {
        openMasks = if (open) layer.objects.filter { it.kind == PageObjectKind.MASK }.mapTo(HashSet()) { it.id } else emptySet()
    }

    /** A «Скотч» gesture: a tap opens or closes the topmost mask under it; a drag adds a rectangle or polygon mask. */
    fun onMask(points: List<androidx.compose.ui.geometry.Offset>, gesture: app.wanki.input.MaskGesture) {
        if (points.isEmpty()) return
        if (gesture == app.wanki.input.MaskGesture.TAP) {
            toggleMask(points.first())
            return
        }
        if (!objectsEditable) return
        val l = points.minOf { it.x }
        val t = points.minOf { it.y }
        val w = points.maxOf { it.x } - l
        val h = points.maxOf { it.y } - t
        if (w < MIN_MASK || h < MIN_MASK) return
        val text = if (gesture == app.wanki.input.MaskGesture.POLYGON && points.size >= 3) points.joinToString(" ") { "${it.x},${it.y}" } else ""
        layer.addObject(PageObject(PageObject.newId(), PageObjectKind.MASK, l, t, w, h, 0f, layer.nextZ(), text, 0, 0f, null))
    }

    /** Opens or closes the topmost mask under [p]; false when there is none. */
    private fun toggleMask(p: androidx.compose.ui.geometry.Offset): Boolean {
        val hit = layer.objects.lastOrNull { it.kind == PageObjectKind.MASK && it.holds(p.x, p.y) } ?: return false
        openMasks = if (hit.id in openMasks) openMasks - hit.id else openMasks + hit.id
        return true
    }

    /** The rows of [lines] as they were before a move, so undoing it finds them (and their corrections) again. */
    private var movedFrom: List<PageLineEntity> = emptyList()

    /** Lines moved as a whole ([moved], by [dy]; [before]: all strokes as they were): they keep their text and corrections. */
    internal fun linesMoved(before: List<InkStroke>, moved: List<Pair<InkStroke, InkStroke>>, dy: Float) {
        if (lines.isEmpty() || moved.isEmpty()) return
        graph.appScope.launch {
            try {
                linesLock.withLock {
                    val rows = ui { lines }
                    val next = withContext(Dispatchers.Default) {
                        val to = java.util.IdentityHashMap<InkStroke, InkStroke>().apply { moved.forEach { (a, b) -> put(a, b) } }
                        MovedLines.follow(rows, PageRecognizer.lines(before), layer::strokeKey, to::get, dy)
                    }
                    ui {
                        // the stored lines follow with the next recognition; until then they are only out of place
                        movedFrom = (movedFrom + rows).associateBy { it.lineKey }.values.toList().takeLast(MOVED_LINES)
                        lines = next
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Wanki", "page ${page.id}: lines not moved", e) // they are read again
            }
        }
    }

    private fun joined(l: List<PageLineEntity>) = l.sortedBy { it.lineIndex }.joinToString("\n") { it.shown }

    suspend fun recognizeIfDirty() {
        if (!loaded || readOnly || retired || layer.version == recognizedVersion) return
        recognizeNow()
    }

    /** Old search text kept for lines that failed (see [SearchText]); null once every line has been read. */
    private var retained: Retained? = null

    private class Retained(val failedIndexes: List<Int>, val dropped: List<PageLineEntity>, val oldText: String)

    private fun searchTextFor(l: List<PageLineEntity>): String? =
        retained?.let { SearchText.build(l, it.failedIndexes, it.dropped, it.oldText) }

    /** Recognizes the lines whose strokes changed (none sent when nothing did) and stores the lines and the search text. */
    private suspend fun recognizeNow() {
        val v = layer.version
        val strokes: List<InkStroke> = layer.strokes.toList()
        val before = linesLock.withLock { lines }
        val undone = before.mapTo(HashSet()) { it.lineKey }.let { known -> movedFrom.filter { it.lineKey !in known } }
        recognizing = true
        val result = try {
            // segmentation and key hashing of a big page stay off the main thread
            withContext(Dispatchers.Default) {
                PageRecognizer(graph.lineRecognizer).recognize(strokes, layer::strokeKey, before + undone, notebook.language, page.id)
            }
        } finally {
            recognizing = false
        }
        // rewritten meanwhile: what was read is not on the page any more
        if (retired) return
        // the recognised text lives in the ink row: the ink must be stored first
        if (strokes.isNotEmpty()) {
            saver.request()
            saver.flush()
        }
        linesLock.withLock {
            // a correction made while the recognizer worked wins over the row it was computed from
            val latest = graph.repository.pageLines(page.id).associateBy { it.lineKey }
            val merged = result.lines.map { l -> latest[l.lineKey]?.let { l.copy(corrected = it.corrected) } ?: l }
            retained = if (result.failed == 0) null else {
                val keys = merged.map { it.lineKey }.toSet()
                Retained(
                    result.failedIndexes, latest.values.filter { it.lineKey !in keys },
                    retained?.oldText ?: graph.repository.recognizedText(page.id),
                )
            }
            val text = searchTextFor(merged)
            // the stored text is compared even with no lines at all: a page left without lines (only highlighter, or a
            // legacy text) must not stay searchable by what it no longer shows
            if (merged != lines || merged != latest.values.sortedBy { it.lineIndex } || (text ?: joined(merged)) != graph.repository.recognizedText(page.id)) {
                graph.repository.saveLines(page.id, merged, text)
            }
            lines = merged
            // nothing read at all: the text shown stays what it was
            if (!(merged.isEmpty() && result.failed > 0)) recognizedText = joined(merged)
            failedLines = result.failed
        }
        if (result.failed == 0) recognizedVersion = v
    }

    /** Sets the user's fix of one line; blank or equal to the recognised text resets it. Nothing on an unreadable page. */
    suspend fun correctLine(lineKey: Long, text: String) {
        if (!loaded || readOnly) return
        linesLock.withLock {
            val line = lines.firstOrNull { it.lineKey == lineKey } ?: return
            val fix = text.trim().takeIf { it.isNotEmpty() && it != line.recognized }
            val next = lines.map { if (it.lineKey == lineKey) it.copy(corrected = fix) else it }
            graph.repository.setLineCorrection(page.id, lineKey, fix, searchTextFor(next))
            lines = next
            recognizedText = joined(next)
        }
    }

    /**
     * Marks the lines that match the search query and puts the viewport on the first one (not a gesture: the view is
     * not saved for it). The lines are brought up to date first (a page from before lines existed, or edited since its
     * last recognition, has none or old ones); when that fails the page opens without a mark.
     */
    suspend fun showHighlight() {
        sourceArea?.let { showArea(it); return }
        val q = highlightQuery?.takeIf { it.isNotBlank() } ?: return
        if (!readOnly) {
            try {
                recognizeNow()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Wanki", "page ${page.id}: lines not read for the highlight", e)
            }
        }
        val fromText = readBackgroundText().filter { LineMatch.matches(it.text, q) }.map { it.box }
        highlight = lines.filter { LineMatch.matches(it.shown, q) }.map { InkRect(it.left, it.top, it.right, it.bottom) } + fromText
        onHighlightShown()
        val first = highlight.firstOrNull() ?: return
        var waited = 0
        while (!viewport.hasLayout && waited < 2000) { delay(16); waited += 16 }
        if (!viewport.hasLayout) return
        viewport.centerOn(first)
        savedView = Triple(viewport.scale, viewport.offsetX, viewport.offsetY)
        delay(HIGHLIGHT_MS)
        highlight = emptyList()
    }

    suspend fun showArea(r: InkRect) {
        area = r
        onHighlightShown()
        var waited = 0
        while (!viewport.hasLayout && waited < 2000) { delay(16); waited += 16 }
        if (viewport.hasLayout) {
            viewport.centerOn(r)
            savedView = Triple(viewport.scale, viewport.offsetX, viewport.offsetY)
        }
        delay(AREA_MS)
        area = null
    }

    /** A pan or pinch ended: stores the view a second later (a following gesture restarts the wait). */
    fun onViewGestureEnd() {
        viewJob?.cancel()
        viewJob = graph.appScope.launch {
            delay(1000)
            try {
                saveView()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Wanki", "page ${page.id}: view not saved", e)
                viewError = e
            }
        }
    }

    /** Stores the current zoom and pan if they changed (not an edit: the page's date stays). */
    suspend fun saveView() {
        if (!loaded || retired || !viewport.hasLayout) return
        val v = Triple(viewport.scale, viewport.offsetX, viewport.offsetY)
        if (v == savedView) return
        graph.repository.setPageView(page.id, v.first, v.second, v.third)
        savedView = v
        viewError = null
    }

    suspend fun setTemplate(t: PageTemplate) {
        graph.repository.setPageTemplate(page, t)
        page = page.copy(template = t.name)
    }

    /** What «Вставить» puts here: a board takes only the strokes of the clip. */
    fun pastable(): InkClip? = InkClipboard.clip?.let { if (objectsAllowed) it else it.copy(objects = emptyList()) }?.takeIf { !it.isEmpty }

    /** Puts the ink clipboard at the centre of the view, selected, with the lasso ready to move it. */
    fun paste() {
        val clip = pastable() ?: return
        if (!writable) return
        val v = viewport.visiblePaper()
        layer.paste(clip, (v.left + v.right) / 2, (v.top + v.bottom) / 2)
        selectTool(tool.pick(ToolKind.LASSO))
    }

    /** The page's background picture or PDF page as rendered for the current zoom; null while it loads or when none. */
    var background by mutableStateOf<android.graphics.Bitmap?>(null)
        private set

    /** The page has a background that could not be rendered: the paper shows with «Фон не загрузился». */
    var backgroundFailed by mutableStateOf(false)
        private set

    /** How large the background is rendered for the zoom's own size (a feed keeps its pages' together within bounds). */
    var backgroundSide: (Int) -> Int = { it }

    /** Renders the background again when the zoom passes a power of two; a finer render that fails keeps the coarser one. */
    suspend fun followBackground() {
        val name = page.backgroundMedia
        if (name == null || infinite) {
            background = null
            backgroundFailed = false
            return
        }
        val pdfPage = page.backgroundPage
        val turn = page.backgroundTurn
        val box = PageBackgrounds.box(page.landscape, pageSize)
        val long = maxOf(box.width, box.height)
        snapshotFlow { backgroundSide(PageBackgrounds.sideFor(long, viewport.scale)) }.distinctUntilChanged().collectLatest { side ->
            val b = PageBackgrounds.bitmap(graph.media, name, pdfPage, side, turn)
            if (b != null) {
                background = b
                backgroundFailed = false
            } else if (background == null) backgroundFailed = true
        }
    }

    /** Strokes mostly past the edge of the (portrait) sheet, e.g. after the page was turned. */
    fun offPageCount(): Int = if (infinite || endless) 0 else bounds.let { layer.outside(it).size + layer.objectsOutside(it).size }

    /** Selects the strokes past the edge, with the lasso ready to move them back. */
    fun selectOffPage(): Int {
        val n = layer.selectOutside(bounds)
        if (n > 0) selectTool(tool.pick(ToolKind.LASSO))
        return n
    }

    /** Turns the page; the page re-fits so the whole sheet is in view. */
    suspend fun setLandscape(landscape: Boolean) {
        if (landscape == page.landscape || endless) return
        graph.repository.setPageLandscape(page, landscape)
        page = page.copy(landscape = landscape)
        viewport.bounds = bounds
        viewport.fitWidth()
    }
}

/** Header actions shared by every page screen. «Бумага…» only makes sense for sheets, not for boards. */
fun PageEditorState.paperAction(enabled: Boolean = true) = HeaderAction(R.drawable.ic_article, "Бумага…", "menu-template", enabled) { showPaper = true }
fun PageEditorState.fitAction() = HeaderAction(R.drawable.ic_fit_screen, "Вписать", "fit") { viewport.fitWidth() }
/** How many rows of moved lines are remembered for undoing it. */
private const val MOVED_LINES = 400
private const val TEXT_BLOCK_WIDTH = 600f
private const val PICTURE_BOX = 600f
private const val PICTURE_ASIDE = 24f
/** Kept free to the right of a text block, and the least width of one (world units). */
private const val TEXT_MARGIN = 24f
private const val TEXT_MIN_WIDTH = 160f
/** A tape drag smaller than this (world units) on either side makes no mask. */
private const val MIN_MASK = 8f
private const val INSERT_TAKEN = 24f
private const val INSERT_STEP = 48f

fun PageEditorState.textAction() = HeaderAction(R.drawable.ic_notes, "Текст", "show-text") { showText = !showText }

/**
 * What an open page does by itself while it is on screen: reads its ink, saves after every gesture, recognises after a
 * pause, follows its background; leaving, it saves once more. [keepView]: its zoom and pan are stored then too.
 */
@Composable
internal fun PageEffects(state: PageEditorState, keepView: Boolean = true) {
    val context = LocalContext.current
    val graph = context.graph
    // usually started already when the screen made the state, so the page is read while this composes
    LaunchedEffect(state) { state.startLoad(this) }
    LaunchedEffect(state, state.loaded) { if (state.loaded) ui { state.showHighlight() } }
    LaunchedEffect(state, state.page.backgroundMedia, state.page.backgroundPage, state.page.backgroundTurn, state.page.landscape, state.pageSize) { ui { state.followBackground() } }
    // an endless sheet grows when a stroke or edit ends (and follows a changed paper size)
    LaunchedEffect(state.layer.version, state.layer.strokesRev, state.layer.objectsRev, state.pageSize, state.loaded) {
        if (state.loaded) state.refreshBounds()
    }
    LaunchedEffect(state, state.locked) { if (state.locked) { state.layer.clearSelection(); state.layer.space = null } }
    // version only changes when a gesture ends: save each one; recognize after a pause
    LaunchedEffect(state.layer.version, state.loaded) {
        if (!state.loaded) return@LaunchedEffect
        state.saver.request()
        delay(2500)
        ui { state.recognizeIfDirty() }
    }
    DisposableEffect(state) {
        state.opened()
        onDispose {
            state.layer.settle() // a dot still waiting to be one
            state.closed()
            state.stopLoad()
            val id = state.page.id
            // a change from the last frame may not have reached the effect above yet; the page opened again meanwhile
            // reads it once this is stored. The page counts as being written from here, not from when the coroutine
            // starts: the undo of a move that finds no editor on the page waits for this save before it writes there
            val finalWrite = PageWrites.begin(id)
            graph.appScope.launch {
                try {
                    state.saver.finalSave(context.applicationContext, "page $id")
                } finally {
                    finalWrite.end()
                }
                if (keepView) runCatching { state.saveView() }.onFailure {
                    Log.e("Wanki", "page $id: view not saved", it)
                    Toast.makeText(context.applicationContext, "Не удалось сохранить вид страницы", Toast.LENGTH_LONG).show()
                }
                runCatching { state.recognizeIfDirty() }.onFailure { Log.e("Wanki", "page $id: recognition failed", it) }
            }.invokeOnCompletion { finalWrite.end() } // also when cancelled before it started
        }
    }
}

/**
 * Full-screen page: thin header, the zoomable canvas with the floating toolbar, and the recognized
 * text (side panel on wide windows, bottom sheet on phones).
 * Pinch with two fingers to zoom; with a pen nearby one finger pans.
 */
@Composable
fun PageEditor(
    state: PageEditorState,
    title: String,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    menu: List<HeaderAction> = emptyList(),
    nav: PageNav? = null,
    /** A two-finger fling at the page edge turns the page: +1 next, -1 previous. */
    onPageSwipe: ((Int) -> Unit)? = null,
    /** «На другую страницу…» for the lasso selection (notebooks only). */
    onMoveSelection: (() -> Unit)? = null,
    /** «В оглавление» for the lasso selection (notebooks only). */
    onOutlineSelection: (() -> Unit)? = null,
    panel: SidePanel? = null,
    bookmark: BookmarkEntity? = null,
    onUnlock: (() -> Unit)? = null,
    onNewPage: (() -> Unit)? = null,
    onNewEntry: (() -> Unit)? = null,
) {
    PageEffects(state)
    PageChrome(
        state, listOf(state.saver), title, onBack, onSearch, modifier, subtitle, menu, nav, onMoveSelection,
        onOutlineSelection = onOutlineSelection, panel = panel, bookmark = bookmark, onUnlock = onUnlock,
        onNewPage = onNewPage, onNewEntry = onNewEntry,
    ) { calls ->
        val inverted = app.wanki.ui.theme.paperInverted()
        val desk = AppTheme.tokens.page.desk
        val paint = AppTheme.tokens.page.let { if (inverted) it.underInversion() else it }
        InkSurface(
            inverted = inverted,
            inkColor = app.wanki.ui.theme.PaperInversion::invert,
            layer = state.layer,
            tool = state.canvasTool,
            viewport = state.viewport,
            enabled = state.loaded && !state.retired,
            readOnly = state.readOnly,
            reading = state.locked,
            gestures = true,
            eraser = state.eraser,
            previous = state.previousTool,
            prefs = LocalContext.current.graph.settings.pageInput,
            onViewGestureEnd = state::onViewGestureEnd,
            onPageSwipe = onPageSwipe,
            openMasks = state.openMasks,
            onMask = state::onMask,
            onText = if (state.objectsAllowed) state::onText else null,
            onReadTap = state::onReadTap,
            calls = calls,
            lasso = state.lasso,
            space = state.space,
            modifier = Modifier.fillMaxSize().then(if (inverted) Modifier.background(desk) else Modifier).testTag("page-canvas"),
            background = {
                if (state.infinite) drawBoard(state.viewport.visibleWorld(), state.viewport.scale, paint)
                else {
                    drawPage(state.template, state.page.landscape, state.pageSize, state.contentBottom, state.viewport.visibleWorld(), paint, state.page.marginRight, state.page.marginBottom)
                    state.background?.let { b ->
                        drawIntoCanvas { PageBackgrounds.draw(it.nativeCanvas, b, PageBackgrounds.box(state.page.landscape, state.pageSize)) }
                    }
                }
            },
        )
        PageBookmark(state, bookmark)
        HighlightBoxes(state)
        SourceAreaOutline(state)
        if (state.backgroundFailed) BackgroundFailed(Modifier.align(Alignment.TopStart))
    }
}

/** «Фон не загрузился». */
@Composable
internal fun BackgroundFailed(modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small, modifier = modifier.padding(8.dp)) {
        Text(
            "Фон не загрузился",
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).testTag("background-failed"),
        )
    }
}

/**
 * Everything around the canvas of a page screen: header, floating toolbar, selection bar, the recognised text, dialogs and
 * save errors; in the focus mode only the canvas, and the toolbar when the pen calls it. They work on [state], the page
 * being read or written on; [savers] are those of every page open on the screen, [history] (a canvas of several pages) undoes across them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageChrome(
    state: PageEditorState,
    savers: List<SerialSaver>,
    title: String,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    menu: List<HeaderAction> = emptyList(),
    nav: PageNav? = null,
    onMoveSelection: (() -> Unit)? = null,
    history: UndoRedo? = null,
    onOutlineSelection: (() -> Unit)? = null,
    /** The notebook's side panel: over the page or beside it. */
    panel: SidePanel? = null,
    /** The bookmark of the page being read: shown in the header. */
    bookmark: BookmarkEntity? = null,
    /** «Править»: shown while the pages are for reading only. */
    onUnlock: (() -> Unit)? = null,
    /** Something is written on the page [state] other than on the canvas (in the zoom box). */
    onUsed: (PageEditorState) -> Unit = {},
    /** Ctrl+N and Ctrl+Shift+N of a physical keyboard; null: not here. */
    onNewPage: (() -> Unit)? = null,
    onNewEntry: (() -> Unit)? = null,
    canvas: @Composable BoxScope.(CanvasCalls) -> Unit,
) {
    val context = LocalContext.current
    val graph = context.graph
    var translateAll by remember { mutableStateOf(false) }
    var maskCards by remember { mutableStateOf(false) }
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    val insert = remember(state) { InsertUi() }
    val settings = graph.settings
    val focus = LocalFocusMode.current
    val density = LocalDensity.current
    val bar = remember(settings, density) { BarState(settings, density) }
    // in the focus mode the toolbar is off until the pen calls it
    var focusBar by remember { mutableStateOf(false) }
    LaunchedEffect(focus.on) { focusBar = false }
    DisposableEffect(Unit) { onDispose { focus.on = false } }
    KeepScreenOn(settings.keepScreenOn)
    OpenLink(state, scope)
    val barAllowed = !state.locked && !state.readOnly
    val barShown = barAllowed && (if (focus.on) focusBar else settings.barShown)
    val showBar = { shown: Boolean -> if (focus.on) focusBar = shown else settings.barShown = shown }
    val callBar = { x: Float, y: Float -> if (barAllowed) { bar.call(x, y); showBar(true) } }
    val calls = CanvasCalls(
        penTap = if (settings.penDoubleTap && barAllowed) callBar else null,
        penButton = if (barAllowed) ({ x, y -> if (barShown) showBar(false) else callBar(x, y) }) else null,
        focus = { focus.on = !focus.on },
        erased = { if (state.eraser.back) state.toolBack() },
        pipette = if (barAllowed && state.pipette) ({ c ->
            if (c == null) scope.launch { undo.say("Не удалось взять цвет") } else state.selectTool(state.tool.withColor(c))
            state.pipette = false
        }) else null,
        fingerMoved = {
            // told once: a page that does not take a finger looks broken to who has no pen
            if (!settings.fingerHintShown) {
                settings.fingerHintShown = true
                scope.launch { undo.say("Палец листает страницу. Писать пальцем — в меню ⋮") }
            }
        },
    )
    var editorSettings by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.SideEffect { app.wanki.input.OpenTrace.mark("PageEditor composed") }
    // leaving while saves fail asks first; leaving any other way still saves once more and reports a failure
    val back = rememberGuardedBack(savers, onBack)
    BackHandler(focus.on) { focus.on = false }
    BackHandler(state.pipette) { state.pipette = false }
    var snapshot by remember(state) { mutableStateOf<InkRect?>(null) }
    // lines to write on are on sheets only
    val zoomAllowed = barAllowed && state.objectsAllowed && !state.infinite && state.loaded
    val zoom = if (zoomAllowed && state.ui.zoomBox) remember(state) { ZoomBoxState(state, settings) } else null
    BackHandler(zoom != null) { state.ui.zoomBox = false }
    // the block being typed: stored when leaving it; a new block made with the «Текст» tool gives the tool before it back
    val finishText = {
        val t = state.ui.textTap
        state.ui.closeText()
        if (t != null && t.fromTool && t.id == null && !settings.textPinned && t.page.tool.kind == ToolKind.TEXT) t.page.toolBack()
    }
    val typing = state.ui.textTap?.takeIf { !state.locked && it.page.editable }
    LaunchedEffect(state.locked) { if (state.locked) state.ui.closeText() }
    BackHandler(typing != null) { finishText() }
    var hotkeys by remember { mutableStateOf(false) }
    val onKey by androidx.compose.runtime.rememberUpdatedState { k: Hotkey ->
        val undoRedo = history ?: state.history
        val editor = RichEditors.current
        when (k) {
            Hotkey.Undo -> { if (undoRedo.canUndo) undoRedo.undo(); true }
            Hotkey.Redo -> { if (undoRedo.canRedo) undoRedo.redo(); true }
            Hotkey.Search -> { onSearch(); true }
            Hotkey.NewPage -> onNewPage?.let { if (!state.locked) it(); true } ?: false
            Hotkey.NewEntry -> onNewEntry?.let { it(); true } ?: false
            Hotkey.PageUp -> nav?.let { if (it.index > 0) it.onIndex(it.index - 1); true } ?: false
            Hotkey.PageDown -> nav?.let { if (it.index < it.count - 1) it.onIndex(it.index + 1); true } ?: false
            Hotkey.Help -> { hotkeys = true; true }
            Hotkey.Escape -> when {
                state.ui.textTap != null -> { finishText(); true }
                state.layer.hasSelection -> { state.layer.clearSelection(); true }
                else -> false
            }
            is Hotkey.Tool -> if (!barAllowed) false else {
                settings.barConfig.items(state.objectsAllowed).mapNotNull { it.tool }.getOrNull(k.n - 1)
                    ?.let { state.selectTool(state.tool.pick(it)); true } ?: false
            }
            Hotkey.Bold -> editor?.toggle(app.wanki.input.SpanKind.BOLD) != null
            Hotkey.Italic -> editor?.toggle(app.wanki.input.SpanKind.ITALIC) != null
            Hotkey.Underline -> editor?.toggle(app.wanki.input.SpanKind.UNDERLINE) != null
            Hotkey.Strike -> editor?.toggle(app.wanki.input.SpanKind.STRIKE) != null
            Hotkey.Indent -> editor?.indent(1) != null
            Hotkey.Outdent -> editor?.indent(-1) != null
        }
    }
    DisposableEffect(Unit) {
        val h: (Hotkey) -> Boolean = { onKey(it) }
        PageKeys.put(h)
        onDispose { PageKeys.remove(h) }
    }

    BoxWithConstraints(modifier) {
        val wide = maxWidth >= 600.dp
        val sheetMax = maxHeight / 2
        // the page stays the larger part
        val zoomHeight = (maxHeight * 0.3f).coerceIn(120.dp, 260.dp)
        val canDock = maxWidth >= PANEL_DOCK_MIN
        val panelButton = panel?.let { HeaderAction(R.drawable.ic_side_panel, "Панель тетради", "side-panel-button") { it.state.toggle(canDock) } }
        Column(Modifier.fillMaxSize()) {
            val paste = if (state.pastable() != null && state.writable) {
                listOf(HeaderAction(R.drawable.ic_content_paste, "Вставить", "menu-paste") { state.paste() })
            } else emptyList()
            val inserts = if (state.objectsAllowed && state.writable) listOf(
                HeaderAction(R.drawable.ic_text_fields, "Текстовый блок", "menu-insert-text") { state.ui.openText(TextTap(state, null, 0f, 0f, centred = true)) },
                HeaderAction(R.drawable.ic_image, "Картинка", "menu-insert-image") { insert.picture = true },
            ) + (if (state.infinite) emptyList() else listOf(
                HeaderAction(R.drawable.ic_keyboard, "Печатать страницу", "menu-type-page") { state.typePage() },
            )) else emptyList()
            val masks = if (state.hasMasks) listOf(
                HeaderAction(R.drawable.ic_tape, "Открыть всё", "menu-masks-open") { state.openAllMasks(true) },
                HeaderAction(R.drawable.ic_tape, "Закрыть всё", "menu-masks-close") { state.openAllMasks(false) },
            ) + (if (!state.readOnly) listOf(HeaderAction(R.drawable.ic_tape, "Карточки из скотча", "menu-mask-cards") { maskCards = true }) else emptyList())
            else emptyList()
            val view = listOf(
                HeaderAction(R.drawable.ic_fullscreen, "Режим фокуса", "menu-focus") {
                    focus.on = true
                    scope.launch { undo.say("Тап четырьмя пальцами или «Назад» вернут панели") }
                },
            ) + (if (!barAllowed) emptyList() else listOf(
                HeaderAction(R.drawable.ic_stylus, if (settings.barShown) "Скрыть панель инструментов" else "Показать панель инструментов", "menu-toolbar") {
                    settings.barShown = !settings.barShown
                },
            )) + (if (!state.writable) emptyList() else listOf(
                HeaderAction(R.drawable.ic_edit, if (settings.fingerWrites) "Не писать пальцем" else "Писать пальцем", "menu-finger") { settings.fingerWrites = !settings.fingerWrites },
                HeaderAction(R.drawable.ic_ink_eraser, "Очистить страницу", "menu-clear-page") { clearPage(graph, undo, scope, state, null) },
            )) + (if (!zoomAllowed) emptyList() else listOf(
                HeaderAction(R.drawable.ic_zoom_in, if (zoom != null) "Закрыть лупу письма" else "Лупа письма", "menu-zoom-box") { state.ui.zoomBox = !state.ui.zoomBox },
            )) + HeaderAction(R.drawable.ic_settings, "Панель и перо…", "menu-editor-settings") { editorSettings = true } +
                HeaderAction(R.drawable.ic_keyboard, "Клавиши (Ctrl+/)", "menu-hotkeys") { hotkeys = true }
            if (!focus.on) EditorHeader(
                title, subtitle, wide, onBack = back, nav = nav, leading = panelButton.takeIf { wide },
                actions = listOfNotNull(
                    onUnlock?.takeIf { state.locked }?.let { HeaderAction(R.drawable.ic_lock, "Только чтение — разрешить правку", "header-unlock", onClick = it) },
                    HeaderAction(R.drawable.ic_stylus, "Показать панель инструментов", "toolbar-show") { settings.barShown = true }.takeIf { barAllowed && !settings.barShown },
                    HeaderAction(R.drawable.ic_search, "Поиск", "editor-search", onClick = onSearch),
                ),
                menu = paste + inserts + masks + menu + view, bookmark = bookmark,
            )
            if (state.layer.hasSelection && !state.readOnly && !state.locked) {
                SelectionBar(
                    state.layer, state.notebook.language, Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    onMoveToPage = onMoveSelection,
                    onEditText = if (state.objectsAllowed) ({ id -> state.ui.openText(TextTap(state, id, 0f, 0f)) }) else null,
                    cardSource = state.cardSource(),
                    onOutline = onOutlineSelection,
                    onSnapshot = { snapshot = state.layer.selectionBounds()?.let { snapshotArea(it, if (state.infinite) null else state.bounds) } },
                    onCopyPdfText = state.layer.selectionBounds()?.let { b -> state.backgroundTextIn(b) }?.takeIf { it.isNotBlank() }?.let { text ->
                        { copyToClipboard(context, text); scope.launch { undo.say("Текст скопирован") } }
                    },
                )
            }
            val circled = state.layer.circled
            if (circled != null && !state.layer.hasSelection && state.tool.isLasso && state.writable) AreaBar(
                onSnapshot = { snapshot = snapshotArea(circled, if (state.infinite) null else state.bounds, pad = 0f) },
                onClose = { state.layer.circled = null }, Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                onCopyText = state.backgroundTextIn(circled).takeIf { it.isNotBlank() }?.let { text ->
                    {
                        copyToClipboard(context, text)
                        state.layer.circled = null
                        scope.launch { undo.say("Текст скопирован") }
                    }
                },
            )
            if (state.readOnly) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Страницу не удалось прочитать",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).testTag("page-unreadable"),
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Row(Modifier.fillMaxSize()) {
                    if (panel != null && panel.state.docked(canDock) && !focus.on) PanelDocked(panel)
                    Box(Modifier.weight(1f).fillMaxSize().onSizeChanged { bar.area = it }) {
                        Box(Modifier.fillMaxSize().panelEdgeSwipe(panel != null && !focus.on && !panel.state.isOpen(canDock)) { panel?.state?.open(canDock) }) { canvas(calls) }
                        if (zoom != null) ZoomFrameOverlay(zoom)
                        if (barShown) FloatingToolbar(
                            bar, settings, state.tool, state::selectTool, state.eraser, state::selectEraser, history ?: state.history, state.objectsAllowed, compact = !wide,
                            onHide = { showBar(false) },
                            onPipette = { state.pipette = true },
                            onClear = { clearPage(graph, undo, scope, state, state.eraser.target.takeUnless { it == EraserTarget.INK }) },
                            lasso = state.lasso, onLasso = state::selectLasso,
                            zoomOn = zoom != null, onZoom = if (zoomAllowed) ({ state.ui.zoomBox = !state.ui.zoomBox }) else null,
                        )
                        if (barAllowed && state.pipette) PipetteHint(onCancel = { state.pipette = false }, Modifier.align(Alignment.TopCenter))
                    }
                    if (state.showText && wide && !focus.on) {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, border = AppTheme.tokens.border, modifier = Modifier.width(280.dp).fillMaxSize()) {
                            androidx.compose.runtime.key(state) { RecognizedLinesPanel(state, onTranslate = { translateAll = true }) }
                        }
                    }
                }
                if (panel != null && !focus.on) PanelOverlay(panel, canDock)
            }
            if (zoom != null) androidx.compose.runtime.key(zoom) {
                ZoomBox(zoom, history ?: state.history, zoomHeight, onUsed = { onUsed(state) }, onClose = { state.ui.zoomBox = false })
            }
            if (typing != null) androidx.compose.runtime.key(typing) { TextEditorPanel(typing, settings, onDone = finishText) }
            if (focus.on || wide || (panelButton == null && nav == null)) Unit
            else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // a phone's header has no room for it
                if (panelButton != null) IconButton(onClick = panelButton.onClick, modifier = Modifier.testTag(panelButton.tag!!)) {
                    Icon(painterResource(panelButton.icon), contentDescription = panelButton.label)
                }
                Box(Modifier.weight(1f).padding(end = if (panelButton != null) 48.dp else 0.dp)) { nav?.let { PageNavBar(it.index, it.count, it.onIndex) } }
            }
        }
        SaveErrorSnackbar(savers, Modifier.align(Alignment.BottomCenter))
        ErrorSnackbar(state.viewError, "Не удалось сохранить вид страницы", onRetry = state::retryViewSave, modifier = Modifier.align(Alignment.BottomCenter))
        if (state.showText && !wide && !focus.on) {
            ModalBottomSheet(
                onDismissRequest = { state.showText = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                modifier = Modifier.heightIn(max = sheetMax),
            ) {
                androidx.compose.runtime.key(state) { RecognizedLinesPanel(state, onTranslate = { translateAll = true }) }
            }
        }
    }
    if (state.showPaper && !state.infinite) {
        // turning the page to portrait can leave writing past its edge: offer to select it
        var turned by remember { mutableStateOf(false) }
        val offPage = remember(turned, state.page.landscape, state.layer.strokesRev) { if (turned && !state.page.landscape && !state.endless) state.offPageCount() else 0 }
        AppDialog(
            onDismissRequest = { state.showPaper = false },
            title = { Text("Бумага") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    FilterChip(
                        state.page.landscape,
                        {
                            graph.appScope.listAction(undo, "Не удалось повернуть страницу") {
                                state.setLandscape(!state.page.landscape)
                                turned = true
                            }
                        },
                        { Text("Альбомная страница") },
                        enabled = !state.endless,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("paper-landscape"),
                    )
                    if (offPage > 0) {
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.padding(vertical = 4.dp)) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text("Часть записей оказалась за краем страницы", style = MaterialTheme.typography.bodyMedium)
                                TextButton(
                                    onClick = {
                                        state.selectOffPage()
                                        state.showPaper = false
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("select-offpage"),
                                ) { Text("Выделить их") }
                            }
                        }
                    }
                    PageTemplate.entries.forEach { t ->
                        TextButton(
                            onClick = {
                                state.showPaper = false
                                graph.appScope.listAction(undo, "Не удалось сменить бумагу") { state.setTemplate(t) }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(
                                (if (t == state.template) "✓ " else "") + t.label(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { state.showPaper = false }) { Text("Закрыть") } },
        )
    }
    val paper = AppTheme.tokens.page
    snapshot?.let { area ->
        SnapshotDialog(onPage = state.objectsAllowed, onPick = { to ->
            snapshot = null
            takeSnapshot(context.applicationContext, graph, undo, state, area, to, paper)
        }, onDismiss = { snapshot = null })
    }
    if (editorSettings) EditorSettingsDialog(settings, onDismiss = { editorSettings = false })
    if (hotkeys) HotkeysDialog(onDismiss = { hotkeys = false })
    var pageCard by remember { mutableStateOf<Pair<String, String?>?>(null) }
    if (translateAll) TextActionsDialog(
        initialText = state.recognizedText, onDismiss = { translateAll = false },
        onMakeCard = { t, tr -> translateAll = false; pageCard = t to tr },
    )
    // a card from the whole page: no selection, so no bounds and no picture
    pageCard?.let { seed ->
        CardFromSelectionDialog(
            state.cardSource(), read = { SelectionContent(state.recognizedText, null, null) }, onDismiss = { pageCard = null }, initial = seed,
        )
    }
    if (maskCards) MaskCardsDialog(state.cardSource(), flush = { state.saver.flush() }, onDismiss = { maskCards = false })
    val owner = PicturePickers.registry?.let { r ->
        remember(r) { object : ActivityResultRegistryOwner { override val activityResultRegistry = r } }
    } ?: LocalActivityResultRegistryOwner.current
    if (owner != null) CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { InsertDialogs(state, insert) }
}

/** The pipette is in hand. */
@Composable
private fun PipetteHint(onCancel: () -> Unit, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.inverseSurface, shape = MaterialTheme.shapes.medium, modifier = modifier.padding(8.dp).testTag("pipette-hint")) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Коснитесь цвета на странице", color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp).testTag("pipette-cancel")) { Text("Отмена", color = MaterialTheme.colorScheme.inversePrimary) }
        }
    }
}

@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

/** Opens an address tapped while reading. */
@Composable
private fun OpenLink(state: PageEditorState, scope: CoroutineScope) {
    val context = LocalContext.current
    val undo = LocalUndo.current
    val link = state.ui.link ?: return
    LaunchedEffect(link) {
        state.ui.link = null
        try {
            context.startActivity(linkIntent(link))
        } catch (e: ActivityNotFoundException) {
            scope.launch { undo.say("Нет приложения, чтобы открыть ссылку") }
        }
    }
}

/** What opens a link of a text block: a web page, a call, a letter, or a calendar event on a date. */
private fun linkIntent(link: String): Intent {
    PageLinks.dateOf(link)?.let { day ->
        val start = day.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        return Intent(Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI)
            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_ALL_DAY, true)
    }
    val uri = Uri.parse(link)
    return when (uri.scheme) {
        "tel" -> Intent(Intent.ACTION_DIAL, uri)
        "mailto" -> Intent(Intent.ACTION_SENDTO, uri)
        else -> Intent(Intent.ACTION_VIEW, uri)
    }
}

/** Which insert dialog is open. */
private class InsertUi {
    var picture by mutableStateOf(false)
}

/** Lets a test answer the picture pickers ([ActivityResultRegistry]); null in the app. */
object PicturePickers {
    @VisibleForTesting
    var registry: ActivityResultRegistry? = null
}

/** The «Картинка» choice («Из галереи», «Снимок»). */
@Composable
private fun InsertDialogs(state: PageEditorState, insert: InsertUi) {
    val context = LocalContext.current
    val graph = context.graph
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    // the camera's file, kept across recreation while the camera app is open
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) importPicture(context.applicationContext, graph, undo, state, uri, null)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = shot?.let(::File)
        shot = null
        if (file == null) return@rememberLauncherForActivityResult
        if (taken && file.length() > 0) importPicture(context.applicationContext, graph, undo, state, Uri.fromFile(file), file) else file.delete()
    }
    if (insert.picture) {
        AppDialog(
            onDismissRequest = { insert.picture = false },
            title = { Text("Картинка") },
            text = {
                Column {
                    PictureSource("Из галереи", R.drawable.ic_photo_library, "insert-gallery") {
                        insert.picture = false
                        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    PictureSource("Снимок", R.drawable.ic_photo_camera, "insert-camera") {
                        insert.picture = false
                        try {
                            val file = File(context.cacheDir, "camera/shot-${java.util.UUID.randomUUID()}.jpg").apply { parentFile?.mkdirs() }
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                            shot = file.path
                            camera.launch(uri)
                        } catch (e: ActivityNotFoundException) {
                            shot = null
                            scope.launch { undo.say("Нет приложения камеры") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { insert.picture = false }) { Text("Отмена") } },
        )
    }
}

@Composable
internal fun PictureSource(label: String, icon: Int, tag: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag)) {
        androidx.compose.material3.Icon(painterResource(icon), contentDescription = null)
        Text(label, modifier = Modifier.padding(start = 12.dp).weight(1f))
    }
}

/** Stores the picture at [uri] (on IO) and puts it on [state]'s page; a failure is said in the shell snackbar. [cleanup] is deleted after. */
private fun importPicture(context: android.content.Context, graph: AppGraph, undo: Undo, state: PageEditorState, uri: Uri, cleanup: File?) {
    graph.appScope.launch {
        try {
            val (name, size) = withContext(Dispatchers.IO) {
                val n = PictureImport.prepare(context, uri, graph.media)
                n to PictureImport.size(graph.media, n)
            }
            ui {
                when {
                    !state.editable -> undo.say("Картинка не вставлена: страница закрыта")
                    size == null || !state.insertPicture(name, size.first, size.second) -> undo.say("Не удалось вставить картинку")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Wanki", "page ${state.page.id}: picture not inserted", e)
            ui { undo.say(if (e is java.io.IOException && e.message == "unreadable") "Это не картинка" else "Не удалось вставить картинку") }
        } finally {
            cleanup?.delete()
        }
    }
}

/** One low-priority thread for work that may wait (a page's save chunks), so it does not slow the page being opened. */
private val Background = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
    Thread(r, "wanki-background").apply {
        priority = Thread.MIN_PRIORITY
        isDaemon = true
    }
}.asCoroutineDispatcher()

private fun pageSizeOf(notebook: NotebookEntity): PageSize = runCatching { PageSize.valueOf(notebook.pageSize) }.getOrDefault(PageSize.A4)
