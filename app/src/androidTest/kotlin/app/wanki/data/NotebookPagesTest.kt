package app.wanki.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import app.wanki.ink.InkBrush
import app.wanki.ink.InkCodec
import app.wanki.ink.InkDrawing
import app.wanki.ink.InkPoint
import app.wanki.ink.InkRect
import app.wanki.ink.InkStroke
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Work with whole pages (each with its undo), bookmarks and tables of contents. */
class NotebookPagesTest {
    private lateinit var db: WankiDatabase
    private lateinit var repo: Repository
    private val pages get() = repo.notebookPages

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, WankiDatabase::class.java).build()
        repo = Repository(db)
    }

    @After
    fun close() = db.close()

    private fun run(block: suspend () -> Unit) = runBlocking { block() }

    /** A notebook with one entry of [n] pages. */
    private suspend fun notebook(n: Int, title: String = "Матан", size: PageSize = PageSize.A4): NotebookEntity =
        repo.createNotebook(title, PageTemplate.GRID, "ru", size).also { nb -> repeat(n - 1) { repo.addPage(nb) } }

    private suspend fun entry(nb: NotebookEntity) = repo.entries(repo.sections(nb.id).first().id).first().id
    private suspend fun ids(nb: NotebookEntity) = repo.pages(nb.id).map { it.id }
    private suspend fun page(id: String) = repo.page(id)!!

    private fun stroke(y: Float = 200f) = InkStroke((0..10).map { InkPoint(100f + it * 10f, y, it * 10L) }, brush = InkBrush(size = 4f, color = 0xFF000000.toInt()))

    private fun mask(id: String, page: String) = PageObjectEntity(id = id, pageId = page, kind = "MASK", x = 100f, y = 200f, w = 300f, h = 40f, updatedAt = 1)

    /** A linked card of tape «[maskId]» on page [id], with its area. */
    private suspend fun maskCard(id: String, maskId: String): CardEntity {
        repo.savePageObjects(page(id), listOf(mask(maskId, id)))
        val deck = repo.createDeck("D", "ru", AnswerMode.CLASSIC)
        val ref = SourceRefEntity(noteId = "", kind = SourceKind.PAGE.name, sourceId = id, objectId = maskId, x = 100f, y = 200f, w = 300f, h = 40f, linked = true, createdAt = 1)
        return repo.addCardFromSource(deck.id, "q", "a", AnswerMode.CLASSIC, ref)
    }

    private suspend fun assertLinked(card: CardEntity, pageId: String) {
        val ref = repo.sourceOf(card.noteId)!!
        assertEquals(pageId, ref.sourceId)
        assertFalse(ref.detached)
        assertFalse(repo.card(card.id)!!.card.suspended)
    }

    // --- pages -------------------------------------------------------------------------------

    @Test
    fun insertAndUndo() = run {
        val nb = notebook(2)
        val (a, b) = ids(nb)
        val u = pages.insert(entry(nb), 1)
        val now = ids(nb)
        assertEquals(listOf(a, now[1], b), now)
        assertEquals(PageTemplate.GRID.name, page(now[1]).template)
        pages.undo(u)
        assertEquals(listOf(a, b), ids(nb))
        assertNull(repo.page(now[1]))
    }

    @Test
    fun undoneInsertKeepsWhatWasWrittenInTheTrash() = run {
        val nb = notebook(1)
        val u = pages.insert(entry(nb), 1)
        val made = ids(nb)[1]
        Thread.sleep(5)
        repo.saveInk(page(made), listOf(stroke()))
        pages.undo(u)
        assertEquals(1, ids(nb).size)
        assertTrue(page(made).deleted)
        assertEquals(1, repo.loadInk(made).size)
    }

    @Test
    fun duplicateSeveral() = run {
        val nb = notebook(4)
        val (a, b, c, d) = ids(nb)
        repo.saveInk(page(a), listOf(stroke()))
        val card = maskCard(c, "m")
        pages.setBookmark(a, "Начало", SubjectColor.BLUE)
        pages.addOutlineItem(a, "Глава", 1, null)
        val u = pages.duplicate(setOf(c, a))
        val now = ids(nb)
        assertEquals(listOf(a, b, c), now.take(3))
        assertEquals(d, now.last())
        assertEquals(6, now.size)
        assertEquals(1, repo.loadInk(now[3]).size)
        // the card stays with its page, the copy has its own tape; marks are not repeated within an entry
        assertEquals(1, repo.pageObjects(now[4]).size)
        assertTrue(repo.pageObjects(now[4]).single().id != "m")
        assertLinked(card, c)
        assertNull(pages.bookmark(now[3]))
        assertEquals(1, pages.outline(entry(nb)).size)
        pages.undo(u)
        assertEquals(listOf(a, b, c, d), ids(nb))
        assertLinked(card, c)
    }

    @Test
    fun trashSeveralAndUndo() = run {
        val nb = notebook(4)
        val (a, b, c, d) = ids(nb)
        val card = maskCard(b, "m")
        pages.setBookmark(b, "", SubjectColor.RED)
        pages.addOutlineItem(b, "Предел", 1, null)
        val u = pages.trash(setOf(b, d))
        assertEquals(listOf(a, c), ids(nb))
        assertEquals(2, repo.trash().size)
        assertTrue(pages.observeBookmarks(nb.id).first().isEmpty())
        assertTrue(pages.outline(entry(nb)).isEmpty())
        pages.undo(u)
        assertEquals(listOf(a, b, c, d), ids(nb))
        assertEquals(1, pages.observeBookmarks(nb.id).first().size)
        assertEquals(1, pages.outline(entry(nb)).size)
        assertLinked(card, b)
        // the last page of an entry stays
        assertTrue(runCatching { pages.trash(listOf(a, b, c, d)) }.exceptionOrNull() is IllegalStateException)
        assertEquals(4, ids(nb).size)
    }

    @Test
    fun reorderAndUndo() = run {
        val nb = notebook(3)
        val (a, b, c) = ids(nb)
        val u = pages.reorder(entry(nb), listOf(c, a, b))
        assertEquals(listOf(c, a, b), ids(nb))
        // a page added meanwhile stays after the one it follows
        val added = repo.insertPage(entry(nb), 1).id
        pages.undo(u)
        assertEquals(listOf(a, b, c, added), ids(nb))
    }

    @Test
    fun paperChangesWithoutTouchingWhatIsOnIt() = run {
        val nb = notebook(2)
        val (a, b) = ids(nb)
        repo.saveInk(page(a), listOf(stroke()))
        repo.setPageTemplate(page(b), PageTemplate.LINED)
        val card = maskCard(a, "m")
        val u = pages.setTemplate(listOf(a, b), PageTemplate.CORNELL)
        assertEquals(List(2) { "CORNELL" }, repo.pages(nb.id).map { it.template })
        assertEquals(1, repo.loadInk(a).size)
        assertLinked(card, a)
        pages.undo(u)
        assertEquals(listOf("GRID", "LINED"), repo.pages(nb.id).map { it.template })
    }

    // --- between entries ---------------------------------------------------------------------

    @Test
    fun moveToAnotherNotebookKeepsSourcesMarksAndInk() = run {
        val from = notebook(3, "А")
        val to = notebook(1, "Б")
        val (a, b, c) = ids(from)
        val t = ids(to).single()
        repo.saveInk(page(b), listOf(stroke()))
        repo.saveLines(b, listOf(PageLineEntity(b, 7L, 0, 0f, 0f, 1f, 1f, "предел", "пределы", 1)))
        val card = maskCard(b, "m")
        pages.setBookmark(b, "Предел", SubjectColor.GREEN)
        pages.addOutlineItem(a, "А", 1, null)
        pages.addOutlineItem(b, "Предел", 2, InkRect(10f, 20f, 110f, 60f))
        pages.addOutlineItem(t, "Б", 1, null)

        val u = pages.move(setOf(c, b), entry(to))
        assertEquals(listOf(a), ids(from))
        assertEquals(listOf(t, b, c), ids(to))
        assertEquals(listOf(0, 1, 2), repo.pages(to.id).map { it.pageIndex })
        assertEquals(to.id to entry(to), page(b).let { it.notebookId to it.entryId })
        assertEquals(1, repo.loadInk(b).size)
        assertEquals("пределы", repo.pageLines(b).single().corrected)
        assertLinked(card, b)
        assertEquals(listOf(card.id), repo.observeCardsFrom(SourceKind.PAGE, b).first().map { it.card.id })
        assertEquals("m", repo.pageObjects(b).single().id)
        assertTrue(pages.observeBookmarks(from.id).first().isEmpty())
        assertEquals("Предел" to 1, pages.observeBookmarks(to.id).first().single().let { it.bookmark.title to it.pageIndex })
        assertEquals(listOf("А"), pages.outline(entry(from)).map { it.item.title })
        assertEquals(listOf("Б" to 0, "Предел" to 1), pages.outline(entry(to)).map { it.item.title to it.pageIndex })
        // a search in the target finds it
        assertEquals(to.id, repo.searchPages("пределы").single().notebookId)

        pages.undo(u)
        assertEquals(listOf(a, b, c), ids(from))
        assertEquals(listOf(t), ids(to))
        assertLinked(card, b)
        assertEquals(listOf("А", "Предел"), pages.outline(entry(from)).map { it.item.title })
        assertEquals(listOf("Б"), pages.outline(entry(to)).map { it.item.title })
        assertEquals(1, pages.observeBookmarks(from.id).first().size)
    }

    @Test
    fun anEntryAllPagesLeftGetsABlankOne() = run {
        val from = notebook(2, "А")
        val to = notebook(1, "Б")
        val (a, b) = ids(from)
        val u = pages.move(listOf(a, b), entry(to))
        val blank = ids(from).single()
        assertTrue(blank != a && blank != b)
        assertEquals(3, ids(to).size)
        pages.undo(u)
        assertEquals(listOf(a, b), ids(from))
        assertNull(repo.page(blank))
        assertEquals(1, ids(to).size)
    }

    @Test
    fun copyToAnotherNotebookLeavesCardsWithTheOriginal() = run {
        val from = notebook(2, "А")
        val to = notebook(1, "Б")
        val (a, b) = ids(from)
        repo.saveInk(page(a), listOf(stroke()))
        val card = maskCard(a, "m")
        pages.addOutlineItem(a, "Глава", 2, InkRect(1f, 2f, 3f, 4f))
        val u = pages.copy(setOf(a, b), entry(to))
        assertEquals(listOf(a, b), ids(from))
        val copied = ids(to).drop(1)
        assertEquals(2, copied.size)
        assertEquals(1, repo.loadInk(copied[0]).size)
        assertLinked(card, a)
        assertTrue(repo.observeCardsFrom(SourceKind.PAGE, copied[0]).first().isEmpty())
        val item = pages.outline(entry(to)).single().item
        assertEquals(listOf("Глава", copied[0], 2), listOf(item.title, item.pageId, item.level))
        assertEquals(InkRect(1f, 2f, 3f, 4f), item.area())
        assertEquals(1, pages.outline(entry(from)).size)
        pages.undo(u)
        assertEquals(1, ids(to).size)
        assertTrue(pages.outline(entry(to)).isEmpty())
        assertNull(repo.page(copied[0]))
        assertEquals(1, repo.loadInk(a).size)
    }

    @Test
    fun copyWithinTheEntry() = run {
        val nb = notebook(2)
        val (a, b) = ids(nb)
        pages.copy(setOf(a), entry(nb))
        val now = ids(nb)
        assertEquals(listOf(a, b), now.take(2))
        assertEquals(3, now.size)
    }

    @Test
    fun paperThatCannotShowThePagesIsRefused() = run {
        val sheets = notebook(2, "А")
        val endless = notebook(2, "∞", PageSize.ENDLESS)
        val (a, b) = ids(sheets)
        val e = ids(endless).first()
        assertTrue(runCatching { pages.move(listOf(e), entry(sheets)) }.exceptionOrNull() is EndlessPagesException)
        assertTrue(runCatching { pages.copy(listOf(e), entry(sheets)) }.exceptionOrNull() is EndlessPagesException)
        pages.turn(listOf(b), 1)
        assertTrue(runCatching { pages.move(listOf(a, b), entry(endless)) }.exceptionOrNull() is WidePagesException)
        assertEquals(listOf(a, b), ids(sheets))
        pages.move(listOf(a), entry(endless))
        assertEquals(listOf(b), ids(sheets))
        // diary pages and the trash are no targets
        repo.delete(TrashKind.NOTEBOOK, endless.id)
        assertTrue(runCatching { pages.copy(listOf(b), entry(endless)) }.isFailure)
        assertFalse(pages.entryChoices().any { it.notebookId == endless.id })
        assertTrue(pages.entryChoices().any { it.notebookId == sheets.id })
    }

    // --- turning -----------------------------------------------------------------------------

    @Test
    fun turnTakesEverythingAlongAndUndoBringsItBack() = run {
        val nb = notebook(2)
        val (a, _) = ids(nb)
        repo.saveInk(page(a), listOf(stroke(200f), stroke(1300f)))
        val card = maskCard(a, "m")
        pages.addOutlineItem(a, "Глава", 1, InkRect(120f, 300f, 480f, 360f))
        val ink = repo.loadInk(a)
        val objects = repo.pageObjects(a).map { it.copy(updatedAt = 0) }

        val u = pages.turn(listOf(a), 1)
        assertTrue(page(a).landscape)
        assertEquals(1, page(a).backgroundTurn)
        val first = repo.loadInk(a)[0].points[0]
        assertEquals(1414f - 200f, first.x, 0.2f)
        assertEquals(100f, first.y, 0.2f)
        assertTrue(repo.loadInk(a).all { s -> s.points.all { it.x in 0f..1414f && it.y in 0f..1000f } })
        assertEquals(90f, repo.pageObjects(a).single().rotation, 0f)
        assertEquals(InkRect(1054f, 120f, 1114f, 480f), pages.outline(entry(nb)).single().item.area())
        val ref = repo.sourceOf(card.noteId)!!
        assertEquals(listOf(1174f, 100f, 40f, 300f), listOf(ref.x, ref.y, ref.w, ref.h))
        assertLinked(card, a)

        pages.undo(u)
        assertFalse(page(a).landscape)
        assertEquals(0, page(a).backgroundTurn)
        assertEquals(InkCodec.encode(InkDrawing(ink)).toList(), InkCodec.encode(InkDrawing(repo.loadInk(a))).toList())
        assertEquals(objects, repo.pageObjects(a).map { it.copy(updatedAt = 0) })
        assertEquals(InkRect(120f, 300f, 480f, 360f), pages.outline(entry(nb)).single().item.area())
        assertLinked(card, a)
    }

    @Test
    fun endlessPagesAndUnreadableInkDoNotTurn() = run {
        val endless = notebook(1, "∞", PageSize.ENDLESS)
        assertTrue(runCatching { pages.turn(ids(endless), 1) }.isFailure)
        val nb = notebook(2)
        val (a, b) = ids(nb)
        val broken = byteArrayOf(1, 2, 3)
        db.notebooks().upsertInks(listOf(PageInkEntity(pageId = b, strokes = broken, updatedAt = 1)))
        // all or nothing
        assertTrue(runCatching { pages.turn(listOf(a, b), 1) }.isFailure)
        assertFalse(page(a).landscape)
        assertEquals(broken.toList(), db.notebooks().ink(b)!!.strokes.toList())
    }

    // --- bookmarks ---------------------------------------------------------------------------

    @Test
    fun bookmarksOfTheWholeNotebookInReadingOrder() = run {
        val nb = notebook(2)
        val (a, b) = ids(nb)
        val (other, p) = repo.startLesson(nb.id)
        pages.setBookmark(p.id, "Лекция", SubjectColor.BLUE)
        pages.setBookmark(b, "  ", SubjectColor.RED)
        pages.setBookmark(a, " Начало ", SubjectColor.GREEN)
        val all = pages.observeBookmarks(nb.id).first()
        assertEquals(setOf(a, b, p.id), all.map { it.bookmark.pageId }.toSet())
        assertEquals(listOf("Начало" to 0, "" to 1), all.filter { it.entryId != other.id }.map { it.bookmark.title to it.pageIndex })
        assertEquals(other.title, all.single { it.entryId == other.id }.entryTitle)
        // in the order the pages are read in
        assertEquals(ids(nb).filter { id -> all.any { it.bookmark.pageId == id } }, all.map { it.bookmark.pageId })
        // set again: changed, not doubled
        pages.setBookmark(a, "Конец", SubjectColor.RED)
        assertEquals("Конец" to SubjectColor.RED.name, pages.bookmark(a)!!.let { it.title to it.color })
        // removed, put back; a new one is not overwritten
        val removed = pages.removeBookmark(a)!!
        assertNull(pages.bookmark(a))
        pages.restoreBookmark(removed)
        assertEquals(removed, pages.bookmark(a))
        pages.removeBookmark(a)
        pages.setBookmark(a, "Новая", SubjectColor.BLUE)
        pages.restoreBookmark(removed)
        assertEquals("Новая", pages.bookmark(a)!!.title)
        // an entry in the trash hides its own
        repo.delete(TrashKind.ENTRY, other.id)
        assertEquals(2, pages.observeBookmarks(nb.id).first().size)
        repo.restore(TrashKind.ENTRY, other.id)
        assertEquals(3, pages.observeBookmarks(nb.id).first().size)
    }

    @Test
    fun purgingAPageRemovesItsMarks() = run {
        val nb = notebook(2)
        val (a, _) = ids(nb)
        pages.setBookmark(a, "x", SubjectColor.RED)
        pages.addOutlineItem(a, "x", 1, null)
        repo.delete(TrashKind.PAGE, a)
        assertTrue(repo.purge(TrashKind.PAGE, a))
        assertNull(pages.bookmark(a))
        assertTrue(db.pageMarks().outlineOfPage(a).isEmpty())
        // and a whole notebook
        val b = ids(nb).single()
        pages.setBookmark(b, "x", SubjectColor.RED)
        pages.addOutlineItem(b, "x", 1, null)
        repo.delete(TrashKind.NOTEBOOK, nb.id)
        assertTrue(repo.purge(TrashKind.NOTEBOOK, nb.id))
        assertNull(pages.bookmark(b))
        assertTrue(db.pageMarks().outlineOfPage(b).isEmpty())
    }

    @Test
    fun onlyNotebookPagesHaveBookmarks() = run {
        val board = repo.createBoard("Доска")
        val page = repo.pages(board.id).first()
        assertTrue(runCatching { pages.setBookmark(page.id, "x", SubjectColor.RED) }.isFailure)
    }

    // --- table of contents -------------------------------------------------------------------

    @Test
    fun outlineIsKeptInOrderAndEdited() = run {
        val nb = notebook(3)
        val e = entry(nb)
        val (a, b, c) = ids(nb)
        suspend fun shown() = pages.outline(e).map { "${it.item.title}${it.item.level}" }
        val last = pages.addOutlineItem(c, "Г", 1, null)
        val first = pages.addOutlineItem(a, " А ", 1, null)
        val sub = pages.addOutlineItem(a, "Б", 2, InkRect(0f, 500f, 100f, 540f))
        pages.addOutlineItem(b, "В", 3, null)
        assertEquals(listOf("А1", "Б2", "В3", "Г1"), shown())
        assertEquals(listOf(0, 1, 2, 3), pages.outline(e).map { it.item.position })
        assertEquals(InkRect(0f, 500f, 100f, 540f), pages.outline(e)[1].item.area())

        pages.moveOutlineItem(e, first.id, null)
        assertEquals(listOf("Г1", "А1", "Б2", "В3"), shown())
        pages.moveOutlineItem(e, last.id, null)
        pages.shiftOutlineItem(e, sub.id, -1)
        assertEquals(listOf("А1", "Б1", "В2", "Г1"), shown())
        pages.shiftOutlineItem(e, sub.id, 1)
        pages.renameOutlineItem(sub.id, " Ряды ")
        pages.setOutlineCollapsed(first.id, true)
        assertTrue(pages.outline(e)[0].item.collapsed)
        // a new item under a folded one opens it
        pages.addOutlineItem(b, "Новый", 2, null)
        assertFalse(pages.outline(e)[0].item.collapsed)

        val before = pages.removeOutlineItem(e, first.id)
        assertFalse(shown().any { it.startsWith("А") })
        pages.restoreOutlineItem(e, first.id, before)
        assertEquals(listOf("А1", "Ряды2", "В3", "Новый2", "Г1"), shown())
        assertTrue(runCatching { pages.addOutlineItem(a, "  ", 1, null) }.isFailure)
    }

    @Test
    fun aPageThatComesBackBringsItsItemsToTheirPlace() = run {
        val nb = notebook(2)
        val e = entry(nb)
        val (a, b) = ids(nb)
        pages.addOutlineItem(a, "А", 1, null)
        pages.addOutlineItem(b, "Б", 1, null)
        repo.delete(TrashKind.PAGE, a)
        assertEquals(listOf("Б"), pages.outline(e).map { it.item.title })
        repo.restore(TrashKind.PAGE, a)
        assertEquals(setOf("А", "Б"), pages.outline(e).map { it.item.title }.toSet())
    }

    @Test
    fun aCopiedNotebookHasItsMarks() = run {
        val nb = notebook(2)
        val (a, b) = ids(nb)
        pages.setBookmark(a, "Начало", SubjectColor.BLUE)
        pages.addOutlineItem(b, "Глава", 1, null)
        val copy = repo.duplicateNotebook(nb.id)
        val (ca, cb) = ids(copy)
        assertEquals("Начало", pages.bookmark(ca)!!.title)
        assertEquals(cb, pages.outline(entry(copy)).single().item.pageId)
        // the original has its own still
        assertNotNull(pages.bookmark(a))
        assertEquals(b, pages.outline(entry(nb)).single().item.pageId)
    }
}
