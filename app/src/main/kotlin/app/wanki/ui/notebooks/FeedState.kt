package app.wanki.ui.notebooks

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.splineBasedDecay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.wanki.AppGraph
import app.wanki.data.NotebookEntity
import app.wanki.data.PageEntity
import app.wanki.data.PageSize
import app.wanki.ink.InkRect
import app.wanki.ink.InkStroke
import app.wanki.input.AutoPage
import app.wanki.input.FeedHistory
import app.wanki.input.FeedPageViewport
import app.wanki.input.FeedScrub
import app.wanki.input.FeedSheet
import app.wanki.input.FeedViewport
import app.wanki.input.FeedWindow
import app.wanki.input.Handle
import app.wanki.input.InkTarget
import app.wanki.input.InkTiles
import app.wanki.input.OpenTrace
import app.wanki.input.ScrubHandle
import app.wanki.input.SelectionHandles
import app.wanki.input.ShapePreview
import app.wanki.input.Tap
import app.wanki.input.TilePool
import app.wanki.ui.common.PageGeometry
import app.wanki.ui.common.SerialSaver
import app.wanki.ui.common.UndoRedo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** A page of the feed whose ink is in memory: its editor and the bitmaps of its ink. */
class FeedPage(val state: PageEditorState, val tiles: InkTiles)

/**
 * «Лента»: the pages of an entry one under another on one canvas. Only the pages on screen and their neighbours
 * ([FeedWindow]) have an editor ([loaded]); the others are drawn as empty sheets. Main thread; [scope] is the screen's.
 */
class FeedState(
    private val graph: AppGraph,
    private val scope: CoroutineScope,
    notebook: NotebookEntity,
    pages: List<PageEntity>,
    private val ui: PageUiState,
    private val density: Density,
) : UndoRedo {
    var notebook by mutableStateOf(notebook)
        private set
    var pages by mutableStateOf(pages)
        private set

    val viewport = FeedViewport(with(density) { GAP.toPx() })
    /** What a touch beside the pages scrolls with. */
    internal val nav = FeedPageViewport(viewport, "")
    /** The tool and the eraser, the same on every page. */
    val tools = PageTools(graph.settings, notebook.kind)
    val history = FeedHistory()
    private val pool = TilePool()

    /** «Только чтение»: nothing can be written. */
    val locked: Boolean get() = ui.locked
    /** What the canvas works with: while a text block is typed in, a tap on a page starts another one, whatever is in hand. */
    val canvasTool: app.wanki.input.ToolSelection
        get() = if (ui.textTap != null && !locked) tools.tool.pick(app.wanki.input.ToolKind.TEXT) else tools.tool

    /** The editors of the pages in memory, by page id. */
    val loaded = mutableStateMapOf<String, FeedPage>()
    /** Where the content of unloaded endless pages ends, so they keep their height. */
    private val bottoms = HashMap<String, Float>()

    /** The page written on last. */
    var lastUsed by mutableStateOf<String?>(null)
        private set
    /** The shape being held, on [lastUsed]. */
    internal var held by mutableStateOf<ShapePreview?>(null)

    /** A stroke was written on a page. */
    var onWritten: (PageEditorState, InkStroke) -> Unit = { _, _ -> }
    /** The feed was pulled up past its end far enough for a new page. */
    var onPulled: () -> Unit = {}
    /** A page is on its way already. */
    var adding: () -> Boolean = { false }

    private var opening: String? = null
    /** The opening page has been read: its neighbours may be. */
    private val settled: Boolean get() = opening?.let { loaded[it]?.state?.loaded } ?: true

    private val pageSize: PageSize get() = runCatching { PageSize.valueOf(notebook.pageSize) }.getOrDefault(PageSize.A4)

    /** Opens at [page]: its editor exists from now on, so its ink is read while the screen composes. */
    fun open(page: PageEntity, preload: InkPreloadSlot?, highlight: String?, onHighlightShown: () -> Unit, area: InkRect?) {
        opening = page.id
        load(page, preload, highlight, onHighlightShown, area)
        // the sheet has its real size from here on, before anything is drawn on it or the view is stored
        loaded.getValue(page.id).state.onLoaded = { viewport.setSheets(sheets()); viewport.settle() }
        viewport.working = { active.state.page.id }
        viewport.canPull = { !locked && AutoPage.afterPull(lastEmpty(), pageSize == PageSize.ENDLESS, adding()) }
        viewport.setSheets(sheets())
        viewport.startAt(page.id, page.viewScale, page.viewX ?: 0f, page.viewY ?: 0f)
    }

    /** The notebook's settings or the entry's pages changed. Called after each composition. */
    fun update(notebook: NotebookEntity, pages: List<PageEntity>) {
        if (this.notebook != notebook) this.notebook = notebook
        if (this.pages != pages) this.pages = pages
        for (p in loaded.values) if (p.state.notebook != notebook) p.state.notebook = notebook
        for (row in pages) loaded[row.id]?.state?.adopt(row)
        if (lastUsed != null && pages.none { it.id == lastUsed }) lastUsed = null
        viewport.setSheets(sheets())
    }

    /** The size of every page's sheet, read in composition: an endless page that grew moves the ones below it. */
    fun sheets(): List<FeedSheet> = pages.map { p ->
        val s = loaded[p.id]?.state?.bounds
        if (s != null) FeedSheet(p.id, s.width, s.height)
        else PageGeometry.size(p.landscape, pageSize, bottoms[p.id] ?: 0f).let { FeedSheet(p.id, it.width, it.height) }
    }

    private fun load(page: PageEntity, preload: InkPreloadSlot? = null, highlight: String? = null, onShown: () -> Unit = {}, area: InkRect? = null) {
        if (page.id in loaded) return
        OpenTrace.mark("feed: editor state created")
        val state = PageEditorState(
            graph, notebook, page, infinite = false, ui = ui, preload = preload, highlightQuery = highlight,
            onHighlightShown = onShown, sourceArea = area, feed = viewport, tools = tools,
        )
        val id = page.id
        state.backgroundSide = { side -> viewport.visible.let { v -> FeedWindow.backgroundSide(side, viewport.layout.indexOf(id) in v, v.count()) } }
        // an endless page keeps the height it had while its ink is read again
        bottoms[id]?.let(state::expectBottom)
        state.layer.onEdit = { history.edited(id) }
        state.layer.onWritten = { onWritten(state, it) }
        state.onReopen = { row -> reopen(state, row) }
        loaded[id] = FeedPage(state, InkTiles(state.layer, scope, pool))
        state.startLoad(scope)
    }

    /** The stored page [row] was rewritten under [old]: a new editor takes its place (its undo steps are gone). */
    private fun reopen(old: PageEditorState, row: PageEntity) {
        val p = loaded[row.id]?.takeIf { it.state === old } ?: return
        loaded.remove(row.id)
        p.tiles.dispose()
        history.forget(row.id)
        load(row)
        viewport.setSheets(sheets())
    }

    private fun unload(id: String) {
        val p = loaded.remove(id) ?: return
        if (p.state.loaded) bottoms[id] = p.state.contentBottom
        p.tiles.dispose()
        history.forget(id)
    }

    /** Loads the pages coming into view and unloads the ones far from it, as long as it runs. */
    suspend fun followWindow() {
        snapshotFlow { Triple(pages, viewport.visible, settled) }.collectLatest { (pages, visible, settled) ->
            // dragging the quick-scroll thumb passes pages nobody looks at
            if (scrub.dragging) delay(SCRUB_LOAD_MS)
            if (visible.isEmpty() || pages.isEmpty() || visible.last >= pages.size) return@collectLatest
            val change = FeedWindow.change(pages.map { it.id }, loaded.keys.toSet(), visible, pinned(), settled)
            val byId = pages.associateBy { it.id }
            change.load.forEach { id -> load(byId.getValue(id)) }
            change.unload.forEach(::unload)
        }
    }

    /** Pages with something that is not stored yet, and the one written on last (its undo steps stay). */
    private fun pinned(): Set<String> = loaded.filterValues { it.state.saver.error.value != null || it.state.saveHolds > 0 }.keys + setOfNotNull(lastUsed)

    /** The screen is left: the bitmaps go (the editors save by themselves, [PageEffects]). */
    fun dispose() {
        viewJob?.cancel()
        loaded[current?.id]?.state?.let { s -> graph.appScope.launch { saveView(s) } }
        loaded.values.forEach { it.tiles.dispose() }
        // «Поиск» marks and the read-ahead belong to a page that was never shown
        loaded.values.forEach { it.state.stopLoad() }
    }

    // --- which page the toolbar, the menus and the panels work on

    /** The page being read. */
    val current: PageEntity? get() = pages.getOrNull(viewport.current)

    private fun onScreen(id: String) = viewport.layout.indexOf(id) in viewport.visible

    private var lastActive: FeedPage? = null

    /** The page with the selection, else the one a new screen size kept, else the one written on last, as long as they are on screen; else the one being read. */
    val active: FeedPage
        get() {
            val p = loaded.values.firstOrNull { it.state.layer.hasSelection && onScreen(it.state.page.id) }
                ?: viewport.held?.takeIf(::onScreen)?.let { loaded[it] }
                ?: lastUsed?.takeIf(::onScreen)?.let { loaded[it] }
                ?: loaded[current?.id]
                ?: lastActive?.takeIf { loaded[it.state.page.id] === it }
                ?: loaded[opening]
                ?: loaded.values.first()
            lastActive = p
            return p
        }

    val savers: List<SerialSaver> get() = loaded.values.map { it.state.saver }

    /** Stores what is not stored yet on every page in memory. */
    suspend fun saveAll() {
        loaded.values.forEach { it.state.layer.settle() }
        val all = savers
        all.forEach { it.request() }
        all.forEach { it.flush() }
    }

    // --- undo across pages

    override val canUndo: Boolean get() = history.canUndo { loaded[it]?.state?.layer?.canUndo == true }
    override val canRedo: Boolean get() = history.canRedo { loaded[it]?.state?.layer?.canRedo == true }

    override fun undo() = shown(history.undo({ loaded[it]?.state?.layer?.canUndo == true }) { loaded.getValue(it).state.layer.undo() })
    override fun redo() = shown(history.redo({ loaded[it]?.state?.layer?.canRedo == true }) { loaded.getValue(it).state.layer.redo() })

    /** A page changed off screen is scrolled to. */
    private fun shown(id: String?) {
        if (id != null && !onScreen(id)) viewport.scrollTo(id)
    }

    // --- touches

    /** The page under a screen point, or the one whose selection handles are there. */
    internal fun pick(x: Float, y: Float): InkTarget {
        if (tools.tool.isLasso) {
            val held = loaded.values.firstOrNull { it.state.layer.hasSelection && onScreen(it.state.page.id) }
            val box = held?.state?.layer?.selectionBounds()
            if (held != null && box != null) {
                val vp = held.state.viewport
                if (SelectionHandles.hit(vp.toWorldX(x), vp.toWorldY(y), box, vp.scale, with(density) { 48.dp.toPx() }) != Handle.NONE) return target(held)
            }
        }
        val at = viewport.shown.pageAt(viewport.layout, x, y, viewport.layout.gap / 2) ?: return beside
        val page = loaded[viewport.layout.sheets[at.page].id] ?: return beside
        return target(page)
    }

    private val beside = InkTarget(null, null, nav, writable = false)

    private fun target(p: FeedPage) = InkTarget(
        p.state.page.id, p.state.layer, p.state.viewport, p.state.loaded && !p.state.readOnly && !p.state.retired && !locked,
        p.state::onMask, p.state::onText, p.state::onReadTap, p.state.bounds, p.state.space,
    )

    /** Writing, erasing or selecting starts on a page: a selection on another one is over. */
    internal fun onTarget(t: InkTarget) {
        val id = t.key ?: return
        lastUsed = id
        viewport.release()
        for (p in loaded.values) if (p.state.page.id != id) {
            val l = p.state.layer
            if (l.hasSelection || l.circled != null) l.clearSelection()
            l.space = null // a line that waited there
        }
    }

    /** The page [id] is written on in the zoom box. */
    internal fun used(id: String) {
        lastUsed = id
        viewport.release()
    }

    internal fun onTap(t: Tap) = when (t) {
        Tap.TWO_FINGER -> undo()
        Tap.THREE_FINGER -> redo()
        Tap.FOUR_FINGER -> Unit
    }

    /** A finger or pen on the canvas stops a fling and the way back of a pull. */
    fun onTouched() {
        motion?.cancel()
        viewport.touched()
    }

    private var motion: Job? = null

    /** The fingers lifted at this speed (px/s): the feed goes on and slows down. */
    fun fling(vx: Float, vy: Float) {
        if (viewport.over > 0f || (vx == 0f && vy == 0f)) return
        motion?.cancel()
        motion = scope.launch {
            launch { decay(vx) { viewport.scrollBy(it, 0f) } }
            launch { decay(vy) { viewport.scrollBy(0f, it) } }
        }.also { it.invokeOnCompletion { viewMoved() } }
    }

    private suspend fun decay(velocity: Float, scroll: (Float) -> Boolean) {
        if (velocity == 0f) return
        var last = 0f
        AnimationState(0f, velocity).animateDecay(splineBasedDecay(density)) {
            val d = value - last
            last = value
            if (d != 0f && !scroll(d)) cancelAnimation()
        }
    }

    private val pullPx = with(density) { PULL.toPx() }
    /** Pulled far enough: letting go adds a page. */
    val pulledEnough: Boolean get() = viewport.over >= pullPx

    /** The fingers lifted: a pull past the end adds a page when it went far enough, and the feed goes back. */
    fun onNavigationEnd() {
        viewMoved()
        if (!viewport.letGo()) return
        val add = pulledEnough && viewport.canPull()
        motion?.cancel()
        motion = scope.launch { Animatable(viewport.over).animateTo(0f) { viewport.pullBack(value) } }
        if (add) onPulled()
    }

    /** Whether the last page is empty; null while it is not in memory. */
    fun lastEmpty(): Boolean? {
        val s = pages.lastOrNull()?.let { loaded[it.id]?.state } ?: return null
        if (!s.loaded) return null
        // a page that could not be read is not empty
        return !s.readOnly && AutoPage.isEmpty(s.layer.strokes.size, s.layer.objects.size, s.page.backgroundMedia != null)
    }

    /** Screen y of the end of the last sheet. */
    val endY: Float get() = viewport.layout.let { l -> if (l.size == 0) 0f else (viewport.shown.y + l.height * viewport.scale).toFloat() }

    fun scrollTo(id: String) {
        motion?.cancel()
        viewport.scrollTo(id)
        viewMoved()
    }

    // --- the view is remembered with the page being read

    private var viewJob: Job? = null

    private fun viewMoved() {
        viewJob?.cancel()
        viewJob = scope.launch {
            delay(1000)
            loaded[current?.id]?.state?.let { saveView(it) }
        }
    }

    /**
     * The view the feed opened with is stored already: one the reader never moved may only be a clamped copy of it, and
     * so is any of a page that could not be read.
     */
    private suspend fun saveView(s: PageEditorState) {
        if (!viewport.moved || s.readOnly) return
        try {
            s.saveView()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Wanki", "page ${s.page.id}: view not saved", e)
            s.viewFailed(e)
        }
    }

    // --- the quick-scroll thumb

    val scrub = FeedScrubber()

    /** The thumb at the right edge: shown while the feed scrolls and a little after, dragged with a finger. */
    inner class FeedScrubber : ScrubHandle {
        var shown by mutableStateOf(false)
        var dragging by mutableStateOf(false)
            private set
        private var grab by mutableFloatStateOf(0f)
        private var from: String? = null
        /** A drag moved from page to page (ids): the screen offers the way back. */
        var onJump: (from: String) -> Unit = {}

        val pad = with(density) { 8.dp.toPx() }
        val thumb = with(density) { 56.dp.toPx() }
        private val reach = with(density) { 36.dp.toPx() }
        private val length: Float get() = viewport.screenH - 2 * pad
        /** Screen y of the thumb. */
        val top: Float get() = pad + FeedScrub.thumbTop(viewport.fraction, length, thumb)

        override fun down(x: Float, y: Float): Boolean {
            if (!shown || pages.size < 2 || x < viewport.screenW - reach || y < top || y > top + thumb) return false
            motion?.cancel()
            grab = y - top
            from = current?.id
            dragging = true
            return true
        }

        override fun move(y: Float) = viewport.scrollToFraction(FeedScrub.fraction(y - grab - pad, length, thumb))

        override fun up() {
            dragging = false
            viewMoved()
            from?.let { if (it != current?.id) onJump(it) }
            from = null
        }
    }

    internal companion object {
        /** Between the sheets. */
        val GAP = 16.dp
        /** How far a finger pulls past the end for a new page. */
        val PULL = 120.dp
        private const val SCRUB_LOAD_MS = 120L
    }
}

/** Where a page's corner is on screen. */
internal fun PageEditorState.corner(): Offset = Offset(viewport.offsetX, viewport.offsetY)
