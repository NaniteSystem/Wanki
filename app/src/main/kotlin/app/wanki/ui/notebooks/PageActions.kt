package app.wanki.ui.notebooks

import android.util.Log
import app.wanki.AppGraph
import app.wanki.data.EndlessPagesException
import app.wanki.data.EntryChoice
import app.wanki.data.PageEntity
import app.wanki.data.PageTemplate
import app.wanki.data.PageUndo
import app.wanki.data.RussianCount
import app.wanki.data.WidePagesException
import app.wanki.ui.common.Undo
import app.wanki.ui.common.ui
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * What the page grid and the side panel do with pages, each with «Отменить» in the shell snackbar. They run in the app's
 * scope: leaving the screen does not stop them. Pages open in an editor are stored first; a page whose ink is rewritten
 * ([turn]) gets a new editor.
 */
class PageActions(private val graph: AppGraph, private val undo: Undo) {
    private val pages get() = graph.repository.notebookPages

    fun insert(entryId: String, at: Int, onDone: () -> Unit = {}) =
        run("Не удалось вставить страницу", "Страница добавлена", onDone = onDone) { pages.insert(entryId, at) }

    fun duplicate(ids: Set<String>) =
        run("Не удалось дублировать страницу", "Дублировано: ${RussianCount.pages(ids.size)}", ids) { pages.duplicate(ids) }

    fun trash(ids: Set<String>) = run("Не удалось удалить", if (ids.size == 1) "Удалено" else "Удалено: ${RussianCount.pages(ids.size)}", ids) { pages.trash(ids) }

    fun turn(ids: Set<String>) = run("Не удалось повернуть страницу", "Повёрнуто: ${RussianCount.pages(ids.size)}", ids, rewrites = true) { pages.turn(ids, 1) }

    fun setTemplate(ids: Set<String>, template: PageTemplate) =
        run("Не удалось сменить бумагу", "Бумага изменена: ${RussianCount.pages(ids.size)}") { pages.setTemplate(ids, template) }

    fun move(ids: Set<String>, to: EntryChoice) =
        run("Не удалось перенести страницы", "Перенесено в «${to.title}»: ${RussianCount.pages(ids.size)}", ids) { pages.move(ids, to.entryId) }

    fun copy(ids: Set<String>, to: EntryChoice) =
        run("Не удалось скопировать страницы", "Скопировано в «${to.title}»: ${RussianCount.pages(ids.size)}", ids) { pages.copy(ids, to.entryId) }

    /** [onFailed]: the order on screen goes back. */
    fun reorder(entryId: String, order: List<String>, onFailed: () -> Unit) =
        run("Не удалось переместить страницу", "Порядок страниц изменён", onFailed = onFailed) { pages.reorder(entryId, order) }

    private fun run(
        failure: String, message: String, ids: Collection<String> = emptyList(), rewrites: Boolean = false,
        onDone: () -> Unit = {}, onFailed: () -> Unit = {}, work: suspend () -> PageUndo,
    ) {
        graph.appScope.launch {
            try {
                val taken = if (rewrites) rewritePages(ids, work) else { storePages(ids); work() }
                ui { onDone() }
                undo.moved(message, "Не удалось отменить") { takeBack(taken) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Wanki", failure, e)
                ui {
                    onFailed()
                    undo.say(
                        when (e) {
                            is EndlessPagesException -> "Бесконечные страницы можно перенести только в тетрадь с бесконечными страницами"
                            is WidePagesException -> "Альбомные страницы нельзя перенести в тетрадь с бесконечными страницами"
                            else -> failure
                        },
                    )
                }
            }
        }
    }

    /** Stores what the open editors of these pages hold (before an export). Throws when that fails. */
    suspend fun store(ids: Collection<String>) = storePages(ids)

    /**
     * «Добавить поле»: sets the page's margins (world units) with «Отменить»; its editor stores everything and is made
     * again with the new sheet.
     */
    fun setMargins(page: PageEntity, right: Float, bottom: Float) {
        val oldRight = page.marginRight
        val oldBottom = page.marginBottom
        graph.appScope.launch {
            try {
                rewritePages(listOf(page.id)) { graph.repository.setMargins(page.id, right, bottom) }
                val message = if (right <= 0f && bottom <= 0f) "Поля убраны" else "Поле добавлено"
                undo.moved(message, "Не удалось отменить") { rewritePages(listOf(page.id)) { graph.repository.setMargins(page.id, oldRight, oldBottom) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Wanki", "page ${page.id}: margins not set", e)
                ui { undo.say("Не удалось изменить поля") }
            }
        }
    }

    private suspend fun takeBack(u: PageUndo) {
        // what was written on a new page meanwhile counts
        storePages(u.created.keys)
        if (u.turned.isEmpty()) pages.undo(u) else rewritePages(u.turned) { pages.undo(u) }
    }

    /** Stores what the open editors of these pages hold and waits for the last saves of closed ones. Throws when that fails. */
    private suspend fun storePages(ids: Collection<String>) = ui {
        for (id in ids) {
            PageEditorState.openEditorOf(id)?.let { e ->
                e.saver.request()
                e.saver.flush()
                e.saver.error.value?.let { throw IllegalStateException("page $id not saved", it) }
            }
            PageWrites.awaitIdle(id)
        }
    }

    /**
     * Runs [work], which rewrites the stored ink of these pages: their editors store everything and stop first, and are
     * made again after it; an editor still reading its page reads it after the write.
     */
    private suspend fun <T> rewritePages(ids: Collection<String>, work: suspend () -> T): T = ui {
        val retired = ArrayList<PageEditorState>()
        try {
            for (id in ids) {
                PageEditorState.awaitLoaded(id)?.let { it.retire(); retired += it }
                PageWrites.awaitIdle(id)
            }
            PageWrites.around(*ids.toTypedArray()) { work() }
        } finally {
            for (e in retired) {
                // an editor that has closed meanwhile is gone with its screen
                val id = e.page.id
                if (PageEditorState.openEditorOf(id) === e) graph.repository.page(id)?.let(e.onReopen) ?: e.unretire()
            }
        }
    }
}
