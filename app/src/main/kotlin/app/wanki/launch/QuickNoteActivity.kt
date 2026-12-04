package app.wanki.launch

import android.app.KeyguardManager
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import app.wanki.R
import app.wanki.data.PageEntity
import app.wanki.data.PageTemplate
import app.wanki.graph
import app.wanki.ink.InkStroke
import app.wanki.input.InkLayer
import app.wanki.input.InkSection
import app.wanki.input.InkSurface
import app.wanki.input.Viewport
import app.wanki.ui.common.AppBar
import app.wanki.ui.common.PageGeometry
import app.wanki.ui.common.drawPage
import app.wanki.ui.theme.AppTheme
import app.wanki.ui.theme.WankiTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The note-taking role's screen (Android 14+: `CREATE_NOTE`, from the lock screen, the stylus or the quick settings tile). Unlocked
 * it hands over to the app («Быстрая заметка» in [app.wanki.MainActivity]). Over the lock screen it shows one blank page and nothing
 * else of the library: what is written goes to a new entry of «Быстрые заметки» (made with the first stroke, so a page opened and
 * closed leaves nothing), «Открыть в Wanki» asks to unlock and opens it there.
 */
class QuickNoteActivity : ComponentActivity() {
    private val saver = LockedNote()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) {
            startActivity(Launch.quickNote(this))
            finish()
            return
        }
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        enableEdgeToEdge()
        // a stylus started the note (its button, the lock screen's stylus shortcut): only the pen writes, unless fingers may
        val stylus = intent.getBooleanExtra(EXTRA_USE_STYLUS_MODE, false)
        val settings = graph.settings
        val prefs = settings.pageInput.let { if (stylus) it else it.copy(fingerWrites = true) }
        val tool = settings.tool(InkSection.NOTEBOOK)
        setContent {
            WankiTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                        val layer = remember { InkLayer() }
                        val viewport = remember { Viewport(minScale = 0.3f, maxScale = 6f, bounds = PageGeometry.BOUNDS) }
                        LockedNoteBar(
                            onUndo = { if (layer.undo()) save(layer) },
                            onRedo = { if (layer.redo()) save(layer) },
                            onOpen = { save(layer); openInApp() },
                            onDone = { save(layer); finish() },
                        )
                        val paint = AppTheme.tokens.page
                        InkSurface(
                            layer = layer, tool = tool, viewport = viewport, prefs = prefs, gestures = true,
                            eraser = settings.eraser(InkSection.NOTEBOOK),
                            onStrokeFinished = { save(layer) },
                            background = { drawPage(PageTemplate.LINED, visible = viewport.visibleWorld(), paint = paint) },
                            modifier = Modifier.weight(1f).fillMaxWidth().testTag("quick-note-canvas"),
                        )
                    }
                }
            }
        }
    }

    private fun save(layer: InkLayer) {
        val strokes = layer.strokes.toList()
        // the app's scope: the note is kept when the screen goes off right after the stroke
        graph.appScope.launch { saver.save(this@QuickNoteActivity, strokes) }
    }

    private fun openInApp() {
        lifecycleScope.launch {
            val page = saver.page()
            getSystemService(KeyguardManager::class.java).requestDismissKeyguard(
                this@QuickNoteActivity,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        startActivity(if (page != null) Launch.openPage(this@QuickNoteActivity, page.notebookId, page.id) else Launch.quickNote(this@QuickNoteActivity))
                        finish()
                    }
                },
            )
        }
    }

    /** The page written to over the lock screen: made with the first stroke, then saved after each one, in order. */
    private class LockedNote {
        private val lock = Mutex()
        private var page: PageEntity? = null

        suspend fun page(): PageEntity? = lock.withLock { page }

        suspend fun save(activity: ComponentActivity, strokes: List<InkStroke>) = lock.withLock {
            val repository = activity.applicationContext.graph.repository
            try {
                val p = page ?: if (strokes.isEmpty()) return@withLock else repository.quickNote().second.also { page = it }
                repository.saveInk(p, strokes)
            } catch (e: Exception) {
                Log.e("Wanki", "quick note not saved", e)
                activity.runOnUiThread { Toast.makeText(activity, "Заметка не сохранена: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private companion object {
        /** `Intent.EXTRA_USE_STYLUS_MODE` (API 34). */
        const val EXTRA_USE_STYLUS_MODE = "android.intent.extra.USE_STYLUS_MODE"
    }
}

@Composable
private fun LockedNoteBar(onUndo: () -> Unit, onRedo: () -> Unit, onOpen: () -> Unit, onDone: () -> Unit) {
    AppBar(Modifier.fillMaxWidth().padding(8.dp)) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Быстрая заметка", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onUndo) { Icon(painterResource(R.drawable.ic_undo), contentDescription = "Отменить") }
            IconButton(onClick = onRedo) { Icon(painterResource(R.drawable.ic_redo), contentDescription = "Повторить") }
            TextButton(onClick = onOpen, modifier = Modifier.testTag("quick-note-open")) { Text("Открыть в Wanki") }
            TextButton(onClick = onDone, modifier = Modifier.testTag("quick-note-done")) { Text("Готово") }
        }
    }
}
