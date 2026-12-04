package app.wanki.ui

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import app.wanki.MainActivity
import app.wanki.data.PageTemplate
import app.wanki.data.SubjectColor
import app.wanki.graph
import app.wanki.ink.InkBrush
import app.wanki.ink.InkPoint
import app.wanki.ink.InkStroke
import app.wanki.ink.InkTool
import app.wanki.launch.Launch
import app.wanki.ui.theme.AppStyle
import app.wanki.ui.theme.DarkPaper
import app.wanki.ui.theme.ThemeMode
import app.wanki.ui.theme.relativeLuminance
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * The core screens (shelf, notebook, feed, side panel, floating toolbar, settings) in each of the four styles, light and dark: screenshots
 * for review (`screens/style-*`), and the paper in the dark theme is light or inverted as chosen.
 */
@OptIn(ExperimentalTestApi::class)
class StyleMatrixTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val settings get() = rule.activity.graph.settings
    private val repo get() = rule.activity.graph.repository
    private var kept: Triple<String, String, String>? = null

    private val shotsDir: File by lazy {
        File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "screens").apply { mkdirs() }
    }

    @After
    fun restoreLook() {
        kept?.let { (style, theme, paper) -> rule.runOnUiThread { settings.style = style; settings.theme = theme; settings.darkPaper = paper } }
    }

    private fun look(style: AppStyle, dark: Boolean, paper: DarkPaper = DarkPaper.LIGHT) {
        rule.runOnUiThread {
            settings.style = style.name
            settings.theme = if (dark) ThemeMode.DARK.key else ThemeMode.LIGHT.key
            settings.darkPaper = paper.name
        }
        rule.waitForIdle()
        Thread.sleep(300) // tiles of the page are drawn again off the main thread
        rule.waitForIdle()
    }

    private fun capture(): Bitmap? = (1..3).firstNotNullOfOrNull {
        runCatching { rule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap() }.onFailure { rule.waitForIdle() }.getOrNull()
    }

    private fun shot(name: String): Bitmap? {
        val bmp = capture() ?: return null.also { Log.w("WankiStyles", "screenshot $name failed") }
        File(shotsDir, "style-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    /** Every style in both modes on the screen shown now. */
    private fun everyLook(screen: String) {
        for (s in AppStyle.entries) for (dark in listOf(false, true)) {
            look(s, dark)
            shot("$screen-${s.name.lowercase()}-${if (dark) "dark" else "light"}")
        }
    }

    private fun click(tag: String) {
        rule.waitUntilAtLeastOneExists(hasTestTag(tag), 10_000)
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    /** The median lightness of a few points across the middle of the page canvas (off the ink, which is near the top). */
    private fun paperLightness(bmp: Bitmap): Double {
        val r = rule.onNodeWithTag("page-canvas").fetchSemanticsNode().boundsInRoot
        val y = (r.top + r.height * 0.6f).toInt().coerceIn(0, bmp.height - 1)
        val values = (1..9).map { i ->
            val x = (r.left + r.width * i / 10f).toInt().coerceIn(0, bmp.width - 1)
            relativeLuminance(Color(bmp.getPixel(x, y)))
        }.sorted()
        return values[values.size / 2]
    }

    @Test
    fun coreScreensInEveryStyleAndMode() {
        kept = Triple(settings.style, settings.theme, settings.darkPaper)
        val nb = runBlocking {
            repo.createNotebook("Стили ${System.nanoTime() % 100000}", PageTemplate.BLANK, "ru").also { repo.addPage(it) }
        }
        val (first, _) = runBlocking { repo.pages(nb.id).sortedBy { it.pageIndex } }
        runBlocking {
            repo.saveInk(first, listOf(InkStroke((0..20).map { InkPoint(100f + it * 30, 200f, it * 8L, 0.5f) }, InkTool.STYLUS, InkBrush(size = 4f))))
            repo.notebookPages.setBookmark(first.id, "Начало", SubjectColor.GREEN)
            repo.notebookPages.addOutlineItem(first.id, "Введение", 1, null)
        }

        rule.waitUntilAtLeastOneExists(hasTestTag("tab-Тетради"), 15_000)
        click("tab-Тетради")
        rule.waitUntilAtLeastOneExists(hasTestTag("notebook-${nb.id}"), 10_000)
        everyLook("shelf")

        click("notebook-${nb.id}")
        rule.waitUntilAtLeastOneExists(hasTestTag("entries"), 10_000)
        everyLook("notebook")

        rule.runOnUiThread { Launch.post(Launch.openPage(rule.activity, nb.id, first.id)) }
        rule.waitUntilAtLeastOneExists(hasTestTag("page-canvas"), 15_000)
        everyLook("feed")

        // «Бумага в тёмной теме»: light paper stays light, inverted paper goes dark (in every style)
        for (s in AppStyle.entries) {
            look(s, dark = true, paper = DarkPaper.LIGHT)
            val light = capture()?.let(::paperLightness)
            look(s, dark = true, paper = DarkPaper.INVERTED)
            val inverted = shot("feed-${s.name.lowercase()}-dark-inverted")?.let(::paperLightness)
            if (light != null) assertTrue("$s light paper $light", light > 0.6)
            if (inverted != null) assertTrue("$s inverted paper $inverted", inverted < 0.1)
        }
        look(AppStyle.DEFAULT, dark = false)

        // the floating toolbar's pen popup, and the side panel
        click("tool-PEN")
        click("tool-PEN")
        rule.waitUntilAtLeastOneExists(hasTestTag("tool-options"), 5_000)
        everyLook("toolbar")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        if (rule.onAllNodes(hasTestTag("page-canvas")).fetchSemanticsNodes().isEmpty()) {
            rule.runOnUiThread { Launch.post(Launch.openPage(rule.activity, nb.id, first.id)) }
            rule.waitUntilAtLeastOneExists(hasTestTag("page-canvas"), 15_000)
        }
        click("side-panel-button")
        click("panel-tab-OUTLINE")
        everyLook("panel")

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        click("tab-Настройки")
        rule.waitUntilAtLeastOneExists(hasTestTag("dark-paper-INVERTED"), 10_000)
        rule.onNodeWithTag("dark-paper-INVERTED").performScrollTo()
        everyLook("settings")
    }
}
