package app.wanki.ui.notebooks

import android.util.Log
import app.wanki.AppGraph
import app.wanki.data.NotebookEntity
import app.wanki.data.PageEntity
import app.wanki.data.PageObjectEntity
import app.wanki.data.PageObjectKind
import app.wanki.data.PageSize
import app.wanki.data.newId
import app.wanki.input.RichText
import app.wanki.input.RichTextCodec
import app.wanki.input.TextFlow
import app.wanki.input.richBlockHeight
import app.wanki.input.richLayout
import app.wanki.ui.common.PageGeometry
import app.wanki.ui.common.Undo
import app.wanki.ui.common.ui
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * «Печатать страницу»: [tail], the text that did not fit in the column of [from], goes first into the column of [next] (a new
 * page after [from] when there is none). An open editor of that page takes it (and passes on what does not fit there in turn);
 * a page not on screen is written in the database, and what does not fit on it goes on to the page after it. Each page
 * changes as one step of its own (the editor's undo, where it is open).
 */
internal fun flowText(graph: AppGraph, undo: Undo, from: PageEntity, notebook: NotebookEntity, next: PageEntity?, tail: RichText, size: Float, color: Int) {
    val entryId = from.entryId ?: return
    graph.appScope.launch {
        try {
            var target = next
            var after = from
            var rest: RichText? = tail
            while (rest != null) {
                val page = target ?: graph.repository.insertPage(entryId, after.pageIndex + 1, newId(), after.template, after.landscape)
                val editor = PageWrites.editorOrIdle(page.id) { PageEditorState.awaitEditor(page.id) }
                if (editor != null) {
                    val text = rest
                    ui { editor.receiveFlow(text, size, color) }
                    break
                }
                val text = rest
                rest = PageWrites.around(page.id) { flowIntoStored(graph, page, notebook, text, size, color) }
                after = page
                target = graph.repository.entryPages(entryId).firstOrNull { it.pageIndex == page.pageIndex + 1 }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Wanki", "page ${from.id}: text not carried on", e)
            ui { undo.say("Не удалось перенести текст на следующую страницу") }
        }
    }
}

/** [tail] put first into the stored column of [page] (a new one at the top when it has none); returns what does not fit there. */
private suspend fun flowIntoStored(graph: AppGraph, page: PageEntity, notebook: NotebookEntity, tail: RichText, size: Float, color: Int): RichText? {
    val objects = graph.repository.pageObjects(page.id)
    return withContext(Dispatchers.Default) {
        val pageSize = runCatching { PageSize.valueOf(notebook.pageSize) }.getOrDefault(PageSize.A4)
        val sheet = TextFlow.column(PageGeometry.bounds(page.landscape, pageSize))
        val old = objects.firstOrNull { it.kind == PageObjectKind.TEXT.name && it.rich != null && RichTextCodec.decode(it.text, it.rich).column }
        val text = TextFlow.prepend(tail, old?.let { RichTextCodec.decode(it.text, it.rich) })
        val x = old?.x ?: sheet.left
        val y = old?.y ?: sheet.top
        val w = old?.w ?: sheet.width
        val ts = old?.textSize ?: size
        val ink = old?.color ?: color
        val layout = richLayout(text, w, ts, ink)
        val cut = if (pageSize == PageSize.ENDLESS) null
        else TextFlow.cut((0 until layout.lineCount).map(layout::getLineStart), (0 until layout.lineCount).map { layout.getLineBottom(it).toFloat() }, sheet.bottom - y)
        val (head, rest) = if (cut != null) TextFlow.split(text, cut) else text to null
        val now = System.currentTimeMillis()
        val placed = (old ?: PageObjectEntity(
            pageId = page.id, kind = PageObjectKind.TEXT.name, x = x, y = y, w = w, h = ts, z = (objects.maxOfOrNull { it.z } ?: -1) + 1,
            color = ink, textSize = ts, updatedAt = now,
        )).copy(text = head.text, rich = RichTextCodec.encode(head.copy(column = true)), h = richBlockHeight(head, w, ts), updatedAt = now)
        withContext(Dispatchers.IO) { graph.repository.savePageObjects(page, objects.filter { it.id != placed.id } + placed) }
        rest
    }
}
