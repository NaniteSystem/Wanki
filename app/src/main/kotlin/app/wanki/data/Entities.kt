package app.wanki.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.wanki.input.ToolSelection
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

/** How a card is answered. Chosen per card, can be switched during review. */
enum class AnswerMode { CLASSIC, HANDWRITING }

enum class NotebookKind { NOTEBOOK, DIARY, BOARD }

/** [ENDLESS] pages have no fixed size: the canvas grows with the content. */
enum class PageSize { A4, A5, ENDLESS }

/** What the trash holds: a whole notebook, board or note, a section or entry of a notebook, one page / one diary day. */
enum class TrashKind { NOTEBOOK, BOARD, NOTE, SECTION, ENTRY, PAGE, DIARY_DAY }

/** Deleted items stay this many days, then are removed for good. */
const val TRASH_DAYS = 30

data class TrashItem(val kind: TrashKind, val id: String, val title: String, val parentTitle: String?, val deletedAt: Long)

enum class PageTemplate { BLANK, LINED, GRID, DOTS, GENKOU, TIANZIGE, WONGOJI, LINED_RTL, MIZIGE, GENKOU_VERTICAL, ARABIC, CORNELL }

@Entity(tableName = "decks")
data class DeckEntity(
    @PrimaryKey val id: String = newId(),
    val parentId: String? = null,
    val name: String,
    /** BCP-47-ish: ja, zh, ko, ar, en, ru… Used for recognition and references. */
    val language: String = "ja",
    val defaultAnswerMode: String = AnswerMode.HANDWRITING.name,
    val newPerDay: Int = 20,
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    @ColumnInfo(defaultValue = "200") val reviewsPerDay: Int = 200,
    /** Subdecks hidden in the deck list (UI state, does not bump [updatedAt]). */
    @ColumnInfo(defaultValue = "0") val collapsed: Boolean = false,
    /** Ready-made deck this one was installed from (assets/decks/catalog.json), and its data version. */
    val catalogId: String? = null,
    val catalogVersion: String? = null,
)

/**
 * Anki-compatible: fields are joined with 0x1F. [noteTypeId] is "basic" (question, answer) or a
 * [NoteTypeEntity] imported from Anki.
 */
@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey val id: String = newId(),
    val noteTypeId: String = "basic",
    val fields: String,
    val tags: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
) {
    fun field(i: Int): String = fields.split(FIELD_SEPARATOR).getOrElse(i) { "" }

    companion object {
        const val FIELD_SEPARATOR = '\u001F'
        fun basic(front: String, back: String, tags: String = "") =
            NoteEntity(fields = front + FIELD_SEPARATOR + back, tags = tags)
    }
}

/** A note type imported from Anki: field names and card templates (see app.wanki.anki.NoteType). */
@Entity(tableName = "note_types")
data class NoteTypeEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** JSON array of field names. */
    val fields: String,
    /** JSON array of {"name", "q", "a"}. */
    val templates: String,
    /** STANDARD or CLOZE. */
    val kind: String,
    val css: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
)

@Entity(tableName = "cards", indices = [Index("deckId"), Index("noteId"), Index("due")])
data class CardEntity(
    @PrimaryKey val id: String = newId(),
    val noteId: String,
    val deckId: String,
    val templateOrd: Int = 0,
    val answerMode: String = AnswerMode.HANDWRITING.name,
    /** Field the user writes when [answerMode] is HANDWRITING (the back by default). */
    val writeFieldOrd: Int = 1,
    val state: String = "LEARNING",
    val step: Int? = 0,
    val stability: Double? = null,
    val difficulty: Double? = null,
    val due: Long = 0,
    val lastReview: Long? = null,
    val reps: Int = 0,
    val lapses: Int = 0,
    /** Stable seed for FSRS fuzz, so replaying the log gives the same schedule. */
    val seed: Long = UUID.randomUUID().mostSignificantBits,
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    /** Suspended cards are never shown until unsuspended. */
    @ColumnInfo(defaultValue = "0") val suspended: Boolean = false,
    /** Buried ("not today") until this moment. */
    @ColumnInfo(defaultValue = "0") val buriedUntil: Long = 0,
    /** Order in which new cards are introduced (import / creation order). */
    @ColumnInfo(defaultValue = "0") val position: Long = 0,
) {
    val isNew: Boolean get() = lastReview == null
}

@Entity(tableName = "review_logs", indices = [Index("cardId")])
data class ReviewLogEntity(
    @PrimaryKey val id: String = newId(),
    val cardId: String,
    val reviewedAt: Long,
    val rating: Int,
    val mode: String,
    val score: Double? = null,
    val beauty: Double? = null,
    val durationMs: Long = 0,
    val usedHint: Boolean = false,
    /** The card's state before this review: NEW, LEARNING, REVIEW, RELEARNING (null in old logs). */
    val cardState: String? = null,
)

const val STATE_NEW = "NEW"

enum class ScoreSource { REVIEW, PRACTICE }

/** Handwriting result for one written character (a word gives one row per cell). */
@Entity(tableName = "char_scores", indices = [Index("glyph"), Index("reviewLogId")])
data class CharScoreEntity(
    @PrimaryKey val id: String = newId(),
    val glyph: String,
    val language: String,
    val at: Long,
    val score: Double?,
    val beauty: Double?,
    val source: String,
    val cardId: String? = null,
    val reviewLogId: String? = null,
)

@Entity(tableName = "ink_attempts", indices = [Index("reviewLogId")])
data class InkAttemptEntity(
    @PrimaryKey val id: String = newId(),
    val reviewLogId: String,
    /** InkCodec blob */
    val strokes: ByteArray,
)

@Entity(tableName = "notebooks")
data class NotebookEntity(
    @PrimaryKey val id: String = newId(),
    val title: String,
    val kind: String = NotebookKind.NOTEBOOK.name,
    /** A language code, or "auto" to detect among the user's languages. */
    val language: String = "auto",
    val template: String = PageTemplate.LINED.name,
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    /** When the notebook went to the trash (null while [deleted] is false). */
    val deletedAt: Long? = null,
    /** A [PageSize] name; applies to new pages. */
    val pageSize: String = PageSize.A4.name,
    /** Orientation of new pages. */
    val landscape: Boolean = false,
    /** A [SubjectColor] name; "" = one picked from the id. */
    val color: String = "",
    /** A [SubjectIcon] name; "" = the first letter of the title. */
    val icon: String = "",
    /** null = plain colour, `builtin:<`[CoverPattern]`>`, or a picture in the media store (`page-*` file). */
    val cover: String? = null,
    /** Semester or group, as the user wrote it; the shelf filters by it. */
    val term: String = "",
    /** Archived notebooks are shown only by the shelf's archive filter. */
    val archived: Boolean = false,
    /** A [PageMode] name: how the pages of an entry are shown. */
    val pageMode: String = PageMode.FEED.name,
    /** «Только чтение»: nothing can be written in the notebook. */
    val readOnly: Boolean = false,
    /** «Быстрые заметки»: the notebook quick notes go to (made when the first one is); one at a time. */
    val quick: Boolean = false,
    /** Weekly lessons of the subject ([LessonSchedule.encode]); "" = none. */
    val schedule: String = "",
)

/** Pages of an entry one under another, or one at a time. */
enum class PageMode {
    FEED, SINGLE;

    companion object {
        fun of(name: String): PageMode = entries.firstOrNull { it.name == name } ?: FEED
    }
}

/** How a notebook looks on the shelf, and its semester. */
data class NotebookLook(val color: String = "", val icon: String = "", val cover: String? = null, val term: String = "")

/** A section of a notebook («Лекции», «Семинары»…). Its entries stay as they are while it is in the trash. */
@Entity(tableName = "sections", indices = [Index("notebookId")])
data class SectionEntity(
    @PrimaryKey val id: String = newId(),
    val notebookId: String,
    val title: String,
    /** A [SubjectColor] name. */
    val color: String,
    val position: Int,
    val deleted: Boolean = false,
    val deletedAt: Long? = null,
)

/** An entry of a section: a lecture, a seminar, a piece of homework. It owns pages ([PageEntity.entryId]). */
@Entity(tableName = "entries", indices = [Index("sectionId")])
data class EntryEntity(
    @PrimaryKey val id: String = newId(),
    val sectionId: String,
    val title: String,
    /** Epoch day of the class. */
    val date: Long,
    /** Lecture number within the section; null = not numbered. */
    val number: Int? = null,
    val position: Int,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** The title was not typed by the user: it follows the first recognised line of the first page. */
    val autoTitle: Boolean = false,
    val deleted: Boolean = false,
    val deletedAt: Long? = null,
    /** «Только чтение»: nothing can be written on the entry's pages. */
    val readOnly: Boolean = false,
)

data class EntryWithCount(
    @Embedded val entry: EntryEntity,
    @ColumnInfo(name = "pageCount") val pageCount: Int,
)

/** A section an entry can be moved to, with its notebook. */
data class SectionChoice(
    @Embedded val section: SectionEntity,
    val notebookTitle: String,
    val pageSize: String,
)

/** A live entry with where it is, for the search by entry titles. */
data class EntryPlace(
    val entryId: String,
    val title: String,
    val sectionTitle: String,
    val notebookId: String,
    val notebookTitle: String,
    val date: Long,
    /** Its first page. */
    val pageId: String?,
)

@Entity(tableName = "pages", indices = [Index("notebookId"), Index("entryId")])
data class PageEntity(
    @PrimaryKey val id: String = newId(),
    val notebookId: String,
    /** Order within the entry (notebooks); 0 on a board. */
    val pageIndex: Int,
    val template: String,
    /** Epoch day, for diary pages. */
    val date: Long? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    /** Last zoom and pan of the page (Viewport scale and offsets); null = fit the width. */
    val viewScale: Float? = null,
    val viewX: Float? = null,
    val viewY: Float? = null,
    val deletedAt: Long? = null,
    val landscape: Boolean = false,
    /** Background picture or PDF in the media store (`page-*` file); null = none. */
    val backgroundMedia: String? = null,
    /** PDF page index of [backgroundMedia]; null = the media is a picture. */
    val backgroundPage: Int? = null,
    /** The entry a notebook page belongs to; null for diary pages and boards. */
    val entryId: String? = null,
    /** Clockwise quarter turns of [backgroundMedia] (a turned page takes its background along). */
    val backgroundTurn: Int = 0,
    /** Paper added at the right of the sheet (world units, «Добавить поле»); the background stays where it was. */
    val marginRight: Float = 0f,
    /** Paper added below the sheet (world units). */
    val marginBottom: Float = 0f,
) {
    val hasMargins: Boolean get() = marginRight > 0f || marginBottom > 0f
}

/** A bookmark on a notebook page: at most one per page. It stays while its page is in the trash. */
@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val pageId: String,
    /** Blank: shown as the page's number. */
    val title: String,
    /** A [SubjectColor] name. */
    val color: String,
    val createdAt: Long = System.currentTimeMillis(),
)

/** A bookmark with where its page is; [pageIndex] counts within the entry. */
data class BookmarkPlace(
    @Embedded val bookmark: BookmarkEntity,
    val pageIndex: Int,
    val entryId: String,
    val entryTitle: String,
    val sectionTitle: String,
)

/**
 * An item of an entry's table of contents: a page and, with a rect (world units), an area on it. The entry is the page's,
 * so an item goes where its page goes; [position] orders the items of one entry, [level] (1–3) nests them (`Outline`).
 */
@Entity(tableName = "outline_items", indices = [Index("pageId")])
data class OutlineItemEntity(
    @PrimaryKey val id: String = newId(),
    val pageId: String,
    val title: String,
    val level: Int,
    val x: Float? = null,
    val y: Float? = null,
    val w: Float? = null,
    val h: Float? = null,
    val position: Int,
    val collapsed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

/** An outline item with its page's place within the entry. */
data class OutlinePlace(
    @Embedded val item: OutlineItemEntity,
    val pageIndex: Int,
)

/** An entry pages can be moved or copied to, with where it is. */
data class EntryChoice(
    val entryId: String,
    val title: String,
    val sectionTitle: String,
    val notebookId: String,
    val notebookTitle: String,
    val pageSize: String,
)

enum class PageObjectKind { TEXT, IMAGE, MASK }

/** A text box or picture placed on a page; coordinates are world units, [rotation] in degrees. */
@Entity(tableName = "page_objects", indices = [Index("pageId")])
data class PageObjectEntity(
    @PrimaryKey val id: String = newId(),
    val pageId: String,
    /** A [PageObjectKind] name. */
    val kind: String,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val rotation: Float = 0f,
    val z: Int = 0,
    val text: String = "",
    val color: Int = ToolSelection.DEFAULT_INK,
    /** Text size in world units. */
    val textSize: Float = 32f,
    /** Media store file name of a picture. */
    val media: String? = null,
    val updatedAt: Long,
    /** A text block's formatting (`RichTextCodec`); null: plain text, as blocks were before v16. */
    val rich: String? = null,
)

/**
 * The text read from a page's background or from a picture on it (DB v17): the text layer of a PDF page, or what OCR
 * read. [source] is [BACKGROUND] or the id of the picture object; [media] (and [mediaPage]) is the file that was read —
 * a row whose page no longer shows that file is ignored and read again. [lines] is `TextLayer.encode`, [text] the
 * lines joined (search).
 */
@Entity(tableName = "page_texts", primaryKeys = ["pageId", "source"], indices = [Index("pageId")])
data class PageTextEntity(
    val pageId: String,
    val source: String,
    val media: String,
    val mediaPage: Int? = null,
    /** [PageTextEntity.PDF] or [PageTextEntity.OCR]. */
    val method: String,
    val lines: String,
    val text: String,
    val updatedAt: Long,
) {
    companion object {
        const val BACKGROUND = "bg"
        const val PDF = "PDF"
        const val OCR = "OCR"
    }
}

/** One recognised line of a page's handwriting; [corrected] is the user's fix of [recognized]. */
@Entity(tableName = "page_lines", primaryKeys = ["pageId", "lineKey"], indices = [Index("pageId")])
data class PageLineEntity(
    val pageId: String,
    val lineKey: Long,
    val lineIndex: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val recognized: String,
    val corrected: String? = null,
    val updatedAt: Long,
) {
    val shown: String get() = corrected ?: recognized
}

@Entity(tableName = "page_ink")
data class PageInkEntity(
    @PrimaryKey val pageId: String,
    val strokes: ByteArray,
    val recognizedText: String = "",
    val recognizedAt: Long = 0,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** A [PageInkEntity] without its blob, and the blob's size in bytes. */
data class PageInkMeta(
    val pageId: String,
    val recognizedText: String,
    val recognizedAt: Long,
    val updatedAt: Long,
    val size: Int,
)

@Entity(tableName = "text_notes")
data class TextNoteEntity(
    @PrimaryKey val id: String = newId(),
    val title: String,
    val body: String,
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

enum class NoteBlockType { TEXT, INK }

/** A note is a sequence of text and handwriting blocks. */
@Entity(tableName = "note_blocks", indices = [Index("noteId")])
data class NoteBlockEntity(
    @PrimaryKey val id: String = newId(),
    val noteId: String,
    val blockIndex: Int,
    val type: String,
    val text: String = "",
    /** InkCodec blob for INK blocks */
    val strokes: ByteArray? = null,
    val heightDp: Float = 320f,
    val recognizedText: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

data class CardWithNote(
    @Embedded val card: CardEntity,
    @Embedded(prefix = "note_") val note: NoteEntity,
)

data class NotebookWithCount(
    @Embedded val notebook: NotebookEntity,
    @ColumnInfo(name = "pageCount") val pageCount: Int,
    @ColumnInfo(name = "entryCount") val entryCount: Int,
)

data class PageSearchHit(
    val pageId: String,
    val notebookId: String,
    val notebookTitle: String,
    val pageIndex: Int,
    val date: Long?,
    val recognizedText: String,
    /** Kind of the notebook the page belongs to ([NotebookKind] name). */
    val kind: String,
    /** The page's entry (notebooks only); [pageIndex] counts within it. */
    val entryTitle: String? = null,
    val entryId: String? = null,
    /** The text of the background or of the pictures (PDF text layer, OCR), when that is where the query was found. */
    val pictureText: String? = null,
) {
    /** The text [query] was found in: the handwriting's, else the background's or pictures'. */
    fun foundText(query: String): String =
        if (pictureText.isNullOrEmpty() || app.wanki.search.SearchMatch.matches(recognizedText, query)) recognizedText else pictureText
}

data class DayCount(val day: Long, val n: Int, val ok: Int)

data class DueDay(val day: Long, val n: Int)

data class CardStateCount(val state: String, val isNew: Boolean, val suspended: Boolean, val n: Int)

data class RetentionCount(val n: Int, val ok: Int?)

data class DayBeauty(val day: Long, val beauty: Double, val n: Int)

enum class SourceKind { PAGE, NOTE, BOARD_ITEM, DIARY, TEXT }

/**
 * Where a card was made from. [sourceId] is a page id for [SourceKind.PAGE]; [objectId] is the MASK page object of a
 * mask card; the rect is the selection bounds in world units. [linked] cards follow their mask: [detached] is set when
 * the source is gone, and [suspendedByDetach] remembers that the card was suspended by it (not by hand).
 */
@Entity(tableName = "source_refs", indices = [Index("noteId"), Index("sourceId")])
data class SourceRefEntity(
    @PrimaryKey val id: String = newId(),
    val noteId: String,
    /** A [SourceKind] name. */
    val kind: String,
    val sourceId: String,
    val objectId: String? = null,
    val x: Float? = null,
    val y: Float? = null,
    val w: Float? = null,
    val h: Float? = null,
    val linked: Boolean,
    val detached: Boolean = false,
    val createdAt: Long,
    val suspendedByDetach: Boolean = false,
)
