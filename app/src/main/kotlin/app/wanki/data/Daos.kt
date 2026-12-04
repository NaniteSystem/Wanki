package app.wanki.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

/** Columns for [CardWithNote] from `cards c JOIN notes n`. */
const val CARD_WITH_NOTE_COLUMNS = "c.*, n.id AS note_id, n.noteTypeId AS note_noteTypeId, n.fields AS note_fields, " +
    "n.tags AS note_tags, n.updatedAt AS note_updatedAt, n.deleted AS note_deleted"

/** Joins a page `p` with its entry and section, and keeps only pages whose entry and section are not in the trash. */
private const val PAGE_PLACE = "LEFT JOIN entries e ON e.id = p.entryId LEFT JOIN sections s ON s.id = e.sectionId"
private const val PLACE_LIVE = "(p.entryId IS NULL OR (e.deleted = 0 AND s.deleted = 0))"

/** A `page_texts t` row of page `p` that is about what the page shows now: its background, or a picture still on it. */
private const val TEXT_LIVE = "((t.source = 'bg' AND t.media = p.backgroundMedia AND t.mediaPage IS p.backgroundPage) OR " +
    "EXISTS (SELECT 1 FROM page_objects o WHERE o.id = t.source AND o.pageId = t.pageId AND o.media = t.media))"

/** Reading order of a whole notebook: sections, their entries, their pages (diary and board pages just by index). */
private const val PLACE_ORDER = "s.position, s.id, e.position, e.id, p.pageIndex"

/** A card can be studied: not deleted, not suspended, not buried. */
private const val ACTIVE = "c.deleted = 0 AND c.suspended = 0 AND c.buriedUntil <= :now"

@Dao
interface DeckDao {
    @Query("SELECT * FROM decks WHERE deleted = 0 ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<DeckEntity>>

    @Query("SELECT * FROM decks WHERE deleted = 0 ORDER BY name COLLATE NOCASE")
    suspend fun all(): List<DeckEntity>

    @Query("SELECT * FROM decks WHERE id = :id")
    suspend fun get(id: String): DeckEntity?

    @Query("SELECT * FROM decks WHERE id = :id")
    fun observe(id: String): Flow<DeckEntity?>

    @Query("SELECT COUNT(*) FROM decks")
    suspend fun count(): Int

    @Query(
        """
        SELECT * FROM decks WHERE deleted = 0 AND name = :name
          AND ((:parentId IS NULL AND parentId IS NULL) OR parentId = :parentId) LIMIT 1
        """,
    )
    suspend fun findChild(parentId: String?, name: String): DeckEntity?

    @Upsert
    suspend fun upsert(deck: DeckEntity)

    @Query("SELECT * FROM decks WHERE catalogId = :catalogId AND deleted = 0 LIMIT 1")
    suspend fun byCatalogId(catalogId: String): DeckEntity?

    @Query("SELECT * FROM decks WHERE catalogId IS NOT NULL AND deleted = 0")
    fun observeInstalled(): Flow<List<DeckEntity>>

    @Query("UPDATE decks SET collapsed = :collapsed WHERE id = :id")
    suspend fun setCollapsed(id: String, collapsed: Boolean)

    @Query("UPDATE decks SET deleted = 1, updatedAt = :now WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>, now: Long = System.currentTimeMillis())
}

@Dao
interface CardDao {
    @Query("SELECT $CARD_WITH_NOTE_COLUMNS FROM cards c JOIN notes n ON n.id = c.noteId WHERE c.id = :id")
    suspend fun get(id: String): CardWithNote?

    @Query("SELECT $CARD_WITH_NOTE_COLUMNS FROM cards c JOIN notes n ON n.id = c.noteId WHERE c.id = :id")
    fun observe(id: String): Flow<CardWithNote?>

    /** Browser search, built by [CardQuery]. */
    @RawQuery(observedEntities = [CardEntity::class, NoteEntity::class])
    fun observeQuery(query: SupportSQLiteQuery): Flow<List<CardWithNote>>

    @RawQuery(observedEntities = [CardEntity::class, NoteEntity::class])
    fun observeCount(query: SupportSQLiteQuery): Flow<Int>

    @RawQuery
    suspend fun ids(query: SupportSQLiteQuery): List<String>

    @Query(
        """
        SELECT c.deckId AS deckId,
          SUM(CASE WHEN $ACTIVE AND c.lastReview IS NULL THEN 1 ELSE 0 END) AS newCount,
          SUM(CASE WHEN $ACTIVE AND c.lastReview IS NOT NULL AND c.state != 'REVIEW' AND c.due <= :learnAhead THEN 1 ELSE 0 END) AS learnCount,
          SUM(CASE WHEN $ACTIVE AND c.lastReview IS NOT NULL AND c.state = 'REVIEW' AND c.due <= :now THEN 1 ELSE 0 END) AS reviewCount,
          COUNT(*) AS total
        FROM cards c WHERE c.deleted = 0 GROUP BY c.deckId
        """,
    )
    fun observeCounts(now: Long, learnAhead: Long): Flow<List<DeckCardCounts>>

    @Query(
        """
        SELECT c.deckId AS deckId,
          SUM(CASE WHEN $ACTIVE AND c.lastReview IS NULL THEN 1 ELSE 0 END) AS newCount,
          SUM(CASE WHEN $ACTIVE AND c.lastReview IS NOT NULL AND c.state != 'REVIEW' AND c.due <= :learnAhead THEN 1 ELSE 0 END) AS learnCount,
          SUM(CASE WHEN $ACTIVE AND c.lastReview IS NOT NULL AND c.state = 'REVIEW' AND c.due <= :now THEN 1 ELSE 0 END) AS reviewCount,
          COUNT(*) AS total
        FROM cards c WHERE c.deleted = 0 GROUP BY c.deckId
        """,
    )
    suspend fun counts(now: Long, learnAhead: Long): List<DeckCardCounts>

    /** Learning/relearning cards of these decks due within the learn-ahead window, earliest first. */
    @Query(
        """
        SELECT $CARD_WITH_NOTE_COLUMNS FROM cards c JOIN notes n ON n.id = c.noteId
        WHERE c.deckId IN (:deckIds) AND $ACTIVE AND c.lastReview IS NOT NULL AND c.state != 'REVIEW' AND c.due <= :learnAhead
        ORDER BY c.due
        """,
    )
    suspend fun dueLearning(deckIds: List<String>, now: Long, learnAhead: Long): List<CardWithNote>

    @Query(
        """
        SELECT $CARD_WITH_NOTE_COLUMNS FROM cards c JOIN notes n ON n.id = c.noteId
        WHERE c.deckId = :deckId AND $ACTIVE AND c.lastReview IS NOT NULL AND c.state = 'REVIEW' AND c.due <= :now
        ORDER BY c.due LIMIT :limit
        """,
    )
    suspend fun dueReviews(deckId: String, now: Long, limit: Int): List<CardWithNote>

    @Query(
        """
        SELECT $CARD_WITH_NOTE_COLUMNS FROM cards c JOIN notes n ON n.id = c.noteId
        WHERE c.deckId = :deckId AND $ACTIVE AND c.lastReview IS NULL
        ORDER BY c.position LIMIT :limit
        """,
    )
    suspend fun newCards(deckId: String, now: Long, limit: Int): List<CardWithNote>

    @Upsert
    suspend fun upsert(card: CardEntity)

    @Upsert
    suspend fun upsertAll(cards: List<CardEntity>)

    @Query("SELECT COALESCE(MAX(position), 0) FROM cards")
    suspend fun maxPosition(): Long

    /** Which of these card ids exist (deleted ones included: a card the user deleted stays deleted). */
    @Query("SELECT id FROM cards WHERE id IN (:ids)")
    suspend fun existing(ids: List<String>): List<String>

    @Query(
        """
        SELECT (due + :offset) / 86400000 AS day, COUNT(*) AS n FROM cards
        WHERE deleted = 0 AND suspended = 0 AND lastReview IS NOT NULL AND due < :until GROUP BY day ORDER BY day
        """,
    )
    suspend fun duePerDay(until: Long, offset: Long): List<DueDay>

    @Query(
        """
        SELECT state, lastReview IS NULL AS isNew, suspended, COUNT(*) AS n FROM cards
        WHERE deleted = 0 GROUP BY state, isNew, suspended
        """,
    )
    suspend fun stateCounts(): List<CardStateCount>

    @Query("UPDATE cards SET suspended = :suspended, updatedAt = :now WHERE id IN (:ids)")
    suspend fun setSuspended(ids: List<String>, suspended: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE cards SET buriedUntil = :until, updatedAt = :now WHERE id IN (:ids)")
    suspend fun bury(ids: List<String>, until: Long, now: Long = System.currentTimeMillis())

    @Query("UPDATE cards SET deckId = :deckId, updatedAt = :now WHERE id IN (:ids)")
    suspend fun move(ids: List<String>, deckId: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE cards SET answerMode = :mode, updatedAt = :now WHERE id IN (:ids)")
    suspend fun setMode(ids: List<String>, mode: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE cards SET answerMode = :mode, updatedAt = :now WHERE deckId = :deckId AND deleted = 0")
    suspend fun setModeInDeck(deckId: String, mode: String, now: Long = System.currentTimeMillis())

    /** Back to new: the schedule is forgotten, the review history stays. */
    @Query(
        """
        UPDATE cards SET state = 'LEARNING', step = 0, stability = NULL, difficulty = NULL, due = 0, lastReview = NULL,
          reps = 0, lapses = 0, buriedUntil = 0, updatedAt = :now WHERE id IN (:ids)
        """,
    )
    suspend fun reset(ids: List<String>, now: Long = System.currentTimeMillis())

    @Query("UPDATE cards SET deleted = 1, updatedAt = :now WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>, now: Long = System.currentTimeMillis())

    @Query("UPDATE cards SET deleted = 1, updatedAt = :now WHERE deckId IN (:deckIds) AND deleted = 0")
    suspend fun deleteInDecks(deckIds: List<String>, now: Long = System.currentTimeMillis())
}

@Dao
interface NoteDao {
    @Upsert
    suspend fun upsert(note: NoteEntity)

    @Upsert
    suspend fun upsertAll(notes: List<NoteEntity>)

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun get(id: String): NoteEntity?

    @Query("SELECT * FROM notes WHERE id IN (:ids)")
    suspend fun getAll(ids: List<String>): List<NoteEntity>

    /** Notes left without live cards are deleted too. */
    @Query(
        """
        UPDATE notes SET deleted = 1, updatedAt = :now
        WHERE deleted = 0 AND NOT EXISTS (SELECT 1 FROM cards c WHERE c.noteId = notes.id AND c.deleted = 0)
        """,
    )
    suspend fun deleteOrphans(now: Long = System.currentTimeMillis())
}

@Dao
interface ReviewDao {
    @Insert
    suspend fun insert(log: ReviewLogEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(logs: List<ReviewLogEntity>)

    @Insert
    suspend fun insertAttempt(attempt: InkAttemptEntity)

    @Query("DELETE FROM review_logs WHERE id = :id")
    suspend fun deleteLog(id: String)

    @Query("DELETE FROM ink_attempts WHERE reviewLogId = :logId")
    suspend fun deleteAttempts(logId: String)

    @Query("SELECT * FROM review_logs WHERE cardId = :cardId ORDER BY reviewedAt")
    suspend fun forCard(cardId: String): List<ReviewLogEntity>

    @Query("SELECT * FROM ink_attempts WHERE reviewLogId IN (:logIds)")
    suspend fun attempts(logIds: List<String>): List<InkAttemptEntity>

    @Query(
        """
        SELECT c.deckId AS deckId,
          SUM(CASE WHEN r.cardState = 'NEW' THEN 1 ELSE 0 END) AS newDone,
          SUM(CASE WHEN r.cardState = 'REVIEW' THEN 1 ELSE 0 END) AS reviewDone
        FROM review_logs r JOIN cards c ON c.id = r.cardId WHERE r.reviewedAt >= :dayStart GROUP BY c.deckId
        """,
    )
    fun observeToday(dayStart: Long): Flow<List<DeckTodayCounts>>

    @Query(
        """
        SELECT c.deckId AS deckId,
          SUM(CASE WHEN r.cardState = 'NEW' THEN 1 ELSE 0 END) AS newDone,
          SUM(CASE WHEN r.cardState = 'REVIEW' THEN 1 ELSE 0 END) AS reviewDone
        FROM review_logs r JOIN cards c ON c.id = r.cardId WHERE r.reviewedAt >= :dayStart GROUP BY c.deckId
        """,
    )
    suspend fun today(dayStart: Long): List<DeckTodayCounts>

    @Query(
        """
        SELECT (reviewedAt + :offset) / 86400000 AS day, COUNT(*) AS n,
               SUM(CASE WHEN rating > 1 THEN 1 ELSE 0 END) AS ok
        FROM review_logs WHERE reviewedAt >= :since GROUP BY day ORDER BY day
        """,
    )
    suspend fun perDay(since: Long, offset: Long): List<DayCount>

    /** Answers to cards that were in review (not learning): their success rate is the true retention. */
    @Query(
        """
        SELECT COUNT(*) AS n, SUM(CASE WHEN rating > 1 THEN 1 ELSE 0 END) AS ok
        FROM review_logs WHERE reviewedAt >= :since AND cardState = 'REVIEW'
        """,
    )
    suspend fun retention(since: Long): RetentionCount

    @Query("SELECT COUNT(*) FROM review_logs WHERE reviewedAt >= :since")
    fun observeCountSince(since: Long): Flow<Int>
}

@Dao
interface NoteTypeDao {
    @Query("SELECT * FROM note_types WHERE deleted = 0")
    suspend fun all(): List<NoteTypeEntity>

    @Query("SELECT * FROM note_types WHERE id = :id")
    suspend fun get(id: String): NoteTypeEntity?

    @Upsert
    suspend fun upsertAll(types: List<NoteTypeEntity>)
}

@Dao
interface CharScoreDao {
    @Insert
    suspend fun insert(rows: List<CharScoreEntity>)

    @Query("DELETE FROM char_scores WHERE reviewLogId = :logId")
    suspend fun deleteForLog(logId: String)

    /** Latest handwriting results, newest first. */
    @Query("SELECT * FROM char_scores WHERE beauty IS NOT NULL ORDER BY at DESC LIMIT :limit")
    suspend fun recent(limit: Int = 5000): List<CharScoreEntity>

    @Query("SELECT * FROM char_scores WHERE glyph = :glyph ORDER BY at DESC")
    suspend fun forGlyph(glyph: String): List<CharScoreEntity>

    @Query(
        """
        SELECT (at + :offset) / 86400000 AS day, AVG(beauty) AS beauty, COUNT(*) AS n
        FROM char_scores WHERE beauty IS NOT NULL AND at >= :since GROUP BY day ORDER BY day
        """,
    )
    suspend fun beautyPerDay(since: Long, offset: Long): List<DayBeauty>

    @Query("SELECT COUNT(*) FROM char_scores")
    fun observeCount(): Flow<Int>
}

@Dao
interface NotebookDao {
    @Query(
        """
        SELECT n.*,
          (SELECT COUNT(*) FROM pages p $PAGE_PLACE WHERE p.notebookId = n.id AND p.deleted = 0 AND $PLACE_LIVE) AS pageCount,
          (SELECT COUNT(*) FROM entries e JOIN sections s ON s.id = e.sectionId
           WHERE s.notebookId = n.id AND e.deleted = 0 AND s.deleted = 0) AS entryCount
        FROM notebooks n WHERE n.deleted = 0 AND n.kind = :kind ORDER BY n.updatedAt DESC
        """,
    )
    fun observeByKind(kind: String): Flow<List<NotebookWithCount>>

    @Query("SELECT * FROM notebooks WHERE kind = :kind AND deleted = 0 ORDER BY updatedAt LIMIT 1")
    suspend fun firstOfKind(kind: String): NotebookEntity?

    @Query("SELECT * FROM notebooks WHERE id = :id")
    suspend fun get(id: String): NotebookEntity?

    @Query("SELECT * FROM notebooks WHERE id = :id")
    fun observe(id: String): Flow<NotebookEntity?>

    @Upsert
    suspend fun upsert(notebook: NotebookEntity)

    @Query("UPDATE notebooks SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: String, title: String, now: Long)

    @Query(
        """
        UPDATE notebooks SET title = :title, language = :language, template = :template, pageSize = :pageSize,
        landscape = :landscape, updatedAt = :now WHERE id = :id
        """,
    )
    suspend fun setSettings(id: String, title: String, language: String, template: String, pageSize: String, landscape: Boolean, now: Long)

    @Query("UPDATE notebooks SET color = :color, icon = :icon, cover = :cover, term = :term WHERE id = :id")
    suspend fun setLook(id: String, color: String, icon: String, cover: String?, term: String)

    @Query("UPDATE notebooks SET pageMode = :mode WHERE id = :id")
    suspend fun setPageMode(id: String, mode: String)

    @Query("UPDATE notebooks SET readOnly = :readOnly WHERE id = :id")
    suspend fun setReadOnly(id: String, readOnly: Boolean)

    @Query("UPDATE notebooks SET schedule = :schedule WHERE id = :id")
    suspend fun setSchedule(id: String, schedule: String)

    /** The live notebook quick notes go to. */
    @Query("SELECT * FROM notebooks WHERE quick = 1 AND deleted = 0 AND kind = 'NOTEBOOK' ORDER BY createdAt LIMIT 1")
    suspend fun quickNotebook(): NotebookEntity?

    /** Live, not archived notebooks with a lesson timetable. */
    @Query("SELECT * FROM notebooks WHERE schedule != '' AND deleted = 0 AND archived = 0 AND kind = 'NOTEBOOK'")
    suspend fun scheduled(): List<NotebookEntity>

    @Query("UPDATE notebooks SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean)

    @Query("UPDATE notebooks SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("UPDATE notebooks SET deleted = 1, deletedAt = :now WHERE id = :id AND deleted = 0")
    suspend fun trash(id: String, now: Long)

    @Query("UPDATE notebooks SET deleted = 0, deletedAt = NULL WHERE id = :id")
    suspend fun untrash(id: String)

    @Query("DELETE FROM notebooks WHERE id = :id")
    suspend fun deleteNotebookRow(id: String)

    @Query("DELETE FROM page_ink WHERE pageId IN (SELECT id FROM pages WHERE notebookId = :notebookId)")
    suspend fun deleteInkOfNotebook(notebookId: String)

    @Query("DELETE FROM page_objects WHERE pageId IN (SELECT id FROM pages WHERE notebookId = :notebookId)")
    suspend fun deleteObjectsOfNotebook(notebookId: String)

    @Query("DELETE FROM page_lines WHERE pageId IN (SELECT id FROM pages WHERE notebookId = :notebookId)")
    suspend fun deleteLinesOfNotebook(notebookId: String)

    @Query("DELETE FROM pages WHERE notebookId = :notebookId")
    suspend fun deletePagesOf(notebookId: String)

    @Query("DELETE FROM pages WHERE id = :id")
    suspend fun deletePageRow(id: String)

    @Query("SELECT * FROM notebooks WHERE deleted = 1 AND deletedAt IS NOT NULL")
    suspend fun trashedNotebooks(): List<NotebookEntity>

    @Query("SELECT * FROM notebooks WHERE deleted = 1 AND deletedAt IS NOT NULL AND deletedAt < :cutoff")
    suspend fun expiredNotebooks(cutoff: Long): List<NotebookEntity>

    /** Individually deleted pages of notebooks (sections, entries) that are not in the trash themselves. */
    @Query(
        """
        SELECT p.* FROM pages p JOIN notebooks n ON n.id = p.notebookId $PAGE_PLACE
        WHERE p.deleted = 1 AND p.deletedAt IS NOT NULL AND n.deleted = 0 AND n.kind != 'BOARD' AND $PLACE_LIVE
        """,
    )
    suspend fun trashedPages(): List<PageEntity>

    @Query("SELECT * FROM pages WHERE deleted = 1 AND deletedAt IS NOT NULL AND deletedAt < :cutoff")
    suspend fun expiredPages(cutoff: Long): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun page(id: String): PageEntity?

    @Query("UPDATE pages SET deleted = 1, deletedAt = :now WHERE id = :id AND deleted = 0")
    suspend fun trashPage(id: String, now: Long)

    @Query("UPDATE pages SET deleted = 0, deletedAt = NULL WHERE id = :id")
    suspend fun untrashPage(id: String)

    @Query("UPDATE pages SET pageIndex = :index WHERE id = :id")
    suspend fun setPageIndex(id: String, index: Int)

    @Insert
    suspend fun insertPages(pages: List<PageEntity>)

    @Upsert
    suspend fun upsertInks(inks: List<PageInkEntity>)

    @Query("UPDATE notebooks SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: String, now: Long = System.currentTimeMillis())

    /** Live pages in reading order: an entry's (section's) pages go to the trash with it. */
    @Query("SELECT p.* FROM pages p $PAGE_PLACE WHERE p.notebookId = :notebookId AND p.deleted = 0 AND $PLACE_LIVE ORDER BY $PLACE_ORDER")
    fun observePages(notebookId: String): Flow<List<PageEntity>>

    @Query("SELECT p.* FROM pages p $PAGE_PLACE WHERE p.notebookId = :notebookId AND p.deleted = 0 AND $PLACE_LIVE ORDER BY $PLACE_ORDER")
    suspend fun pages(notebookId: String): List<PageEntity>

    @Query("SELECT * FROM pages WHERE notebookId = :notebookId AND date = :epochDay AND deleted = 0 LIMIT 1")
    suspend fun pageForDate(notebookId: String, epochDay: Long): PageEntity?

    @Query("SELECT * FROM pages WHERE notebookId = :notebookId AND date = :epochDay AND deleted = 0 LIMIT 1")
    fun observePageForDate(notebookId: String, epochDay: Long): Flow<PageEntity?>

    /** Days whose page holds ink or a page object (saveInk drops the ink row of an emptied page). */
    @Query(
        """
        SELECT p.date FROM pages p
        WHERE p.notebookId = :notebookId AND p.deleted = 0 AND p.date IS NOT NULL
          AND (EXISTS (SELECT 1 FROM page_ink i WHERE i.pageId = p.id) OR EXISTS (SELECT 1 FROM page_objects o WHERE o.pageId = p.id))
        """,
    )
    fun observeDiaryDates(notebookId: String): Flow<List<Long>>

    @Query("SELECT pageId FROM page_ink")
    suspend fun inkPageIds(): List<String>

    @Query("DELETE FROM page_ink WHERE pageId = :pageId")
    suspend fun deleteInk(pageId: String)

    /** Pages with ink in notebooks of any kind. */
    @Query(
        """
        SELECT COUNT(*) FROM page_ink i JOIN pages p ON p.id = i.pageId JOIN notebooks n ON n.id = p.notebookId $PAGE_PLACE
        WHERE p.deleted = 0 AND n.deleted = 0 AND $PLACE_LIVE
        """,
    )
    suspend fun countInkPages(): Int

    @Upsert
    suspend fun upsertPage(page: PageEntity)

    /** Inserts a page not stored yet (a diary day gets its row on the first save); keeps an existing one. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPageIfMissing(page: PageEntity)

    @Query("UPDATE pages SET updatedAt = :now WHERE id = :id")
    suspend fun touchPage(id: String, now: Long)

    @Query("UPDATE pages SET template = :template, updatedAt = :now WHERE id = :id")
    suspend fun setPageTemplate(id: String, template: String, now: Long)

    @Query("UPDATE pages SET landscape = :landscape, updatedAt = :now WHERE id = :id")
    suspend fun setPageLandscape(id: String, landscape: Boolean, now: Long)

    @Query("UPDATE pages SET backgroundMedia = :media, backgroundPage = :pdfPage, updatedAt = :now WHERE id = :id")
    suspend fun setPageBackground(id: String, media: String?, pdfPage: Int?, now: Long)

    @Query("SELECT * FROM page_objects WHERE pageId = :pageId ORDER BY z, id")
    suspend fun objects(pageId: String): List<PageObjectEntity>

    @Query("DELETE FROM page_objects WHERE pageId = :pageId")
    suspend fun deleteObjects(pageId: String)

    @Insert
    suspend fun insertObjects(objects: List<PageObjectEntity>)

    @Query("SELECT EXISTS (SELECT 1 FROM page_objects WHERE pageId = :pageId)")
    suspend fun hasObjects(pageId: String): Boolean

    @Query("DELETE FROM page_objects WHERE pageId = :pageId AND id IN (:ids)")
    suspend fun deleteObjectsById(pageId: String, ids: List<String>): Int

    @Query("SELECT * FROM page_lines WHERE pageId = :pageId ORDER BY lineIndex")
    suspend fun lines(pageId: String): List<PageLineEntity>

    @Query("DELETE FROM page_lines WHERE pageId = :pageId")
    suspend fun deleteLines(pageId: String)

    @Query("UPDATE page_lines SET corrected = :text, updatedAt = :now WHERE pageId = :pageId AND lineKey = :lineKey")
    suspend fun setLineCorrection(pageId: String, lineKey: Long, text: String?, now: Long)

    @Insert
    suspend fun insertLines(lines: List<PageLineEntity>)

    /** Media files still used by an object, a background or a notebook's cover (what is in the trash included). */
    @Query(
        "SELECT media FROM page_objects WHERE media IS NOT NULL UNION SELECT backgroundMedia FROM pages WHERE backgroundMedia IS NOT NULL " +
            "UNION SELECT cover FROM notebooks WHERE cover IS NOT NULL",
    )
    suspend fun referencedMedia(): List<String>

    @Query("UPDATE pages SET viewScale = :scale, viewX = :x, viewY = :y WHERE id = :id")
    suspend fun setPageView(id: String, scale: Float, x: Float, y: Float)

    /** The whole row; throws `SQLiteBlobTooBigException` for a row over the cursor window (2 MB): see [inkMeta]. */
    @Query("SELECT * FROM page_ink WHERE pageId = :pageId")
    suspend fun ink(pageId: String): PageInkEntity?

    /** The row without its blob, and the blob's size. */
    @Query("SELECT pageId, recognizedText, recognizedAt, updatedAt, length(strokes) AS size FROM page_ink WHERE pageId = :pageId")
    suspend fun inkMeta(pageId: String): PageInkMeta?

    /** [length] bytes of the blob from byte [start] (1-based), for a blob too big to read at once. */
    @Query("SELECT substr(strokes, :start, :length) FROM page_ink WHERE pageId = :pageId")
    suspend fun inkPart(pageId: String, start: Int, length: Int): ByteArray?

    @Query("SELECT recognizedText FROM page_ink WHERE pageId = :pageId")
    suspend fun inkText(pageId: String): String?

    @Upsert
    suspend fun upsertInk(ink: PageInkEntity)

    /** Returns the number of rows changed: 0 when the page has no ink row yet. */
    @Query("UPDATE page_ink SET recognizedText = :text, recognizedAt = :at WHERE pageId = :pageId")
    suspend fun setRecognizedText(pageId: String, text: String, at: Long): Int

    @Query(
        """
        SELECT p.id AS pageId, p.notebookId AS notebookId, n.title AS notebookTitle, p.pageIndex AS pageIndex,
               p.date AS date, COALESCE(i.recognizedText, '') AS recognizedText, n.kind AS kind, e.title AS entryTitle,
               p.entryId AS entryId,
               (SELECT group_concat(t.text, char(10)) FROM page_texts t WHERE t.pageId = p.id AND $TEXT_LIVE) AS pictureText
        FROM pages p JOIN notebooks n ON n.id = p.notebookId LEFT JOIN page_ink i ON i.pageId = p.id $PAGE_PLACE
        WHERE p.deleted = 0 AND n.deleted = 0 AND $PLACE_LIVE
          AND (i.recognizedText LIKE '%' || :query || '%'
               OR EXISTS (SELECT 1 FROM page_texts t WHERE t.pageId = p.id AND $TEXT_LIVE AND t.text LIKE '%' || :query || '%'))
          AND (:kind IS NULL OR n.kind = :kind)
        ORDER BY p.updatedAt DESC LIMIT 100
        """,
    )
    suspend fun search(query: String, kind: String? = null): List<PageSearchHit>

    @Query("SELECT * FROM page_texts WHERE pageId = :pageId")
    suspend fun pageTexts(pageId: String): List<PageTextEntity>

    /** The text read from what the page shows now (its background and pictures); stale rows are left out. */
    @Query("SELECT t.* FROM page_texts t JOIN pages p ON p.id = t.pageId WHERE t.pageId = :pageId AND $TEXT_LIVE")
    suspend fun livePageTexts(pageId: String): List<PageTextEntity>

    @Upsert
    suspend fun upsertPageText(row: PageTextEntity)

    @Query("DELETE FROM page_texts WHERE pageId = :pageId")
    suspend fun deletePageTexts(pageId: String)

    @Query("DELETE FROM page_texts WHERE pageId IN (SELECT id FROM pages WHERE notebookId = :notebookId)")
    suspend fun deletePageTextsOfNotebook(notebookId: String)

    /** Rows of pictures that were removed or replaced, and of backgrounds no longer shown. */
    @Query(
        "DELETE FROM page_texts WHERE pageId = :pageId AND rowid NOT IN " +
            "(SELECT t.rowid FROM page_texts t JOIN pages p ON p.id = t.pageId WHERE t.pageId = :pageId AND $TEXT_LIVE)",
    )
    suspend fun deleteStalePageTexts(pageId: String)

    /** Live pages whose background has not been read yet (or was replaced), newest first. */
    @Query(
        """
        SELECT p.* FROM pages p JOIN notebooks n ON n.id = p.notebookId $PAGE_PLACE
        WHERE p.deleted = 0 AND n.deleted = 0 AND $PLACE_LIVE AND p.backgroundMedia IS NOT NULL
          AND NOT EXISTS (SELECT 1 FROM page_texts t WHERE t.pageId = p.id AND t.source = 'bg' AND t.media = p.backgroundMedia
                          AND t.mediaPage IS p.backgroundPage)
        ORDER BY p.updatedAt DESC LIMIT :limit
        """,
    )
    suspend fun unreadBackgrounds(limit: Int): List<PageEntity>

    /** Pictures on live pages that have not been read yet (or were replaced). */
    @Query(
        """
        SELECT o.* FROM page_objects o JOIN pages p ON p.id = o.pageId JOIN notebooks n ON n.id = p.notebookId $PAGE_PLACE
        WHERE p.deleted = 0 AND n.deleted = 0 AND $PLACE_LIVE AND o.kind = 'IMAGE' AND o.media IS NOT NULL
          AND NOT EXISTS (SELECT 1 FROM page_texts t WHERE t.pageId = o.pageId AND t.source = o.id AND t.media = o.media)
        ORDER BY o.updatedAt DESC LIMIT :limit
        """,
    )
    suspend fun unreadPictures(limit: Int): List<PageObjectEntity>

    @Query("UPDATE pages SET marginRight = :right, marginBottom = :bottom, updatedAt = :now WHERE id = :pageId")
    suspend fun setMargins(pageId: String, right: Float, bottom: Float, now: Long)
}

/** Sections and entries of notebooks. */
@Dao
interface StructureDao {
    @Query("SELECT * FROM sections WHERE notebookId = :notebookId AND deleted = 0 ORDER BY position, id")
    fun observeSections(notebookId: String): Flow<List<SectionEntity>>

    @Query("SELECT * FROM sections WHERE notebookId = :notebookId AND deleted = 0 ORDER BY position, id")
    suspend fun sections(notebookId: String): List<SectionEntity>

    @Query("SELECT * FROM sections WHERE id = :id")
    suspend fun section(id: String): SectionEntity?

    @Insert
    suspend fun insertSections(sections: List<SectionEntity>)

    @Query("UPDATE sections SET title = :title, color = :color WHERE id = :id")
    suspend fun setSection(id: String, title: String, color: String)

    @Query("UPDATE sections SET position = :position WHERE id = :id")
    suspend fun setSectionPosition(id: String, position: Int)

    @Query("UPDATE sections SET deleted = 1, deletedAt = :now WHERE id = :id AND deleted = 0")
    suspend fun trashSection(id: String, now: Long)

    @Query("UPDATE sections SET deleted = 0, deletedAt = NULL WHERE id = :id")
    suspend fun untrashSection(id: String)

    @Query("DELETE FROM sections WHERE id = :id")
    suspend fun deleteSectionRow(id: String)

    @Query("DELETE FROM sections WHERE notebookId = :notebookId")
    suspend fun deleteSectionsOf(notebookId: String)

    /** Deleted sections of notebooks that are not in the trash themselves. */
    @Query("SELECT s.* FROM sections s JOIN notebooks n ON n.id = s.notebookId WHERE s.deleted = 1 AND n.deleted = 0")
    suspend fun trashedSections(): List<SectionEntity>

    @Query("SELECT * FROM sections WHERE deleted = 1 AND deletedAt < :cutoff")
    suspend fun expiredSections(cutoff: Long): List<SectionEntity>

    @Query(
        "SELECT s.*, n.title AS notebookTitle, n.pageSize AS pageSize FROM sections s JOIN notebooks n ON n.id = s.notebookId " +
            "WHERE s.deleted = 0 AND n.deleted = 0 ORDER BY n.archived, n.title COLLATE NOCASE, n.id, s.position, s.id",
    )
    suspend fun sectionChoices(): List<SectionChoice>

    @Query(
        "SELECT e.*, (SELECT COUNT(*) FROM pages p WHERE p.entryId = e.id AND p.deleted = 0) AS pageCount " +
            "FROM entries e JOIN sections s ON s.id = e.sectionId " +
            "WHERE s.notebookId = :notebookId AND s.deleted = 0 AND e.deleted = 0 ORDER BY e.position, e.id",
    )
    fun observeEntries(notebookId: String): Flow<List<EntryWithCount>>

    @Query("SELECT * FROM entries WHERE sectionId = :sectionId AND deleted = 0 ORDER BY position, id")
    suspend fun entries(sectionId: String): List<EntryEntity>

    @Query("SELECT id FROM entries WHERE sectionId = :sectionId")
    suspend fun allEntryIds(sectionId: String): List<String>

    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun entry(id: String): EntryEntity?

    @Query("SELECT * FROM entries WHERE id = :id")
    fun observeEntry(id: String): Flow<EntryEntity?>

    @Insert
    suspend fun insertEntries(entries: List<EntryEntity>)

    @Query("UPDATE entries SET title = :title, autoTitle = 0, updatedAt = :now WHERE id = :id")
    suspend fun renameEntry(id: String, title: String, now: Long)

    @Query("UPDATE entries SET readOnly = :readOnly WHERE id = :id")
    suspend fun setEntryReadOnly(id: String, readOnly: Boolean)

    /** Follows the first recognised line; a title the user typed meanwhile stays. */
    @Query("UPDATE entries SET title = :title WHERE id = :id AND autoTitle = 1 AND title != :title")
    suspend fun setAutoTitle(id: String, title: String): Int

    @Query("UPDATE entries SET sectionId = :sectionId, position = :position WHERE id = :id")
    suspend fun setEntryPlace(id: String, sectionId: String, position: Int)

    @Query("UPDATE pages SET notebookId = :notebookId WHERE entryId = :entryId")
    suspend fun setPagesNotebook(entryId: String, notebookId: String)

    @Query("UPDATE entries SET updatedAt = :now WHERE id = :id")
    suspend fun touchEntry(id: String, now: Long)

    @Query("UPDATE entries SET deleted = 1, deletedAt = :now WHERE id = :id AND deleted = 0")
    suspend fun trashEntry(id: String, now: Long)

    @Query("UPDATE entries SET deleted = 0, deletedAt = NULL WHERE id = :id")
    suspend fun untrashEntry(id: String)

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun deleteEntryRow(id: String)

    @Query("DELETE FROM entries WHERE sectionId IN (SELECT id FROM sections WHERE notebookId = :notebookId)")
    suspend fun deleteEntriesOf(notebookId: String)

    /** Deleted entries whose section and notebook are not in the trash themselves. */
    @Query(
        "SELECT e.* FROM entries e JOIN sections s ON s.id = e.sectionId JOIN notebooks n ON n.id = s.notebookId " +
            "WHERE e.deleted = 1 AND s.deleted = 0 AND n.deleted = 0",
    )
    suspend fun trashedEntries(): List<EntryEntity>

    @Query("SELECT * FROM entries WHERE deleted = 1 AND deletedAt < :cutoff")
    suspend fun expiredEntries(cutoff: Long): List<EntryEntity>

    @Query("SELECT * FROM pages WHERE entryId = :entryId AND deleted = 0 ORDER BY pageIndex, id")
    fun observePages(entryId: String): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE entryId = :entryId AND deleted = 0 ORDER BY pageIndex, id")
    suspend fun pages(entryId: String): List<PageEntity>

    @Query("SELECT id FROM pages WHERE entryId = :entryId")
    suspend fun allPageIds(entryId: String): List<String>

    /** The first live page of each entry of the notebook. */
    @Query(
        """
        SELECT p.* FROM pages p WHERE p.notebookId = :notebookId AND p.entryId IS NOT NULL AND p.deleted = 0
          AND NOT EXISTS (
            SELECT 1 FROM pages q WHERE q.entryId = p.entryId AND q.deleted = 0
              AND (q.pageIndex < p.pageIndex OR (q.pageIndex = p.pageIndex AND q.id < p.id)))
        """,
    )
    fun observeFirstPages(notebookId: String): Flow<List<PageEntity>>

    @Query(
        "SELECT e.id AS entryId, e.title AS title, s.title AS sectionTitle, n.id AS notebookId, n.title AS notebookTitle, e.date AS date, " +
            "(SELECT p.id FROM pages p WHERE p.entryId = e.id AND p.deleted = 0 ORDER BY p.pageIndex, p.id LIMIT 1) AS pageId " +
            "FROM entries e JOIN sections s ON s.id = e.sectionId JOIN notebooks n ON n.id = s.notebookId " +
            "WHERE e.deleted = 0 AND s.deleted = 0 AND n.deleted = 0 ORDER BY e.updatedAt DESC",
    )
    suspend fun entryPlaces(): List<EntryPlace>
}

/** Bookmarks and tables of contents of notebooks. */
@Dao
interface PageMarkDao {
    /** The bookmarks of a notebook's live pages in reading order. */
    @Query(
        """
        SELECT b.*, p.pageIndex AS pageIndex, p.entryId AS entryId, e.title AS entryTitle, s.title AS sectionTitle
        FROM bookmarks b JOIN pages p ON p.id = b.pageId JOIN entries e ON e.id = p.entryId JOIN sections s ON s.id = e.sectionId
        WHERE p.notebookId = :notebookId AND p.deleted = 0 AND e.deleted = 0 AND s.deleted = 0 ORDER BY $PLACE_ORDER
        """,
    )
    fun observeBookmarks(notebookId: String): Flow<List<BookmarkPlace>>

    @Query("SELECT * FROM bookmarks WHERE pageId = :pageId")
    suspend fun bookmark(pageId: String): BookmarkEntity?

    @Upsert
    suspend fun upsertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE pageId = :pageId")
    suspend fun deleteBookmark(pageId: String)

    @Query(
        "SELECT o.*, p.pageIndex AS pageIndex FROM outline_items o JOIN pages p ON p.id = o.pageId " +
            "WHERE p.entryId = :entryId AND p.deleted = 0 ORDER BY o.position, o.id",
    )
    fun observeOutline(entryId: String): Flow<List<OutlinePlace>>

    @Query(
        "SELECT o.*, p.pageIndex AS pageIndex FROM outline_items o JOIN pages p ON p.id = o.pageId " +
            "WHERE p.entryId = :entryId AND p.deleted = 0 ORDER BY o.position, o.id",
    )
    suspend fun outline(entryId: String): List<OutlinePlace>

    @Query("SELECT * FROM outline_items WHERE pageId = :pageId ORDER BY position, id")
    suspend fun outlineOfPage(pageId: String): List<OutlineItemEntity>

    @Query("SELECT * FROM outline_items WHERE id = :id")
    suspend fun outlineItem(id: String): OutlineItemEntity?

    @Upsert
    suspend fun upsertOutline(items: List<OutlineItemEntity>)

    @Query("UPDATE outline_items SET position = :position WHERE id = :id")
    suspend fun setOutlinePosition(id: String, position: Int)

    @Query("DELETE FROM outline_items WHERE id = :id")
    suspend fun deleteOutlineItem(id: String)

    @Query("DELETE FROM outline_items WHERE pageId = :pageId")
    suspend fun deleteOutlineOfPage(pageId: String)

    /** Where pages can go: every live entry, by notebook, section and entry. */
    @Query(
        "SELECT e.id AS entryId, e.title AS title, s.title AS sectionTitle, n.id AS notebookId, n.title AS notebookTitle, n.pageSize AS pageSize " +
            "FROM entries e JOIN sections s ON s.id = e.sectionId JOIN notebooks n ON n.id = s.notebookId " +
            "WHERE e.deleted = 0 AND s.deleted = 0 AND n.deleted = 0 AND n.kind = 'NOTEBOOK' " +
            "ORDER BY n.archived, n.title COLLATE NOCASE, n.id, s.position, s.id, e.position, e.id",
    )
    suspend fun entryChoices(): List<EntryChoice>

    @Query("UPDATE pages SET notebookId = :notebookId, entryId = :entryId, pageIndex = :index WHERE id = :id")
    suspend fun setPagePlace(id: String, notebookId: String, entryId: String, index: Int)

    /** A turned page: its other side up, its background turned along, its remembered view forgotten. */
    @Query(
        "UPDATE pages SET landscape = :landscape, backgroundTurn = :backgroundTurn, viewScale = NULL, viewX = NULL, viewY = NULL, " +
            "updatedAt = :now WHERE id = :id",
    )
    suspend fun setPageTurn(id: String, landscape: Boolean, backgroundTurn: Int, now: Long)
}

@Dao
interface TextNoteDao {
    @Query("SELECT * FROM text_notes WHERE deleted = 0 ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<TextNoteEntity>>

    @Query("SELECT COUNT(*) FROM text_notes WHERE deleted = 0")
    suspend fun countNotes(): Int

    @Query("SELECT * FROM text_notes WHERE id = :id")
    suspend fun get(id: String): TextNoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: TextNoteEntity)

    @Query("UPDATE text_notes SET deleted = 1, deletedAt = :now WHERE id = :id AND deleted = 0")
    suspend fun trash(id: String, now: Long)

    @Query("UPDATE text_notes SET deleted = 0, deletedAt = NULL WHERE id = :id")
    suspend fun untrash(id: String)

    @Query("UPDATE text_notes SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: String, title: String, now: Long)

    @Query("UPDATE text_notes SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("SELECT * FROM text_notes WHERE deleted = 1 AND deletedAt IS NOT NULL")
    suspend fun trashed(): List<TextNoteEntity>

    @Query("SELECT * FROM text_notes WHERE deleted = 1 AND deletedAt IS NOT NULL AND deletedAt < :cutoff")
    suspend fun expired(cutoff: Long): List<TextNoteEntity>

    @Query("DELETE FROM note_blocks WHERE noteId = :id")
    suspend fun deleteBlocksOf(id: String)

    @Query("DELETE FROM text_notes WHERE id = :id")
    suspend fun deleteRow(id: String)

    @Insert
    suspend fun insertBlocks(blocks: List<NoteBlockEntity>)

    @Query("SELECT * FROM note_blocks WHERE noteId = :noteId ORDER BY blockIndex")
    suspend fun blocks(noteId: String): List<NoteBlockEntity>

    @Upsert
    suspend fun upsertBlocks(blocks: List<NoteBlockEntity>)

    @Query("DELETE FROM note_blocks WHERE noteId = :noteId AND id NOT IN (:keep)")
    suspend fun deleteBlocksExcept(noteId: String, keep: List<String>)
}

@Dao
interface SourceRefDao {
    @Insert
    suspend fun insert(ref: SourceRefEntity)

    @Query("SELECT * FROM source_refs WHERE id = :id")
    suspend fun byId(id: String): SourceRefEntity?

    @Query("SELECT * FROM source_refs WHERE noteId = :noteId LIMIT 1")
    suspend fun ofNote(noteId: String): SourceRefEntity?

    @Query(
        "SELECT $CARD_WITH_NOTE_COLUMNS FROM source_refs r JOIN cards c ON c.noteId = r.noteId JOIN notes n ON n.id = c.noteId " +
            "WHERE r.kind = :kind AND r.sourceId = :sourceId AND c.deleted = 0 ORDER BY r.createdAt, c.id",
    )
    fun observeCardsFrom(kind: String, sourceId: String): Flow<List<CardWithNote>>

    @Query("SELECT * FROM source_refs WHERE kind = 'PAGE' AND sourceId = :pageId")
    suspend fun ofPage(pageId: String): List<SourceRefEntity>

    @Query("UPDATE source_refs SET sourceId = :toPage, objectId = :toId WHERE kind = 'PAGE' AND sourceId = :fromPage AND objectId = :fromId")
    suspend fun repoint(fromPage: String, fromId: String, toPage: String, toId: String)

    @Query("UPDATE source_refs SET detached = :detached, suspendedByDetach = :byDetach WHERE id = :id")
    suspend fun setDetached(id: String, detached: Boolean, byDetach: Boolean)

    @Query("UPDATE source_refs SET detached = 1 WHERE kind = 'PAGE' AND sourceId = :pageId")
    suspend fun detachAllOfPage(pageId: String)

    @Query("UPDATE source_refs SET x = :x, y = :y, w = :w, h = :h WHERE id = :id")
    suspend fun setArea(id: String, x: Float, y: Float, w: Float, h: Float)

    @Query("SELECT id FROM pages WHERE notebookId = :notebookId")
    suspend fun pageIdsOf(notebookId: String): List<String>

    /** Suspends or unsuspends the cards of [noteId] that are in the opposite state; returns how many changed. */
    @Query("UPDATE cards SET suspended = :suspended, updatedAt = :now WHERE noteId = :noteId AND suspended = NOT :suspended")
    suspend fun setCardsSuspended(noteId: String, suspended: Boolean, now: Long): Int
}
