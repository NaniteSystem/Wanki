package app.wanki.ui.notebooks

import android.content.ActivityNotFoundException
import android.util.Log
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SuggestionChip
import androidx.compose.ui.platform.LocalContext
import app.wanki.data.Cover
import app.wanki.data.CoverPattern
import app.wanki.data.NotebookLook
import app.wanki.data.PageMode
import app.wanki.data.Repository
import app.wanki.data.SubjectColor
import app.wanki.data.SubjectIcon
import app.wanki.graph
import app.wanki.media.PictureImport
import app.wanki.ui.common.rememberUiScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.wanki.data.NotebookEntity
import app.wanki.data.PageSize
import app.wanki.data.PageTemplate
import app.wanki.ui.common.AppDialog
import app.wanki.ui.common.NotebookLanguages
import app.wanki.ui.common.label

/** What [NotebookSettingsDialog] edits. */
data class NotebookForm(
    val title: String, val language: String, val template: PageTemplate, val pageSize: PageSize, val landscape: Boolean, val look: NotebookLook,
    val pageMode: PageMode = PageMode.FEED,
    val readOnly: Boolean = false,
)

/** Stores a form of an existing notebook. */
internal suspend fun Repository.saveNotebookForm(id: String, f: NotebookForm) {
    setNotebookSettings(id, f.title, f.language, f.template, f.pageSize, f.landscape)
    setNotebookLook(id, f.look)
    setPageMode(id, f.pageMode)
    setNotebookReadOnly(id, f.readOnly)
}

/**
 * Notebook settings: title, look on the shelf (colour, badge, cover), semester, recognition language, default paper,
 * page size and orientation of new pages.
 * [initial] null = create mode. Scrolls, so it fits at 360 dp and large font scales.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotebookSettingsDialog(
    initial: NotebookEntity?,
    onDismiss: () -> Unit,
    /** Semesters already in use, offered as chips. */
    terms: List<String> = emptyList(),
    onSave: (NotebookForm) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf(initial?.title ?: "") }
    var lang by rememberSaveable { mutableStateOf(initial?.language ?: "auto") }
    var template by rememberSaveable {
        mutableStateOf(initial?.let { runCatching { PageTemplate.valueOf(it.template) }.getOrNull() } ?: PageTemplate.LINED)
    }
    var size by rememberSaveable {
        mutableStateOf(initial?.let { runCatching { PageSize.valueOf(it.pageSize) }.getOrNull() } ?: PageSize.A4)
    }
    var landscape by rememberSaveable { mutableStateOf(initial?.landscape ?: false) }
    var mode by rememberSaveable { mutableStateOf(PageMode.of(initial?.pageMode ?: PageMode.FEED.name)) }
    var readOnly by rememberSaveable { mutableStateOf(initial?.readOnly ?: false) }
    var color by rememberSaveable { mutableStateOf(initial?.subjectColor ?: SubjectColor.entries.random()) }
    var icon by rememberSaveable { mutableStateOf(SubjectIcon.of(initial?.icon ?: "")) }
    var cover by rememberSaveable { mutableStateOf(initial?.cover) }
    var term by rememberSaveable { mutableStateOf(initial?.term ?: "") }
    var photoError by rememberSaveable { mutableStateOf<String?>(null) }
    val graph = LocalContext.current.graph
    val context = LocalContext.current.applicationContext
    val scope = rememberUiScope()
    val pickPhoto = rememberPhotoPicker { uri ->
        photoError = null
        scope.launch {
            try {
                cover = withContext(Dispatchers.IO) { PictureImport.prepare(context, uri, graph.media) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Wanki", "cover not imported", e)
                photoError = "Не удалось открыть фото"
            }
        }
    }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Новая тетрадь" else "Настройки тетради") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Название") }, singleLine = true, modifier = Modifier.testTag("settings-title"))
                OutlinedTextField(
                    term, { term = it }, label = { Text("Семестр или группа") }, singleLine = true, modifier = Modifier.testTag("settings-term"),
                )
                if (terms.any { it != term }) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    terms.filter { it != term }.take(6).forEach { t -> SuggestionChip({ term = t }, { Text(t) }) }
                }
                Text("Цвет", style = MaterialTheme.typography.labelLarge)
                SubjectColorPicker(color, { color = it }, "settings-color")
                Text("Значок", style = MaterialTheme.typography.labelLarge)
                SubjectIconPicker(icon, color, title, { icon = it })
                Text("Обложка", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NotebookCover(title.ifBlank { initial?.title ?: "Тетрадь" }, color, icon, Cover.of(cover), Modifier.width(110.dp).aspectRatio(3f / 4f).testTag("settings-cover"))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(cover == null, { cover = null }, { Text("Гладкая") }, modifier = Modifier.testTag("settings-cover-plain"))
                        CoverPattern.entries.forEach { p ->
                            FilterChip(cover == Cover.store(p), { cover = Cover.store(p) }, { Text(p.label()) }, modifier = Modifier.testTag("settings-cover-${p.name}"))
                        }
                        if (pickPhoto != null) FilterChip(Cover.of(cover) is Cover.Photo, {
                            try {
                                pickPhoto()
                            } catch (e: ActivityNotFoundException) {
                                photoError = "Нет приложения для выбора фото"
                            }
                        }, { Text("Своё фото…") }, modifier = Modifier.testTag("settings-cover-photo"))
                    }
                }
                photoError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Text("Бумага новых страниц", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PageTemplate.entries.forEach { t ->
                        FilterChip(template == t, { template = t }, { Text(t.label()) }, modifier = Modifier.testTag("settings-paper-${t.name}"))
                    }
                }
                Text("Размер страницы", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PageSize.entries.forEach { s ->
                        FilterChip(size == s, { size = s }, { Text(s.label()) }, modifier = Modifier.testTag("settings-size-${s.name}"))
                    }
                }
                Text("Ориентация новых страниц", style = MaterialTheme.typography.labelLarge)
                // an endless sheet is always portrait
                val turnable = size != PageSize.ENDLESS
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(!landscape || !turnable, { landscape = false }, { Text("Книжная") }, modifier = Modifier.testTag("settings-portrait"))
                    FilterChip(landscape && turnable, { landscape = true }, { Text("Альбомная") }, enabled = turnable, modifier = Modifier.testTag("settings-landscape"))
                }
                Text("Показ страниц", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PageMode.entries.forEach { m ->
                        FilterChip(mode == m, { mode = m }, { Text(m.label()) }, modifier = Modifier.testTag("settings-mode-${m.name}"))
                    }
                }
                if (initial != null) {
                    Text("Правка", style = MaterialTheme.typography.labelLarge)
                    FilterChip(readOnly, { readOnly = !readOnly }, { Text("Только чтение") }, modifier = Modifier.testTag("settings-read-only"))
                }
                Text("Язык записей (для распознавания)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NotebookLanguages.forEach { (code, name) ->
                        FilterChip(lang == code, { lang = code }, { Text(name) }, modifier = Modifier.testTag("settings-lang-$code"))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        NotebookForm(
                            title.trim().ifBlank { initial?.title ?: "Тетрадь" }, lang, template, size, landscape && size != PageSize.ENDLESS,
                            NotebookLook(color.name, icon.name, cover, term.trim()), mode, readOnly,
                        ),
                    )
                },
                modifier = Modifier.testTag("settings-save"),
            ) { Text(if (initial == null) "Создать" else "Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

internal fun PageMode.label(): String = when (this) {
    PageMode.FEED -> "Лента"
    PageMode.SINGLE -> "По одной странице"
}

private fun CoverPattern.label(): String = when (this) {
    CoverPattern.LINES -> "Линейка"
    CoverPattern.GRID -> "Клетка"
    CoverPattern.DOTS -> "Точки"
    CoverPattern.WAVES -> "Волны"
    CoverPattern.STRIPES -> "Полосы"
}
