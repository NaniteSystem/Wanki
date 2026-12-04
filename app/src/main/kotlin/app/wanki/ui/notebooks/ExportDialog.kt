package app.wanki.ui.notebooks

import android.content.ActivityNotFoundException
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.wanki.data.NotebookEntity
import app.wanki.data.PageEntity
import app.wanki.export.ExportFormat
import app.wanki.export.ExportLayers
import app.wanki.export.ExportPages
import app.wanki.export.ExportRange
import app.wanki.export.PageRef
import app.wanki.export.PdfExporter
import app.wanki.export.PdfPrint
import app.wanki.ui.common.renderPage
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import app.wanki.graph
import app.wanki.ui.common.AppDialog
import app.wanki.ui.common.rememberUiScope
import app.wanki.ui.common.ui
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * «Экспорт»: which pages ([ExportRange]: this page, page numbers of the entry, the entry, its section, the notebook), the
 * format (PDF flat or with the outline and bookmarks, PNG, JPEG) and what is drawn ([ExportLayers]); then «Отправить»
 * (the share sheet) or «Печать» (the system print dialog, always a PDF). «Готовлю…» while the files are written off
 * main; [beforeExport] stores unsaved ink first. A failure stays in the dialog. [allPages] null: a diary day, one page
 * and nothing to choose but the format.
 */
@Composable
fun ExportDialog(
    notebook: NotebookEntity,
    page: PageEntity,
    allPages: (suspend () -> List<PageEntity>)?,
    /** «Вся запись»: the pages of the page's entry. */
    entryPages: (suspend () -> List<PageEntity>)? = null,
    /** Pages picked in the page grid: «Выбранные страницы» starts with them. */
    selected: Set<String> = emptySet(),
    beforeExport: suspend () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val graph = context.graph
    val scope = rememberUiScope()
    val exporter = remember { PdfExporter(context.applicationContext, graph.repository, graph.media) }
    var job by remember { mutableStateOf<Job?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var range by remember { mutableStateOf(if (selected.size > 1) ExportRange.SELECTED else ExportRange.PAGE) }
    var format by remember { mutableStateOf(ExportFormat.PDF_OUTLINE) }
    var layers by remember { mutableStateOf(ExportLayers.ALL) }
    // the entry's pages, for numbering «Выбранные страницы»
    val numbered by produceState<List<PageEntity>?>(null, page.id) { value = (entryPages ?: allPages)?.invoke() }
    var numbers by remember(numbered) {
        mutableStateOf(numbered?.let { list -> ExportPages.formatRanges(list.indices.filter { list[it].id in selected }.ifEmpty { listOf(list.indexOfFirst { it.id == page.id }.coerceAtLeast(0)) }) }.orEmpty())
    }
    val picked = numbered?.let { ExportPages.parseRanges(numbers, it.size) }
    val ranges = buildList {
        add(ExportRange.PAGE)
        if (numbered != null && numbered!!.size > 1) add(ExportRange.SELECTED)
        if (entryPages != null) add(ExportRange.ENTRY)
        if (allPages != null && page.entryId != null) add(ExportRange.SECTION)
        if (allPages != null) add(ExportRange.NOTEBOOK)
    }

    /** The pages of [range] in reading order. */
    suspend fun pages(): List<PageEntity> {
        if (range == ExportRange.PAGE) return listOf(page)
        if (range == ExportRange.SELECTED) {
            val list = numbered.orEmpty()
            return picked.orEmpty().mapNotNull { list.getOrNull(it) }.ifEmpty { listOf(page) }
        }
        if (range == ExportRange.ENTRY && entryPages != null) return entryPages()
        val all = allPages?.invoke() ?: return listOf(page)
        val sectionOf = all.mapNotNull { it.entryId }.distinct().associateWith { graph.repository.entry(it)?.sectionId }
        fun ref(p: PageEntity) = PageRef(p.id, p.entryId, p.entryId?.let { sectionOf[it] })
        val byId = all.associateBy { it.id }
        return ExportPages.pick(range, ref(page), all.map(::ref)).mapNotNull { byId[it.id] }.ifEmpty { listOf(page) }
    }

    fun start(print: Boolean) {
        failed = null
        val activity = context
        // lazy: the slot is set before the work can end
        val j = scope.launch(start = CoroutineStart.LAZY) {
            try {
                beforeExport()
                val list = pages()
                val pdf = print || format.isPdf
                val files = if (pdf) listOf(exporter.export(notebook, list, layers, withOutline = format == ExportFormat.PDF_OUTLINE && !print))
                else exporter.exportPictures(notebook, list, format, layers) { p, size, l, side ->
                    renderPage(graph, p, size, longSide = side, pictureSide = side, layers = l).asAndroidBitmap()
                }
                ui {
                    try {
                        if (print) PdfPrint.print(activity, files.single(), files.single().nameWithoutExtension)
                        else context.startActivity(exporter.share(files, if (pdf) ExportFormat.PDF.mime else format.mime))
                    } catch (e: ActivityNotFoundException) {
                        Log.e("Wanki", "no app to share the export", e)
                        failed = "Нет приложения, чтобы отправить файл"
                        return@ui
                    } catch (e: RuntimeException) {
                        // a print service that is not there
                        Log.e("Wanki", "export not handed over", e)
                        failed = if (print) "Не удалось открыть печать" else "Не удалось отправить файл"
                        return@ui
                    }
                    onDismiss()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // OutOfMemoryError included: a huge notebook must not take the app down
                Log.e("Wanki", "notebook ${notebook.id}: export not made", e)
                ui { failed = if (format.isPdf || print) "Не удалось сделать PDF" else "Не удалось сохранить картинки" }
            } finally {
                job = null // the scope runs on main
            }
        }
        job = j
        j.start()
    }

    val running = job != null
    AppDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text("Экспорт") },
        text = {
            if (running) Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("export-progress"),
            ) {
                CircularProgressIndicator(Modifier.size(32.dp))
                Text(if (format.isPdf) "Готовлю PDF…" else "Готовлю картинки…")
            } else Column(Modifier.verticalScroll(rememberScrollState())) {
                failed?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 4.dp).testTag("export-error"))
                }
                if (ranges.size > 1) {
                    Label("Страницы")
                    for (r in ranges) Choice(r.title, range == r, "export-" + RANGE_TAGS.getValue(r)) { range = r }
                    if (range == ExportRange.SELECTED) OutlinedTextField(
                        numbers, { numbers = it },
                        label = { Text("Номера страниц записи") },
                        placeholder = { Text("1-3, 5") },
                        isError = picked == null,
                        supportingText = { Text(if (picked == null) "Например: 1-3, 5 (всего ${numbered?.size ?: 0})" else "Выбрано: ${picked.size}") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth().testTag("export-numbers"),
                    )
                }
                Label("Формат")
                for (f in ExportFormat.entries) Choice(f.title, format == f, "export-format-" + f.name.lowercase()) { format = f }
                Label("На страницах")
                Toggle("С фоном и шаблоном", layers.background, !layers.onlyMarks, "export-background") { layers = layers.copy(background = it) }
                Toggle("С текстами", layers.texts, !layers.onlyMarks, "export-texts") { layers = layers.copy(texts = it) }
                Toggle("С картинками", layers.pictures, !layers.onlyMarks, "export-pictures") { layers = layers.copy(pictures = it) }
                Toggle("Только пометки", layers.onlyMarks, true, "export-only-marks") { layers = layers.copy(onlyMarks = it) }
            }
        },
        confirmButton = {
            if (running) TextButton(onClick = { job?.cancel() }, modifier = Modifier.testTag("export-cancel")) { Text("Отмена") }
            else Row {
                TextButton(onClick = { start(print = true) }, enabled = range != ExportRange.SELECTED || picked != null, modifier = Modifier.testTag("export-print")) {
                    Text("Печать")
                }
                TextButton(onClick = { start(print = false) }, enabled = range != ExportRange.SELECTED || picked != null, modifier = Modifier.testTag("export-send")) {
                    Text("Отправить")
                }
            }
        },
        dismissButton = if (running) null else ({
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("export-close")) { Text("Закрыть") }
        }),
    )
}

private val RANGE_TAGS = mapOf(
    ExportRange.PAGE to "page", ExportRange.SELECTED to "selected", ExportRange.ENTRY to "entry",
    ExportRange.SECTION to "section", ExportRange.NOTEBOOK to "all",
)

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

@Composable
private fun Choice(text: String, chosen: Boolean, tag: String, onPick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(chosen, role = Role.RadioButton, onClick = onPick).testTag(tag),
    ) {
        RadioButton(chosen, onClick = null)
        Text(text, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun Toggle(text: String, on: Boolean, enabled: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(on && enabled, enabled = enabled, role = Role.Switch, onValueChange = onChange).testTag(tag),
    ) {
        Text(text, modifier = Modifier.weight(1f), color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        Switch(on && enabled, onCheckedChange = null, enabled = enabled)
    }
}

/** A dialog with a spinner and [text] while work runs that cannot be interrupted (an import). */
@Composable
internal fun ProgressDialog(text: String, tag: String) {
    AppDialog(
        onDismissRequest = {},
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag(tag),
            ) {
                CircularProgressIndicator(Modifier.size(32.dp))
                Text(text)
            }
        },
        confirmButton = {},
    )
}
