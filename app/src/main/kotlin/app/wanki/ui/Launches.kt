package app.wanki.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import android.util.Log
import app.wanki.data.EntryEntity
import app.wanki.data.LessonSchedule
import app.wanki.data.PageEntity
import app.wanki.data.Repository
import app.wanki.graph
import app.wanki.launch.Launch
import app.wanki.launch.LaunchRequest
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.filterNotNull

/**
 * Carries out what the app was started for ([Launch.pending]): a quick note or a lesson opens its new entry's page over the
 * notebooks' tab (back leads to the notebook, at the entry's section), a page opens as it is.
 */
@Composable
internal fun CarryOutLaunches(nav: Navigator, snackbar: SnackbarHostState) {
    val repository = LocalContext.current.graph.repository
    // keyed on nothing: taking the request empties [Launch.pending], which must not cancel the work it started
    LaunchedEffect(Unit) {
        Launch.pending.filterNotNull().collect {
            val r = Launch.take() ?: return@collect
            try {
                carryOut(r, repository, nav, snackbar)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Wanki", "launch request failed: $r", e)
                snackbar.showSnackbar(
                    when (r) {
                        LaunchRequest.QuickNote -> "Не удалось создать заметку"
                        is LaunchRequest.StartLesson -> "Не удалось начать пару"
                        is LaunchRequest.OpenPage -> "Страница не найдена"
                    } + ": ${e.message ?: e.javaClass.simpleName}",
                )
            }
        }
    }
}

private suspend fun carryOut(r: LaunchRequest, repository: Repository, nav: Navigator, snackbar: SnackbarHostState) {
    when (r) {
        LaunchRequest.QuickNote -> repository.quickNote().let { (e, p) -> openNew(nav, e, p) }
        is LaunchRequest.StartLesson -> {
            val schedules = repository.schedules().associate { it.id to LessonSchedule.decode(it.schedule) }
            val target = LaunchRequest.lessonTarget(r, LessonSchedule.current(schedules, LocalDateTime.now()))
            if (target == null) {
                nav.switchTab(Route.Notebooks)
                snackbar.showSnackbar("Сейчас нет пары по расписанию — выберите предмет и нажмите «Начать пару»")
                return
            }
            // a notification posted before the subject went to the trash
            if (repository.notebook(target.first)?.deleted != false) error("предмет удалён")
            repository.startLesson(target.first, target.second).let { (e, p) -> openNew(nav, e, p) }
        }
        is LaunchRequest.OpenPage -> {
            nav.switchTab(Route.Notebooks)
            nav.open(Route.NotebookHome(r.notebookId))
            nav.open(Route.Notebook(r.notebookId, r.pageId))
        }
    }
}

private fun openNew(nav: Navigator, entry: EntryEntity, page: PageEntity) {
    nav.switchTab(Route.Notebooks)
    nav.open(Route.NotebookHome(page.notebookId, entry.sectionId))
    nav.open(Route.Notebook(page.notebookId, page.id))
}
