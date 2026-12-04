package app.wanki.ui.notebooks

import app.wanki.AppGraph
import app.wanki.ink.InkStroke
import app.wanki.input.EraserTarget
import app.wanki.input.PageObject
import app.wanki.input.toEntity
import app.wanki.ui.common.Undo
import app.wanki.ui.common.ui
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** «Очистить страницу»: everything on [state]'s page, or what the eraser takes ([target]), with «Отменить». Main thread. */
internal fun clearPage(graph: AppGraph, undo: Undo, scope: CoroutineScope, state: PageEditorState, target: EraserTarget?) {
    val strokesBefore = state.layer.strokes.toList()
    val objectsBefore = state.layer.objects.toList()
    if (!state.clearPage(target)) {
        scope.launch { undo.say(if (target == null) "Страница и так пустая" else "Стирать нечего") }
        return
    }
    val top = state.layer.undoTop
    val strokes = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<InkStroke, Boolean>()).let { left ->
        left.addAll(state.layer.strokes)
        strokesBefore.filter { it !in left }
    }
    val kept = state.layer.objects.mapTo(HashSet()) { it.id }
    val objects = objectsBefore.filter { it.id !in kept }
    undo.moved(if (target == null) "Страница очищена" else "Стёрто", "Не удалось вернуть стёртое") { putBack(graph, state, top, strokes, objects) }
}

/** Through the page's open editor when there is one, else into the stored page; what is put back keeps its ids (cards follow tape). */
private suspend fun putBack(graph: AppGraph, state: PageEditorState, top: Any?, strokes: List<InkStroke>, objects: List<PageObject>) = ui {
    state.saver.flush()
    val page = state.page
    val editor = PageWrites.editorOrIdle(page.id) { PageEditorState.awaitEditor(page.id) }
    if (editor != null) {
        // edits since, or another editor: the strokes come back on top
        if (editor !== state || editor.layer.undoTop !== top || !editor.layer.undo()) editor.layer.addStored(strokes, objects)
        editor.saver.request()
        editor.saver.flush()
        editor.saver.error.value?.let { throw IllegalStateException("page ${page.id} not saved", it) }
    } else PageWrites.around(page.id) {
        graph.repository.appendInk(page, strokes)
        if (objects.isNotEmpty()) {
            val stored = graph.repository.pageObjects(page.id)
            val ids = stored.mapTo(HashSet()) { it.id }
            graph.repository.savePageObjects(page, stored + objects.filter { it.id !in ids }.map { it.toEntity(page.id) })
        }
    }
}
