package app.wanki.ui.notebooks

import android.util.Log
import app.wanki.AppGraph
import app.wanki.data.MovedInk
import app.wanki.data.NotebookEntity
import app.wanki.data.PageEntity
import app.wanki.data.PageSize
import app.wanki.data.PageTemplate
import app.wanki.data.newId
import app.wanki.ink.InkAffine
import app.wanki.ink.InkRect
import app.wanki.ink.InsertSpace
import app.wanki.input.InkLayer
import app.wanki.input.SpaceHost
import app.wanki.input.toEntity
import app.wanki.input.toModelOrNull
import app.wanki.ui.common.PageGeometry
import app.wanki.ui.common.PageRows
import app.wanki.ui.common.Undo
import app.wanki.ui.common.ui
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** «Вставить место» on an open page. Main thread. */
internal class PageSpace(private val state: PageEditorState) : SpaceHost {
    private val layer get() = state.layer
    /** The page ends, and the next one takes what no longer fits. */
    private val carries get() = !state.infinite && !state.endless && state.ui.carry != null

    override fun begin(y: Float) {
        if (!state.writable) return
        layer.settle()
        val free = state.infinite || state.endless
        val b = if (state.infinite) state.viewport.visibleWorld() else state.bounds
        layer.beginSpace(y, b.left, b.right, top = if (state.infinite) null else 0f, bottom = if (free || carries) null else b.bottom)
    }

    override fun move(dy: Float) = layer.moveSpace(dy)

    override fun cancel() {
        layer.cancelTransform()
        layer.space = null
    }

    override fun end() {
        val carry = state.ui.carry
        val dy = layer.space?.dy ?: 0f
        val before = layer.strokes.toList()
        // no save may store the page without what goes on until the next page has it
        state.saveHolds++
        var held = true
        try {
            val done = layer.endSpace(if (carries) state.bounds.bottom else null) ?: return
            state.linesMoved(before, done.moved, dy)
            if (done.overflows && carry != null) {
                held = false // carried over from here on
                carry(state, done)
            }
        } finally {
            if (held) state.saveHolds--
        }
    }
}

/** Kept free above what comes from the page before (world units). */
private const val TOP = 60f

/**
 * What «Вставить место» pushed off the page of [state] ([spaced], gone from its layer; its saves are held) goes to the top of
 * [next], whose things make room for it; when they cannot, or there is no next page, to a new page after it. Both pages are
 * stored in one transaction. «Отменить» (the canvas' own or the snackbar's) puts both pages back as they were.
 */
internal fun carryOver(graph: AppGraph, undo: Undo, state: PageEditorState, notebook: NotebookEntity, next: PageEntity?, spaced: InkLayer.Spaced) {
    val layer = state.layer
    val from = state.page
    val take = layer.undoTop ?: run { state.saveHolds--; return }
    val block = (spaced.strokes.mapNotNull { it.bounds() } + spaced.objects.map { it.bounds() }).reduce(InkRect::union)
    val encodeRest = layer.snapshotEncoder()
    val restObjects = state.objectEntities()
    val freshId = newId()
    // the next page may be on screen too: its editor gets what comes below, and until then no save of its older copy may start
    val open = next?.let { PageEditorState.editorOf(it.id) }
    open?.let { it.saveHolds++ }
    val openBox = open?.layer?.let(::contentBox)
    val carried = Carried(state, take)
    val job = PageWrites.launchWrite(graph.appScope, from.id, next?.id ?: freshId, freshId) {
        var to: PageEntity? = null
        var moved: MovedInk? = null
        var shift = 0f
        try {
            val rest = withContext(Dispatchers.Default) { encodeRest() }
            open?.saver?.flush() // a save that was already running
            val place = next?.let { placeOn(graph, it, notebook, from, block, if (open != null) Box(openBox) else storedBox(graph, it)) }
            val page = if (place != null) next else
                graph.repository.insertPage(from.entryId ?: error("page ${from.id} has no entry"), (next?.pageIndex ?: (from.pageIndex + 1)), freshId, from.template, from.landscape)
            val at = place ?: placeOnNew(page, notebook, block)
            shift = at.shift
            val m = InkAffine.translate(0f, at.dy)
            moved = graph.repository.moveToPage(
                from, rest, page, spaced.strokes.map(m::apply), spaced.objects.map { it.transformed(m).toEntity(from.id) }, restObjects, shift,
            )
            to = page
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Wanki", "page ${from.id}: not carried over", e)
        }
        ui {
            val m = moved
            val page = to
            try {
                // not carried: back on the canvas as it was
                if (m == null && layer.undoTop === take) {
                    layer.hookUndo(take, null)
                    layer.undo()
                    layer.forgetRedo()
                }
            } finally {
                state.saveHolds--
            }
            if (open != null) {
                try {
                    if (m != null && page != null && page.id == next.id) {
                        open.layer.placeStored(m.strokes, m.objects.mapNotNull { it.toModelOrNull() }, shift, silent = true)
                        carried.put = open.layer.undoTop
                        carried.target = open
                    }
                } finally {
                    open.saveHolds--
                }
                if (open.editable || PageEditorState.openEditorOf(next.id)?.loaded != true) open.saver.request()
            }
            if (state.editable || PageEditorState.openEditorOf(from.id)?.loaded != true) state.saver.request()
            if (m == null || page == null) undo.say("Не удалось перенести на следующую страницу")
            else {
                carried.done = Triple(page, m, shift)
                undo.moved("Не поместилось — перенесено на стр. ${page.pageIndex + 1}", "Не удалось отменить: страница уже изменена") { carried.back(graph) }
            }
        }
    }
    carried.job = job
    layer.hookUndo(take) {
        graph.appScope.launch {
            try {
                carried.back(graph)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Wanki", "page ${from.id}: not put back", e)
                ui { undo.say("Не удалось отменить перенос") }
            }
        }
    }
}

private class Box(val area: InkRect?)

private fun contentBox(layer: InkLayer): InkRect? =
    (layer.strokes.mapNotNull { layer.bounds(it) } + layer.objects.map { it.bounds() }).reduceOrNull(InkRect::union)

/** What the stored page holds; null: it cannot be read. */
private suspend fun storedBox(graph: AppGraph, page: PageEntity): Box? = withContext(Dispatchers.IO) {
    val ink = graph.repository.loadInkResult(page.id) as? app.wanki.data.InkLoad.Ok ?: return@withContext null
    val objects = graph.repository.pageObjects(page.id).mapNotNull { it.toModelOrNull() }
    Box((ink.strokes.mapNotNull { it.bounds() } + objects.map { it.bounds() }).reduceOrNull(InkRect::union))
}

private fun sheetOf(page: PageEntity, notebook: NotebookEntity): InkRect =
    PageGeometry.bounds(page.landscape, runCatching { PageSize.valueOf(notebook.pageSize) }.getOrDefault(PageSize.A4))

private fun rowsOf(page: PageEntity, sheet: InkRect): PageRows =
    PageRows.of(runCatching { PageTemplate.valueOf(page.template) }.getOrDefault(PageTemplate.BLANK), sheet.width)

/** Null: not on [next] (no room, a picture or PDF page of its own, unreadable, narrower). */
private fun placeOn(graph: AppGraph, next: PageEntity, notebook: NotebookEntity, from: PageEntity, block: InkRect, has: Box?): InsertSpace.Place? {
    if (has == null || next.backgroundMedia != null) return null
    val sheet = sheetOf(next, notebook)
    if (block.right > sheet.right && sheet.right < sheetOf(from, notebook).right) return null
    // on the same paper the writing stays on its lines
    val pitch = rowsOf(next, sheet).takeIf { it.ruled && next.template == from.template }?.pitch ?: 0f
    return InsertSpace.place(block, has.area, sheet, TOP, pitch, grows = false)
}

private fun placeOnNew(page: PageEntity, notebook: NotebookEntity, block: InkRect): InsertSpace.Place {
    val sheet = sheetOf(page, notebook)
    val pitch = rowsOf(page, sheet).takeIf { it.ruled }?.pitch ?: 0f
    return InsertSpace.place(block, null, sheet, TOP, pitch, grows = false) ?: InsertSpace.Place(TOP - block.top, 0f)
}

/** What [carryOver] did, and the way back. Main thread. */
private class Carried(private val state: PageEditorState, private val take: Any) {
    lateinit var job: Job
    /** The page it went to, what went there, and how far down that page's own things were moved. */
    var done: Triple<PageEntity, MovedInk, Float>? = null
    /** The page's open editor and its undo step. */
    var target: PageEditorState? = null
    var put: Any? = null

    /** Puts both pages back; the source must still be as it was left (its step the last one), else it throws. */
    suspend fun back(graph: AppGraph) = ui {
        job.join()
        val (to, moved, shift) = done ?: return@ui
        done = null
        val layer = state.layer
        val from = state.page
        state.saver.flush()
        // the target first made sure of: nothing suspends between finding it and changing the pages' layers
        PageWrites.editorOrIdle(to.id) { PageEditorState.awaitEditor(to.id) }
        check(state.editable && layer.undoTop === take) { "page ${from.id} changed" }
        layer.hookUndo(take, null)
        check(layer.undo()) { "page ${from.id}: a gesture is open" }
        layer.forgetRedo()
        state.saver.request()
        state.saver.flush()
        // not stored on the source: the strokes stay on the next page too rather than only in memory
        state.saver.error.value?.let { throw IllegalStateException("source page not saved", it) }
        var editor = PageWrites.editorOrIdle(to.id) { PageEditorState.awaitEditor(to.id) }
        if (editor != null) {
            // the masks' cards follow them back before the target's save would detach them
            graph.repository.repointMasks(to.id, from.id, moved.masks.entries.associate { (old, new) -> new to old })
            editor = PageWrites.editorOrIdle(to.id) { PageEditorState.awaitEditor(to.id) }
        }
        when {
            editor == null -> PageWrites.around(to.id) { graph.repository.takeBackFromPage(to.id, moved.keys, moved.objectIds, from.id, moved.masks, shift) }
            editor === target && editor.layer.undoTop === put && editor.layer.undo() -> editor.layer.forgetRedo()
            else -> editor.layer.removeByKeys(moved.keys, moved.objectIds)
        }
    }
}
