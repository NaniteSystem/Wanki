package app.wanki.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import app.wanki.input.ColorPalette
import app.wanki.input.EraserSettings
import app.wanki.input.FavoritePen
import app.wanki.input.FavoritePens
import app.wanki.input.InkSection
import app.wanki.input.InputPrefs
import app.wanki.input.LassoSettings
import app.wanki.input.Palettes
import app.wanki.input.PenButton
import app.wanki.input.ToolSelection
import app.wanki.input.decode
import app.wanki.input.encode
import app.wanki.scoring.ScoringConfig
import app.wanki.ui.toolbar.BarConfig
import app.wanki.ui.toolbar.BarSpot
import app.wanki.ui.toolbar.QuickColors
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** User settings (SharedPreferences), observable from Compose. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var passThreshold by pref("passThreshold", 60f)
    var orderStrictness by pref("orderStrictness", 1f)
    var desiredRetention by pref("desiredRetention", 0.9f)
    /** Pause after the last stroke before a written answer is checked automatically. */
    var autoCheckDelayMs by pref("autoCheckDelayMs", 1500f)

    /** Languages tried when a notebook's language is "auto" (comma-separated codes). */
    var autoLanguages by pref("autoLanguages", "ru,en,ja")
    /** Translation target. */
    var translateTo by pref("translateTo", "ru")

    /** Read the answer aloud when it is shown. */
    var autoSpeak by pref("autoSpeak", false)
    /** "system", "light" or "dark"; "" = not chosen yet, the style decides (`ThemeMode.resolve`). */
    var theme by pref("theme", "")
    /** Name of the interface style (`AppStyle`); "" = the default one. */
    var style by pref("style", "")
    /** Pages in the dark theme: a `DarkPaper` name; "" = light paper, as in the light theme. */
    var darkPaper by pref("darkPaper", "")
    /** The notebook's side panel goes beside the page (wide screens), is open there, and the tab it shows. */
    var panelPinned by pref("panelPinned", false)
    var panelOpen by pref("panelOpen", false)
    var panelTab by pref("panelTab", "")

    // the page editor: the floating toolbar (`ui/toolbar`) and what the screen does
    /** The toolbar is on the page. */
    var barShown by pref("barShown", true)
    private var barSpotRaw by pref("barSpot", "")
    /** Where the toolbar is. */
    var barSpot: BarSpot
        get() = BarSpot.decode(barSpotRaw)
        set(v) { barSpotRaw = v.encode() }
    private var barConfigRaw by pref("barItems", "")
    /** What is on the toolbar, in order. */
    var barConfig: BarConfig
        get() = BarConfig.decode(barConfigRaw)
        set(v) { barConfigRaw = v.encode() }
    private var quickColorsRaw by pref("barColors", "")
    /** The colours on the toolbar. */
    var quickColors: List<Int>
        get() = QuickColors.decode(quickColorsRaw)
        set(v) { quickColorsRaw = QuickColors.encode(v) }
    /** A double tap of the pen's tip calls the toolbar. */
    var penDoubleTap by pref("penDoubleTap", true)
    /** The writing hand: the toolbar goes to the side it does not cover, touches where it rests are not fingers (`RestingHand`). */
    var leftHanded by pref("leftHanded", false)
    private var penButtonRaw by pref("penButton", "")
    /** What the pen's side button does while it is held. */
    var penButton: PenButton
        get() = PenButton.decode(penButtonRaw)
        set(v) { penButtonRaw = v.name }
    /** A finger writes on pages (until a pen shows up there); otherwise it only moves them. */
    var fingerWrites by pref("fingerWrites", false)
    /** It was said that a finger only moves the page. */
    var fingerHintShown by pref("fingerHintShown", false)
    /** A line is as wide on screen at any zoom. */
    var sizeOnScreen by pref("sizeOnScreen", false)
    /** A quick zigzag over ink erases it. */
    var scratchOut by pref("scratchOut", true)
    /** Holding the pen still at the end of a stroke makes a clean shape of it. */
    var heldShapes by pref("heldShapes", true)
    /** A highlighter stroke over the text of a PDF page snaps to its lines («умный» выделитель). */
    var smartHighlight by pref("smartHighlight", true)
    /** «Закрепить текстовый инструмент»: «Текст» stays in hand after a block, for a series of them; otherwise the tool before it comes back. */
    var textPinned by pref("textPinned", false)
    /** How pages take the pen and the fingers. */
    val pageInput: InputPrefs get() = InputPrefs(penButton, fingerWrites, leftHanded, sizeOnScreen, scratchOut, heldShapes)
    private var zoomFrameRaw by pref("zoomFrame", ZOOM_FRAME)
    /** How wide the frame of «Лупа письма» is on the page (world units). */
    var zoomFrame: Float
        get() = zoomFrameRaw.coerceIn(ZOOM_FRAME_MIN, ZOOM_FRAME_MAX)
        set(v) { zoomFrameRaw = v.coerceIn(ZOOM_FRAME_MIN, ZOOM_FRAME_MAX) }
    private var favoritePensRaw by pref("favoritePens", "")
    var favoritePens: List<FavoritePen>
        get() = FavoritePens.decode(favoritePensRaw)
        set(v) { favoritePensRaw = FavoritePens.encode(v) }
    private var palettesRaw by pref("palettes", "")
    /** The user's own palettes. */
    var palettes: List<ColorPalette>
        get() = Palettes.decode(palettesRaw)
        set(v) { palettesRaw = Palettes.encode(v) }
    /** The palette shown: first [Palettes.BuiltIn], then [palettes]. */
    var palette by pref("palette", 0)
    /** The screen stays on while an editor is open. */
    var keepScreenOn by pref("keepScreenOn", true)
    var reminderEnabled by pref("reminderEnabled", false)
    /** Daily reminder time, minutes after midnight. */
    var reminderMinutes by pref("reminderMinutes", 19 * 60)
    /** The start (epoch ms) of the last lesson «Начать пару» reminded of; 0 = none yet. */
    var lessonNotifiedUntil by pref("lessonNotifiedUntil", 0L)
    /** Last automatic or manual backup, epoch ms. */
    var lastBackupAt by pref("lastBackupAt", 0L)

    /** The one-time deletion of empty ink rows has run. */
    var emptyInkCleaned by pref("emptyInkCleaned", false)
    /** Epoch day the expired trash was last purged. */
    var trashPurgedDay by pref("trashPurgedDay", -1L)
    /** Why the last daily cleanup (trash purge, media GC) failed; "" = it did not. */
    var lastCleanupError by pref("lastCleanupError", "")

    /** Hifz: how many study days a newly learned piece stays in sabqi. */
    var sabqiDays by pref("sabqiDays", 7)
    /** Hifz: days one full manzil cycle over all learned pieces takes. */
    var manzilCycleDays by pref("manzilCycleDays", 14)
    /** Id of the piece the next manzil chunk starts from; "" = from the beginning. */
    var manzilPointer by pref("manzilPointer", "")
    /** Epoch day the last manzil chunk was finished. */
    var manzilDoneDay by pref("manzilDoneDay", -1L)

    private var typingFontRaw by pref("typingFontSp", 22)
    /** Text size in the «Печать» study mode, sp. */
    var typingFontSp: Int
        get() = typingFontRaw.coerceIn(TYPING_FONT_MIN, TYPING_FONT_MAX)
        set(v) { typingFontRaw = v.coerceIn(TYPING_FONT_MIN, TYPING_FONT_MAX) }

    /** The pen/marker/eraser choice last used in an ink section. */
    fun tool(section: InkSection): ToolSelection = ToolSelection.decode(prefs.getString("tool.${section.name}", null))
    fun setTool(section: InkSection, t: ToolSelection) { prefs.edit().putString("tool.${section.name}", t.encode()).apply() }

    private val erasers = mutableStateMapOf<String, EraserSettings>()

    /** The eraser mode and size last chosen in an ink section. */
    fun eraser(section: InkSection): EraserSettings =
        erasers[section.name] ?: EraserSettings.decode(prefs.getString("eraser.${section.name}", null))

    fun setEraser(section: InkSection, e: EraserSettings) {
        erasers[section.name] = e
        prefs.edit().putString("eraser.${section.name}", e.encode()).apply()
    }

    private val lassos = mutableStateMapOf<String, LassoSettings>()

    /** How the lasso was last used in an ink section. */
    fun lasso(section: InkSection): LassoSettings = lassos[section.name] ?: LassoSettings.decode(prefs.getString("lasso.${section.name}", null))

    fun setLasso(section: InkSection, l: LassoSettings) {
        lassos[section.name] = l
        prefs.edit().putString("lasso.${section.name}", l.encode()).apply()
    }

    private val listSorts = mutableStateMapOf<String, ListSort>()

    /** Sort order of a list: [SECTION_NOTEBOOKS], [SECTION_BOARDS] or [SECTION_NOTES]. */
    fun listSort(section: String): ListSort = listSorts[section]
        ?: runCatching { ListSort.valueOf(prefs.getString("listSort.$section", null) ?: "") }.getOrDefault(ListSort.EDITED)

    fun setListSort(section: String, sort: ListSort) {
        listSorts[section] = sort
        prefs.edit().putString("listSort.$section", sort.name).apply()
    }

    val autoLanguageList: List<String> get() = autoLanguages.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** The deck the last card made from this notebook (or source) went to; null = none yet. */
    fun lastDeckFor(sourceId: String): String? = prefs.getString("lastDeck.$sourceId", null)
    fun setLastDeckFor(sourceId: String, deckId: String) {
        prefs.edit().putString("lastDeck.$sourceId", deckId).putString("lastDeck", deckId).apply()
    }
    /** The deck of the last card made from any selection. */
    val lastDeck: String? get() = prefs.getString("lastDeck", null)

    fun scoringConfig() = ScoringConfig(
        passThreshold = passThreshold.toDouble(),
        orderStrictness = orderStrictness.toDouble(),
    )

    /** Every stored value, for backups. */
    fun export(): Map<String, *> = prefs.all

    @Suppress("UNCHECKED_CAST")
    private fun <T> pref(key: String, default: T): ReadWriteProperty<Any?, T> = object : ReadWriteProperty<Any?, T> {
        private val state = mutableStateOf(read(prefs, key, default))
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state.value = value
            prefs.edit().also { write(it, key, value) }.apply()
        }
    }

    companion object {
        const val NAME = "settings"
        const val SECTION_NOTEBOOKS = "notebooks"
        const val SECTION_BOARDS = "boards"
        const val SECTION_NOTES = "notes"
        const val TYPING_FONT_MIN = 16
        const val ZOOM_FRAME = 320f
        const val ZOOM_FRAME_MIN = 120f
        const val ZOOM_FRAME_MAX = 700f
        const val TYPING_FONT_MAX = 32

        @Suppress("UNCHECKED_CAST")
        private fun <T> read(prefs: SharedPreferences, key: String, default: T): T = runCatching {
            when (default) {
                is Float -> prefs.getFloat(key, default) as T
                is Int -> prefs.getInt(key, default) as T
                is Long -> prefs.getLong(key, default) as T
                is Boolean -> prefs.getBoolean(key, default) as T
                is String -> (prefs.getString(key, default) ?: default) as T
                else -> default
            }
        }.getOrDefault(default)

        fun write(editor: SharedPreferences.Editor, key: String, value: Any?) {
            when (value) {
                is Float -> editor.putFloat(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                null -> editor.remove(key)
            }
        }
    }
}
