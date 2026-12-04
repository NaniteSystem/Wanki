package app.wanki.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Migrations on a real SQLite, validated against the exported schemas (app/schemas). */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), WankiDatabase::class.java)

    @Test
    fun migrate2To3KeepsDataAndFillsCharScores() {
        helper.createDatabase(DB, 2).apply {
            execSQL("INSERT INTO decks VALUES ('d', NULL, 'Kanji', 'ja', 'HANDWRITING', 20, 1, 0)")
            execSQL("INSERT INTO notes VALUES ('n1', 'basic', 'день' || char(31) || '日', '', 1, 0)")
            execSQL("INSERT INTO notes VALUES ('n2', 'basic', 'Япония' || char(31) || '日本', '', 1, 0)")
            // id, noteId, deckId, templateOrd, answerMode, writeFieldOrd, state, step, stability, difficulty, due,
            // lastReview, reps, lapses, seed, updatedAt, deleted
            execSQL("INSERT INTO cards VALUES ('c1', 'n1', 'd', 0, 'HANDWRITING', 1, 'REVIEW', NULL, 3.0, 5.0, 1000, 500, 2, 0, 7, 100, 0)")
            execSQL("INSERT INTO cards VALUES ('c2', 'n2', 'd', 0, 'HANDWRITING', 1, 'REVIEW', NULL, 3.0, 5.0, 1000, 500, 2, 0, 7, 200, 0)")
            // id, cardId, reviewedAt, rating, mode, score, beauty, durationMs, usedHint
            execSQL("INSERT INTO review_logs VALUES ('r1', 'c1', 500, 3, 'HANDWRITING', 88.0, 70.0, 3000, 0)")
            execSQL("INSERT INTO review_logs VALUES ('r2', 'c2', 500, 3, 'HANDWRITING', 90.0, 80.0, 3000, 0)")
            execSQL("INSERT INTO review_logs VALUES ('r3', 'c1', 400, 1, 'CLASSIC', NULL, NULL, 2000, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB, 3, true, WankiDatabase.MIGRATION_2_3)

        db.query("SELECT glyph, language, beauty, reviewLogId, source FROM char_scores").use { c ->
            // only the single-character written answer carries over (a word's beauty is an average)
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("日", c.getString(0))
            assertEquals("ja", c.getString(1))
            assertEquals(70.0, c.getDouble(2), 0.0)
            assertEquals("r1", c.getString(3))
            assertEquals("REVIEW", c.getString(4))
        }
        db.query("SELECT id, position, suspended, buriedUntil FROM cards ORDER BY id").use { c ->
            c.moveToFirst()
            assertEquals(100L, c.getLong(1))
            assertEquals(0, c.getInt(2))
            assertEquals(0L, c.getLong(3))
            c.moveToNext()
            assertEquals(200L, c.getLong(1))
        }
        db.query("SELECT reviewsPerDay, collapsed FROM decks").use { c ->
            c.moveToFirst()
            assertEquals(200, c.getInt(0))
            assertEquals(0, c.getInt(1))
        }
        db.query("SELECT COUNT(*) FROM review_logs WHERE cardState IS NULL").use { c ->
            c.moveToFirst()
            assertEquals(3, c.getInt(0))
        }
    }

    @Test
    fun migrate3To4AddsCatalogColumns() {
        helper.createDatabase(DB4, 3).apply {
            execSQL("INSERT INTO decks (id, parentId, name, language, defaultAnswerMode, newPerDay, updatedAt, deleted, reviewsPerDay, collapsed) VALUES ('d', NULL, 'Kanji', 'ja', 'HANDWRITING', 20, 1, 0, 200, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB4, 4, true, WankiDatabase.MIGRATION_3_4)
        db.query("SELECT name, catalogId, catalogVersion FROM decks").use { c ->
            c.moveToFirst()
            assertEquals("Kanji", c.getString(0))
            assertEquals(true, c.isNull(1))
            assertEquals(true, c.isNull(2))
        }
    }

    @Test
    fun migrate4To5AddsNoteTypes() {
        helper.createDatabase(DB5, 4).close()
        val db = helper.runMigrationsAndValidate(DB5, 5, true, WankiDatabase.MIGRATION_4_5)
        db.execSQL("INSERT INTO note_types VALUES ('anki-1', 'Basic', '[]', '[]', 'STANDARD', '', 0, 0)")
        db.query("SELECT COUNT(*) FROM note_types").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
    }

    @Test
    fun migrate5To6AddsTexts() {
        helper.createDatabase(DB6, 5).close()
        val db = helper.runMigrationsAndValidate(DB6, 6, true, WankiDatabase.MIGRATION_5_6)
        db.execSQL("INSERT INTO texts (id, title, language, kind, schedule, portionSize, active, lastPortionDay, position, createdAt, updatedAt, deleted) VALUES ('t', 'Стих', 'ru', 'POEM', 'FSRS', 4, 1, NULL, 0, 0, 0, 0)")
        db.execSQL("INSERT INTO text_pieces (id, textId, pieceIndex, content, note, learnedAt, state, step, stability, difficulty, due, lastReview, reps, lapses, seed, sabqiLeft, hifzDay, updatedAt) VALUES ('p', 't', 0, 'Строка', '', NULL, 'LEARNING', 0, NULL, NULL, 0, NULL, 0, 0, 1, 0, NULL, 0)")
        db.execSQL("INSERT INTO recitations (id, textId, pieceId, at, part, mode, rating, error, hints, durationMs) VALUES ('r', 't', 'p', 0, 'NEW', 'SELF', 3, 0, 0, 0)")
        db.query("SELECT COUNT(*) FROM recitations").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
    }

    @Test
    fun migrate6To7AddsPageView() {
        helper.createDatabase(DB7, 6).apply {
            execSQL("INSERT INTO pages (id, notebookId, pageIndex, template, date, updatedAt, deleted) VALUES ('p', 'nb', 2, 'LINED', NULL, 5, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB7, 7, true, WankiDatabase.MIGRATION_6_7)
        db.query("SELECT id, pageIndex, template, viewScale, viewX, viewY FROM pages").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("p", c.getString(0))
            assertEquals(2, c.getInt(1))
            assertEquals("LINED", c.getString(2))
            assertEquals(true, c.isNull(3))
            assertEquals(true, c.isNull(4))
            assertEquals(true, c.isNull(5))
        }
    }

    @Test
    fun migrate7To8AddsTypingTables() {
        helper.createDatabase(DB8, 7).apply {
            execSQL(
                "INSERT INTO texts (id, title, language, kind, schedule, portionSize, active, lastPortionDay, position, createdAt, updatedAt, deleted) " +
                    "VALUES ('t', 'T', 'ru', 'POEM', 'FSRS', 4, 1, NULL, 1, 1, 1, 0)",
            )
            execSQL(
                "INSERT INTO text_pieces (id, textId, pieceIndex, content, note, learnedAt, state, step, stability, difficulty, due, lastReview, " +
                    "reps, lapses, seed, sabqiLeft, hifzDay, updatedAt) VALUES ('p', 't', 0, 'a b', '', NULL, 'LEARNING', 0, NULL, NULL, 0, NULL, 0, 0, 7, 0, NULL, 1)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(DB8, 8, true, WankiDatabase.MIGRATION_7_8)
        db.query("SELECT readings FROM texts").use { c -> c.moveToFirst(); assertEquals("", c.getString(0)) }
        db.query("SELECT words FROM text_pieces").use { c -> c.moveToFirst(); assertEquals(true, c.isNull(0)) }
        db.execSQL("INSERT INTO text_word_stats VALUES ('p', 0, 1, 2, 0, 5)")
        db.execSQL("INSERT INTO typing_drafts VALUES ('k', 'x', 'MEMORY', 1, 2, 3)")
        db.query("SELECT (SELECT COUNT(*) FROM text_word_stats), (SELECT COUNT(*) FROM typing_drafts)").use { c ->
            c.moveToFirst()
            assertEquals(1, c.getInt(0))
            assertEquals(1, c.getInt(1))
        }
    }

    @Test
    fun migrate8To9AddsTrashPinAndPageSettings() {
        helper.createDatabase(DB9, 8).apply {
            // id, title, kind, language, template, updatedAt, deleted
            execSQL("INSERT INTO notebooks (id, title, kind, language, template, updatedAt, deleted) VALUES ('nb', 'N', 'NOTEBOOK', 'ru', 'LINED', 500, 0)")
            execSQL("INSERT INTO pages (id, notebookId, pageIndex, template, date, updatedAt, deleted) VALUES ('p1', 'nb', 0, 'LINED', NULL, 5, 0)")
            execSQL("INSERT INTO pages (id, notebookId, pageIndex, template, date, updatedAt, deleted) VALUES ('p2', 'nb', 1, 'LINED', NULL, 6, 1)")
            execSQL("INSERT INTO text_notes (id, title, body, updatedAt, deleted) VALUES ('t1', 'live', 'x', 700, 0)")
            execSQL("INSERT INTO text_notes (id, title, body, updatedAt, deleted) VALUES ('t2', 'gone', 'y', 800, 1)")
            close()
        }
        val before = System.currentTimeMillis()
        val db = helper.runMigrationsAndValidate(DB9, 9, true, WankiDatabase.MIGRATION_8_9)
        val after = System.currentTimeMillis()
        db.query("SELECT pinned, createdAt, deletedAt, pageSize, landscape FROM notebooks").use { c ->
            c.moveToFirst()
            assertEquals(0, c.getInt(0))
            assertEquals(500L, c.getLong(1))
            assertEquals(true, c.isNull(2))
            assertEquals("A4", c.getString(3))
            assertEquals(0, c.getInt(4))
        }
        db.query("SELECT id, deletedAt, landscape FROM pages ORDER BY id").use { c ->
            c.moveToFirst()
            assertEquals(true, c.isNull(1))
            assertEquals(0, c.getInt(2))
            c.moveToNext()
            assertEquals(true, c.getLong(1) in before..after)
        }
        db.query("SELECT id, pinned, createdAt, updatedAt, deletedAt FROM text_notes ORDER BY id").use { c ->
            c.moveToFirst()
            assertEquals(0, c.getInt(1))
            assertEquals(c.getLong(3), c.getLong(2))
            assertEquals(true, c.isNull(4))
            c.moveToNext()
            assertEquals(800L, c.getLong(2))
            assertEquals(true, c.getLong(4) in before..after)
        }
    }

    @Test
    fun migrate9To10AddsObjectsLinesAndBackground() {
        helper.createDatabase(DB10, 9).apply {
            execSQL("INSERT INTO notebooks (id, title, kind, language, template, updatedAt, deleted, pinned, createdAt, pageSize, landscape) VALUES ('nb', 'N', 'NOTEBOOK', 'ru', 'LINED', 500, 0, 0, 500, 'A4', 0)")
            execSQL("INSERT INTO pages (id, notebookId, pageIndex, template, date, updatedAt, deleted, landscape) VALUES ('p1', 'nb', 0, 'LINED', NULL, 5, 0, 0)")
            execSQL("INSERT INTO page_ink (pageId, strokes, recognizedText, recognizedAt, updatedAt) VALUES ('p1', X'0102', 'hello', 7, 8)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB10, 10, true, WankiDatabase.MIGRATION_9_10)
        fun count(sql: String) = db.query(sql).use { it.moveToFirst(); it.getInt(0) }
        assertEquals(0, count("SELECT COUNT(*) FROM page_objects"))
        assertEquals(0, count("SELECT COUNT(*) FROM page_lines"))
        db.query("SELECT backgroundMedia, backgroundPage FROM pages").use { c ->
            c.moveToFirst()
            assertEquals(true, c.isNull(0))
            assertEquals(true, c.isNull(1))
        }
        db.query("SELECT length(strokes), recognizedText, recognizedAt FROM page_ink").use { c ->
            c.moveToFirst()
            assertEquals(2, c.getInt(0))
            assertEquals("hello", c.getString(1))
            assertEquals(7L, c.getLong(2))
        }
        db.query("SELECT pageSize FROM notebooks").use { c ->
            c.moveToFirst()
            assertEquals("A4", c.getString(0))
        }
    }

    @Test
    fun migrate10To11AddsSourceRefs() {
        helper.createDatabase(DB11, 10).apply {
            execSQL("INSERT INTO page_objects (id, pageId, kind, x, y, w, h, rotation, z, text, color, textSize, media, updatedAt) VALUES ('o1', 'p1', 'TEXT', 1, 2, 3, 4, 0, 0, 'hi', 0, 32, NULL, 9)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB11, 11, true, WankiDatabase.MIGRATION_10_11)
        fun count(sql: String) = db.query(sql).use { it.moveToFirst(); it.getInt(0) }
        assertEquals(0, count("SELECT COUNT(*) FROM source_refs"))
        db.execSQL("INSERT INTO source_refs (id, noteId, kind, sourceId, linked, detached, createdAt, suspendedByDetach) VALUES ('r', 'n', 'PAGE', 'p1', 1, 0, 5, 0)")
        assertEquals(1, count("SELECT COUNT(*) FROM source_refs"))
        db.query("SELECT text FROM page_objects WHERE id = 'o1'").use { c ->
            c.moveToFirst()
            assertEquals("hi", c.getString(0))
        }
    }

    @Test
    fun migrate11To12GivesNotebooksASectionAndAnEntry() {
        val created = 1_764_700_000_000L
        helper.createDatabase(DB12, 11).apply {
            fun notebook(id: String, kind: String, deleted: Int = 0) = execSQL(
                "INSERT INTO notebooks (id, title, kind, language, template, updatedAt, deleted, pinned, createdAt, deletedAt, pageSize, landscape) " +
                    "VALUES ('$id', 'Матан $id', '$kind', 'ru', 'GRID', 900, $deleted, 1, $created, ${if (deleted == 1) "950" else "NULL"}, 'A5', 0)",
            )
            fun page(id: String, notebook: String, index: Int, deleted: Int = 0, date: String = "NULL") = execSQL(
                "INSERT INTO pages (id, notebookId, pageIndex, template, date, updatedAt, deleted, landscape) VALUES ('$id', '$notebook', $index, 'LINED', $date, 5, $deleted, 0)",
            )
            notebook("nb", "NOTEBOOK")
            notebook("gone", "NOTEBOOK", deleted = 1)
            notebook("diary", "DIARY")
            notebook("board", "BOARD")
            // the ids are not in page order, so the order can only come from pageIndex
            page("c", "nb", 0); page("a", "nb", 1); page("b", "nb", 2); page("x", "nb", 2, deleted = 1)
            page("g", "gone", 0)
            page("d", "diary", 20_000, date = "20000")
            page("o", "board", 0)
            execSQL("INSERT INTO page_ink (pageId, strokes, recognizedText, recognizedAt, updatedAt) VALUES ('a', X'010203', 'предел', 7, 8)")
            execSQL("INSERT INTO page_objects (id, pageId, kind, x, y, w, h, rotation, z, text, color, textSize, media, updatedAt) VALUES ('m1', 'a', 'MASK', 1, 2, 3, 4, 0, 0, '', 0, 32, NULL, 9)")
            execSQL("INSERT INTO page_lines (pageId, lineKey, lineIndex, `left`, top, `right`, bottom, recognized, corrected, updatedAt) VALUES ('a', 11, 0, 0, 0, 1, 1, 'предел', NULL, 1)")
            execSQL("INSERT INTO source_refs (id, noteId, kind, sourceId, objectId, linked, detached, createdAt, suspendedByDetach) VALUES ('r', 'n', 'PAGE', 'a', 'm1', 1, 0, 5, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB12, 12, true, WankiDatabase.MIGRATION_11_12)
        fun rows(sql: String): List<List<String?>> = db.query(sql).use { c ->
            buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
        }
        // one section and one entry per notebook (the trashed one too), nothing for the diary and the board
        assertEquals(listOf(listOf("gone", "Записи"), listOf("nb", "Записи")), rows("SELECT notebookId, title FROM sections ORDER BY notebookId"))
        assertEquals(
            listOf(listOf("nb", "Матан nb", null, "0", "0", "$created", "900")),
            rows("SELECT s.notebookId, e.title, e.number, e.position, e.autoTitle, e.createdAt, e.updatedAt FROM entries e JOIN sections s ON s.id = e.sectionId WHERE s.notebookId = 'nb'"),
        )
        assertEquals("2", rows("SELECT COUNT(*) FROM entries")[0][0])
        val day = java.time.Instant.ofEpochMilli(created).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
        assertEquals("$day", rows("SELECT e.date FROM entries e JOIN sections s ON s.id = e.sectionId WHERE s.notebookId = 'nb'")[0][0])
        // the pages keep their order and all are in that entry
        val order = "SELECT p.id FROM pages p JOIN entries e ON e.id = p.entryId JOIN sections s ON s.id = e.sectionId WHERE s.notebookId = 'nb' AND p.deleted = 0 ORDER BY p.pageIndex"
        assertEquals(listOf("c", "a", "b"), rows(order).map { it[0] })
        assertEquals("1", rows("SELECT COUNT(DISTINCT entryId) FROM pages WHERE notebookId = 'nb'")[0][0])
        assertEquals(listOf(null, null), rows("SELECT entryId FROM pages WHERE id IN ('d', 'o')").map { it[0] })
        // strokes, lines, masks and the cards' sources are as they were
        assertEquals(listOf(listOf("3", "предел")), rows("SELECT length(strokes), recognizedText FROM page_ink"))
        assertEquals(listOf(listOf("a", "предел")), rows("SELECT pageId, recognized FROM page_lines"))
        assertEquals(listOf(listOf("a", "m1")), rows("SELECT sourceId, objectId FROM source_refs"))
        assertEquals(listOf(listOf("a", "MASK")), rows("SELECT pageId, kind FROM page_objects"))
        assertEquals(listOf("", "", null, "", "0", "1", "A5"), rows("SELECT color, icon, cover, term, archived, pinned, pageSize FROM notebooks WHERE id = 'nb'")[0])
    }

    @Test
    fun migrate12To13ShowsEveryNotebookAsAFeed() {
        helper.createDatabase(DB13, 12).apply {
            for ((id, kind) in listOf("nb" to "NOTEBOOK", "gone" to "NOTEBOOK", "diary" to "DIARY", "board" to "BOARD")) execSQL(
                "INSERT INTO notebooks (id, title, kind, language, template, updatedAt, deleted, pinned, createdAt, deletedAt, pageSize, landscape, color, icon, cover, term, archived) " +
                    "VALUES ('$id', 'Матан', '$kind', 'ru', 'GRID', 900, ${if (id == "gone") 1 else 0}, 1, 800, NULL, 'ENDLESS', 1, 'BLUE', 'BOOK', 'builtin:GRID', '1 курс', 1)",
            )
            execSQL("INSERT INTO sections (id, notebookId, title, color, position, deleted) VALUES ('s', 'nb', 'Лекции', 'BLUE', 0, 0)")
            execSQL("INSERT INTO entries (id, sectionId, title, date, number, position, createdAt, updatedAt, autoTitle, deleted) VALUES ('e', 's', 'Лекция 1', 20000, 1, 0, 5, 6, 1, 0)")
            execSQL("INSERT INTO pages (id, notebookId, pageIndex, template, updatedAt, deleted, landscape, entryId, viewScale, viewX, viewY) VALUES ('p', 'nb', 0, 'LINED', 5, 0, 1, 'e', 2, -3, -4)")
            execSQL("INSERT INTO page_ink (pageId, strokes, recognizedText, recognizedAt, updatedAt) VALUES ('p', X'010203', 'предел', 7, 8)")
            execSQL("INSERT INTO page_objects (id, pageId, kind, x, y, w, h, rotation, z, text, color, textSize, media, updatedAt) VALUES ('m1', 'p', 'MASK', 1, 2, 3, 4, 0, 0, '', 0, 32, NULL, 9)")
            execSQL("INSERT INTO source_refs (id, noteId, kind, sourceId, objectId, linked, detached, createdAt, suspendedByDetach) VALUES ('r', 'n', 'PAGE', 'p', 'm1', 1, 0, 5, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB13, 13, true, WankiDatabase.MIGRATION_12_13)
        fun rows(sql: String): List<List<String?>> = db.query(sql).use { c ->
            buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
        }
        assertEquals(List(4) { listOf("FEED") }, rows("SELECT pageMode FROM notebooks"))
        // everything else is as it was
        assertEquals(
            listOf("Матан", "900", "ENDLESS", "1", "BLUE", "BOOK", "builtin:GRID", "1 курс", "1"),
            rows("SELECT title, updatedAt, pageSize, landscape, color, icon, cover, term, archived FROM notebooks WHERE id = 'nb'")[0],
        )
        assertEquals(listOf(listOf("p", "e", "1", "2")), rows("SELECT id, entryId, landscape, CAST(viewScale AS INTEGER) FROM pages"))
        assertEquals(listOf(listOf("3", "предел")), rows("SELECT length(strokes), recognizedText FROM page_ink"))
        assertEquals(listOf(listOf("p", "m1")), rows("SELECT sourceId, objectId FROM source_refs"))
        assertEquals(listOf(listOf("m1", "MASK")), rows("SELECT id, kind FROM page_objects"))
    }

    @Test
    fun migrate13To14AddsBookmarksAndOutlineAndKeepsPages() {
        helper.createDatabase(DB14, 13).apply {
            execSQL(
                "INSERT INTO notebooks (id, title, kind, language, template, updatedAt, deleted, pinned, createdAt, deletedAt, pageSize, landscape, color, icon, cover, term, archived, pageMode) " +
                    "VALUES ('nb', 'Матан', 'NOTEBOOK', 'ru', 'GRID', 900, 0, 1, 800, NULL, 'A4', 0, 'BLUE', 'BOOK', '', '', 0, 'SINGLE')",
            )
            execSQL("INSERT INTO sections (id, notebookId, title, color, position, deleted) VALUES ('s', 'nb', 'Лекции', 'BLUE', 0, 0)")
            execSQL("INSERT INTO entries (id, sectionId, title, date, number, position, createdAt, updatedAt, autoTitle, deleted) VALUES ('e', 's', 'Лекция 1', 20000, 1, 0, 5, 6, 1, 0)")
            execSQL("INSERT INTO pages (id, notebookId, pageIndex, template, updatedAt, deleted, landscape, entryId, viewScale, viewX, viewY, backgroundMedia, backgroundPage) VALUES ('p', 'nb', 0, 'LINED', 5, 0, 1, 'e', 2, -3, -4, 'page-x.pdf', 3)")
            execSQL("INSERT INTO page_ink (pageId, strokes, recognizedText, recognizedAt, updatedAt) VALUES ('p', X'010203', 'предел', 7, 8)")
            execSQL("INSERT INTO page_objects (id, pageId, kind, x, y, w, h, rotation, z, text, color, textSize, media, updatedAt) VALUES ('m1', 'p', 'MASK', 1, 2, 3, 4, 0, 0, '', 0, 32, NULL, 9)")
            execSQL("INSERT INTO source_refs (id, noteId, kind, sourceId, objectId, linked, detached, createdAt, suspendedByDetach) VALUES ('r', 'n', 'PAGE', 'p', 'm1', 1, 0, 5, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB14, 14, true, WankiDatabase.MIGRATION_13_14)
        fun rows(sql: String): List<List<String?>> = db.query(sql).use { c ->
            buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
        }
        assertEquals(listOf(listOf("0", "0")), rows("SELECT (SELECT COUNT(*) FROM bookmarks), (SELECT COUNT(*) FROM outline_items)"))
        assertEquals(
            listOf(listOf("p", "e", "LINED", "1", "2", "page-x.pdf", "3", "0")),
            rows("SELECT id, entryId, template, landscape, CAST(viewScale AS INTEGER), backgroundMedia, backgroundPage, backgroundTurn FROM pages"),
        )
        assertEquals("SINGLE", rows("SELECT pageMode FROM notebooks")[0][0])
        assertEquals(listOf(listOf("3", "предел")), rows("SELECT length(strokes), recognizedText FROM page_ink"))
        assertEquals(listOf(listOf("p", "m1")), rows("SELECT sourceId, objectId FROM source_refs"))
        assertEquals(listOf(listOf("m1", "MASK")), rows("SELECT id, kind FROM page_objects"))
    }

    @Test
    fun migrate14To15LeavesEverythingWritable() {
        helper.createDatabase(DB15, 14).apply {
            execSQL(
                "INSERT INTO notebooks (id, title, kind, language, template, updatedAt, deleted, pinned, createdAt, deletedAt, pageSize, landscape, color, icon, cover, term, archived, pageMode) " +
                    "VALUES ('nb', 'Матан', 'NOTEBOOK', 'ru', 'GRID', 900, 0, 1, 800, NULL, 'A4', 0, 'BLUE', 'BOOK', '', '1 курс', 0, 'SINGLE')",
            )
            execSQL("INSERT INTO sections (id, notebookId, title, color, position, deleted) VALUES ('s', 'nb', 'Лекции', 'BLUE', 0, 0)")
            execSQL("INSERT INTO entries (id, sectionId, title, date, number, position, createdAt, updatedAt, autoTitle, deleted) VALUES ('e', 's', 'Лекция 1', 20000, 1, 0, 5, 6, 1, 0)")
            execSQL("INSERT INTO pages (id, notebookId, pageIndex, template, updatedAt, deleted, landscape, entryId, viewScale, viewX, viewY, backgroundTurn) VALUES ('p', 'nb', 0, 'LINED', 5, 0, 1, 'e', 2, -3, -4, 1)")
            execSQL("INSERT INTO page_ink (pageId, strokes, recognizedText, recognizedAt, updatedAt) VALUES ('p', X'010203', 'предел', 7, 8)")
            execSQL("INSERT INTO page_objects (id, pageId, kind, x, y, w, h, rotation, z, text, color, textSize, media, updatedAt) VALUES ('m1', 'p', 'MASK', 1, 2, 3, 4, 0, 0, '', 0, 32, NULL, 9)")
            execSQL("INSERT INTO source_refs (id, noteId, kind, sourceId, objectId, linked, detached, createdAt, suspendedByDetach) VALUES ('r', 'n', 'PAGE', 'p', 'm1', 1, 0, 5, 0)")
            execSQL("INSERT INTO bookmarks (pageId, title, color, createdAt) VALUES ('p', 'Теорема', 'RED', 5)")
            execSQL("INSERT INTO outline_items (id, pageId, title, level, position, collapsed, createdAt) VALUES ('o', 'p', 'Пределы', 1, 0, 0, 5)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB15, 15, true, WankiDatabase.MIGRATION_14_15)
        fun rows(sql: String): List<List<String?>> = db.query(sql).use { c ->
            buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
        }
        assertEquals(listOf(listOf("Матан", "900", "1 курс", "SINGLE", "0")), rows("SELECT title, updatedAt, term, pageMode, readOnly FROM notebooks"))
        assertEquals(listOf(listOf("e", "Лекция 1", "20000", "1", "0")), rows("SELECT id, title, date, number, readOnly FROM entries"))
        assertEquals(listOf(listOf("p", "e", "1", "1")), rows("SELECT id, entryId, landscape, backgroundTurn FROM pages"))
        assertEquals(listOf(listOf("3", "предел")), rows("SELECT length(strokes), recognizedText FROM page_ink"))
        assertEquals(listOf(listOf("p", "m1")), rows("SELECT sourceId, objectId FROM source_refs"))
        assertEquals(listOf(listOf("m1", "MASK")), rows("SELECT id, kind FROM page_objects"))
        assertEquals(listOf(listOf("Теорема", "Пределы")), rows("SELECT b.title, o.title FROM bookmarks b JOIN outline_items o ON o.pageId = b.pageId"))
    }

    @Test
    fun migrate15To16KeepsTextBlocksPlain() {
        helper.createDatabase(DB16, 15).apply {
            execSQL(
                "INSERT INTO notebooks (id, title, kind, language, template, updatedAt, deleted, pinned, createdAt, deletedAt, pageSize, landscape, color, icon, cover, term, archived, pageMode, readOnly) " +
                    "VALUES ('nb', 'Матан', 'NOTEBOOK', 'ru', 'GRID', 900, 0, 1, 800, NULL, 'A4', 0, 'BLUE', 'BOOK', '', '1 курс', 0, 'FEED', 0)",
            )
            execSQL("INSERT INTO pages (id, notebookId, pageIndex, template, updatedAt, deleted, landscape, entryId, viewScale, viewX, viewY, backgroundTurn) VALUES ('p', 'nb', 0, 'LINED', 5, 0, 0, NULL, 1, 0, 0, 0)")
            execSQL("INSERT INTO page_ink (pageId, strokes, recognizedText, recognizedAt, updatedAt) VALUES ('p', X'010203', 'предел', 7, 8)")
            execSQL("INSERT INTO page_objects (id, pageId, kind, x, y, w, h, rotation, z, text, color, textSize, media, updatedAt) VALUES ('t1', 'p', 'TEXT', 1, 2, 300, 40, 0, 0, 'Теорема Коши', -16777216, 32, NULL, 9)")
            execSQL("INSERT INTO page_objects (id, pageId, kind, x, y, w, h, rotation, z, text, color, textSize, media, updatedAt) VALUES ('m1', 'p', 'MASK', 1, 2, 3, 4, 0, 1, '', 0, 32, NULL, 9)")
            execSQL("INSERT INTO source_refs (id, noteId, kind, sourceId, objectId, linked, detached, createdAt, suspendedByDetach) VALUES ('r', 'n', 'PAGE', 'p', 'm1', 1, 0, 5, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB16, 16, true, WankiDatabase.MIGRATION_15_16)
        fun rows(sql: String): List<List<String?>> = db.query(sql).use { c ->
            buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
        }
        assertEquals(
            listOf(listOf("m1", "MASK", "", null), listOf("t1", "TEXT", "Теорема Коши", null)),
            rows("SELECT id, kind, text, rich FROM page_objects ORDER BY id"),
        )
        assertEquals(listOf(listOf("3", "предел")), rows("SELECT length(strokes), recognizedText FROM page_ink"))
        assertEquals(listOf(listOf("p", "m1")), rows("SELECT sourceId, objectId FROM source_refs"))
    }

    @Test
    fun migrate16To17AddsMarginsAndPageTexts() {
        helper.createDatabase(DB17, 16).apply {
            execSQL(
                "INSERT INTO notebooks (id, title, kind, language, template, updatedAt, deleted, pinned, createdAt, deletedAt, pageSize, landscape, color, icon, cover, term, archived, pageMode, readOnly) " +
                    "VALUES ('nb', 'Матан', 'NOTEBOOK', 'ru', 'GRID', 900, 0, 1, 800, NULL, 'A4', 0, 'BLUE', 'BOOK', '', '1 курс', 0, 'FEED', 0)",
            )
            execSQL(
                "INSERT INTO pages (id, notebookId, pageIndex, template, updatedAt, deleted, landscape, entryId, viewScale, viewX, viewY, backgroundTurn, backgroundMedia, backgroundPage) " +
                    "VALUES ('p', 'nb', 0, 'BLANK', 5, 0, 0, NULL, 1, 0, 0, 1, 'page-a.pdf', 2)",
            )
            execSQL("INSERT INTO page_ink (pageId, strokes, recognizedText, recognizedAt, updatedAt) VALUES ('p', X'010203', 'предел', 7, 8)")
            execSQL("INSERT INTO page_objects (id, pageId, kind, x, y, w, h, rotation, z, text, color, textSize, media, updatedAt, rich) VALUES ('m1', 'p', 'MASK', 1, 2, 3, 4, 0, 1, '', 0, 32, NULL, 9, NULL)")
            execSQL("INSERT INTO source_refs (id, noteId, kind, sourceId, objectId, linked, detached, createdAt, suspendedByDetach) VALUES ('r', 'n', 'PAGE', 'p', 'm1', 1, 0, 5, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB17, 17, true, WankiDatabase.MIGRATION_16_17)
        fun rows(sql: String): List<List<String?>> = db.query(sql).use { c ->
            buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
        }
        assertEquals(
            listOf(listOf("p", "page-a.pdf", "2", "1", "0.0", "0.0")),
            rows("SELECT id, backgroundMedia, backgroundPage, backgroundTurn, marginRight, marginBottom FROM pages"),
        )
        assertEquals(listOf(listOf("3", "предел")), rows("SELECT length(strokes), recognizedText FROM page_ink"))
        assertEquals(listOf(listOf("p", "m1")), rows("SELECT sourceId, objectId FROM source_refs"))
        assertEquals(listOf(listOf("0")), rows("SELECT COUNT(*) FROM page_texts"))
        db.execSQL("INSERT INTO page_texts (pageId, source, media, mediaPage, method, lines, text, updatedAt) VALUES ('p', 'bg', 'page-a.pdf', 2, 'PDF', '1', 'Лемма', 1)")
        assertEquals(listOf(listOf("Лемма")), rows("SELECT text FROM page_texts WHERE pageId = 'p'"))
    }

    @Test
    fun migrate17To18AddsQuickNotesAndTimetables() {
        helper.createDatabase(DB18, 17).apply {
            execSQL(
                "INSERT INTO notebooks (id, title, kind, language, template, updatedAt, deleted, pinned, createdAt, deletedAt, pageSize, landscape, color, icon, cover, term, archived, pageMode, readOnly) " +
                    "VALUES ('nb', 'Матан', 'NOTEBOOK', 'ru', 'GRID', 900, 0, 1, 800, NULL, 'A4', 0, 'BLUE', 'BOOK', '', '1 курс', 0, 'FEED', 1)",
            )
            execSQL(
                "INSERT INTO pages (id, notebookId, pageIndex, template, updatedAt, deleted, landscape, entryId, viewScale, viewX, viewY, backgroundTurn, backgroundMedia, backgroundPage, marginRight, marginBottom) " +
                    "VALUES ('p', 'nb', 0, 'BLANK', 5, 0, 0, NULL, 1, 0, 0, 0, NULL, 0, 12.5, 0)",
            )
            execSQL("INSERT INTO page_ink (pageId, strokes, recognizedText, recognizedAt, updatedAt) VALUES ('p', X'0A0B', 'ряд', 7, 8)")
            execSQL("INSERT INTO source_refs (id, noteId, kind, sourceId, objectId, linked, detached, createdAt, suspendedByDetach) VALUES ('r', 'n', 'PAGE', 'p', NULL, 0, 0, 5, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB18, 18, true, WankiDatabase.MIGRATION_17_18)
        fun rows(sql: String): List<List<String?>> = db.query(sql).use { c ->
            buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
        }
        assertEquals(listOf(listOf("Матан", "1", "0", "")), rows("SELECT title, readOnly, quick, schedule FROM notebooks"))
        assertEquals(listOf(listOf("2", "ряд")), rows("SELECT length(strokes), recognizedText FROM page_ink"))
        assertEquals(listOf(listOf("12.5")), rows("SELECT marginRight FROM pages"))
        assertEquals(listOf(listOf("p")), rows("SELECT sourceId FROM source_refs"))
        db.execSQL("UPDATE notebooks SET schedule = '1 08:30 10:00' WHERE id = 'nb'")
        assertEquals(listOf(listOf("1 08:30 10:00")), rows("SELECT schedule FROM notebooks"))
    }

    private companion object {
        const val DB18 = "migration-test-18"
        const val DB17 = "migration-test-17"
        const val DB16 = "migration-test-16"
        const val DB15 = "migration-test-15"
        const val DB14 = "migration-test-14"
        const val DB13 = "migration-test-13"
        const val DB12 = "migration-test-12"
        const val DB11 = "migration-test-11"
        const val DB10 = "migration-test-10"
        const val DB9 = "migration-test-9"
        const val DB8 = "migration-test-8"
        const val DB7 = "migration-test-7"
        const val DB6 = "migration-test-6"
        const val DB5 = "migration-test-5"
        const val DB4 = "migration-test-4"
        const val DB = "migration-test"
    }
}
