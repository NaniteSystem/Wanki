package app.wanki.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import app.wanki.ink.InkBrush
import app.wanki.ink.InkPoint
import app.wanki.ink.InkStroke
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/** Sections and entries of notebooks. */
class StructureTest {
    private lateinit var db: WankiDatabase
    private lateinit var repo: Repository
    private val day = LocalDate.of(2026, 12, 5)

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, WankiDatabase::class.java).build()
        repo = Repository(db)
    }

    @After
    fun close() = db.close()

    private fun subject(title: String = "Матан", size: PageSize = PageSize.A4) =
        runBlocking { repo.createNotebook(title, PageTemplate.GRID, "ru", size, firstEntry = false) }

    private suspend fun section(nb: NotebookEntity, title: String) = repo.sections(nb.id).first { it.title == title }

    private fun stroke() = InkStroke((0..10).map { InkPoint(100f + it * 10f, 200f, it * 10L) }, brush = InkBrush(size = 4f, color = 0xFF000000.toInt()))

    private fun line(pageId: String, index: Int, text: String) = PageLineEntity(pageId, 100L + index, index, 0f, 0f, 1f, 1f, text, null, 1)

    @Test
    fun newSubjectHasDefaultSectionsAndNoPages() = runBlocking {
        val nb = subject()
        assertEquals(listOf("Лекции", "Семинары", "ДЗ", "К экзамену"), repo.sections(nb.id).map { it.title })
        assertEquals(4, repo.sections(nb.id).map { it.color }.toSet().size)
        assertTrue(repo.pages(nb.id).isEmpty())
    }

    @Test
    fun startLessonNumbersWithinItsSection() = runBlocking {
        val nb = subject()
        val (first, page) = repo.startLesson(nb.id, date = day)
        assertEquals("Лекция 1 · 5 декабря", first.title)
        assertEquals(section(nb, "Лекции").id, first.sectionId)
        assertEquals(first.id, page.entryId)
        assertEquals(PageTemplate.GRID.name, page.template)
        assertEquals("Лекция 2 · 5 декабря", repo.startLesson(nb.id, date = day).first.title)
        assertEquals("Семинар 1 · 5 декабря", repo.startLesson(nb.id, section(nb, "Семинары").id, day).first.title)
        // an entry in the trash frees its number
        repo.delete(TrashKind.ENTRY, repo.entries(first.sectionId).last().id)
        assertEquals(2, repo.startLesson(nb.id, date = day).first.number)
    }

    @Test
    fun quickNotesGoToTheirOwnNotebookAndMoveToASubject() = runBlocking {
        val at = java.time.LocalDateTime.of(2026, 12, 5, 14, 5)
        val (first, page) = repo.quickNote(at)
        assertEquals("Заметка · 5 декабря, 14:05", first.title)
        val quick = repo.notebook(page.notebookId)!!
        assertTrue(quick.quick)
        assertEquals(LessonTitles.QUICK_NOTEBOOK, quick.title)
        assertEquals(listOf(LessonTitles.QUICK_SECTION), repo.sections(quick.id).map { it.title })
        // the same notebook next time
        val (second, _) = repo.quickNote(at.plusMinutes(1))
        assertEquals(first.sectionId, second.sectionId)
        // moved to a subject with its page
        val nb = subject()
        repo.moveEntry(second.id, section(nb, "Лекции").id)
        assertEquals(1, repo.pages(nb.id).size)
        // once the notebook is in the trash, a new one is made
        repo.delete(TrashKind.NOTEBOOK, quick.id)
        val (third, p3) = repo.quickNote(at)
        assertFalse(p3.notebookId == quick.id)
        assertTrue(repo.notebook(p3.notebookId)!!.quick)
        assertEquals(third.id, p3.entryId)
    }

    @Test
    fun timetableIsStoredAndOnlyLiveSubjectsRemind() = runBlocking {
        val nb = subject()
        val other = subject("Физика")
        val slots = listOf(LessonSlot(java.time.DayOfWeek.MONDAY, 510, 600), LessonSlot(java.time.DayOfWeek.THURSDAY, 615, 705, section(nb, "Семинары").id))
        repo.setSchedule(nb.id, slots)
        repo.setSchedule(other.id, slots.take(1))
        assertEquals(slots, LessonSchedule.decode(repo.notebook(nb.id)!!.schedule))
        assertEquals(setOf(nb.id, other.id), repo.schedules().map { it.id }.toSet())
        repo.setArchived(other.id, true)
        assertEquals(listOf(nb.id), repo.schedules().map { it.id })
        repo.delete(TrashKind.NOTEBOOK, nb.id)
        assertTrue(repo.schedules().isEmpty())
        repo.setSchedule(other.id, emptyList())
        assertEquals("", repo.notebook(other.id)!!.schedule)
    }

    @Test
    fun startLessonWithoutSectionsMakesLectures() = runBlocking {
        val nb = subject()
        repo.sections(nb.id).forEach { repo.delete(TrashKind.SECTION, it.id) }
        repo.startLesson(nb.id, date = day)
        assertEquals(listOf("Лекции"), repo.sections(nb.id).map { it.title })
    }

    @Test
    fun pagesStayWithinTheirEntry() = runBlocking {
        val nb = subject()
        val (a, a1) = repo.startLesson(nb.id, date = day)
        val (b, b1) = repo.startLesson(nb.id, date = day)
        val a2 = repo.addPage(nb, entryId = a.id)
        val b2 = repo.insertPage(b.id, 0)
        assertEquals(listOf(a1.id, a2.id), repo.entryPages(a.id).map { it.id })
        assertEquals(listOf(b2.id, b1.id), repo.entryPages(b.id).map { it.id })
        assertEquals(listOf(0, 1), repo.entryPages(b.id).map { it.pageIndex })
        assertEquals(listOf(a1.id, a2.id, b2.id, b1.id), repo.pages(nb.id).map { it.id })
        assertEquals(listOf(b2.id, b1.id), repo.openingPages(nb.id, b1.id).map { it.id })
        assertEquals(listOf(a1.id, a2.id), repo.openingPages(nb.id, null).map { it.id })
        // the last page of an entry stays
        repo.delete(TrashKind.PAGE, b2.id)
        assertTrue(runCatching { repo.delete(TrashKind.PAGE, b1.id) }.exceptionOrNull() is IllegalStateException)
        repo.restore(TrashKind.PAGE, b2.id)
        assertEquals(listOf(b2.id, b1.id), repo.entryPages(b.id).map { it.id })
        assertEquals(listOf(a1.id, a2.id), repo.entryPages(a.id).map { it.id })
    }

    @Test
    fun orderOfSectionsAndEntries() = runBlocking {
        val nb = subject()
        repo.moveSection(nb.id, 0, 2)
        assertEquals(listOf("Семинары", "ДЗ", "Лекции", "К экзамену"), repo.sections(nb.id).map { it.title })
        val s = section(nb, "Лекции")
        repeat(3) { repo.startLesson(nb.id, date = day) }
        repo.moveEntryWithin(s.id, 2, 0)
        assertEquals(listOf(3, 1, 2), repo.entries(s.id).map { it.number })
        repo.setSection(s.id, " Теория ", "RED")
        assertEquals("Теория" to "RED", repo.section(s.id)!!.let { it.title to it.color })
    }

    @Test
    fun moveEntryToAnotherNotebookTakesPagesAndSources() = runBlocking {
        val from = subject("А")
        val to = subject("Б")
        val (e, p) = repo.startLesson(from.id, date = day)
        val trashed = repo.addPage(from, entryId = e.id)
        repo.delete(TrashKind.PAGE, trashed.id)
        repo.saveInk(p, listOf(stroke()))
        repo.moveEntry(e.id, section(to, "Семинары").id)
        assertTrue(repo.pages(from.id).isEmpty())
        assertEquals(listOf(p.id), repo.pages(to.id).map { it.id })
        assertEquals(1, repo.loadInk(p.id).size)
        repo.restore(TrashKind.PAGE, trashed.id)
        assertEquals(to.id, repo.page(trashed.id)!!.notebookId)
        assertEquals(2, repo.pages(to.id).size)
    }

    @Test
    fun endlessPagesDoNotMoveToSheets() = runBlocking {
        val endless = subject("∞", PageSize.ENDLESS)
        val sheets = subject("А")
        val (e, _) = repo.startLesson(endless.id, date = day)
        assertTrue(runCatching { repo.moveEntry(e.id, section(sheets, "Лекции").id) }.exceptionOrNull() is EndlessPagesException)
        assertEquals(1, repo.pages(endless.id).size)
        val (back, _) = repo.startLesson(sheets.id, date = day)
        repo.moveEntry(back.id, section(endless, "ДЗ").id)
        assertEquals(2, repo.pages(endless.id).size)
    }

    @Test
    fun trashedEntryAndSectionTakeTheirPagesAlong() = runBlocking {
        val nb = subject()
        val (e, p) = repo.startLesson(nb.id, date = day)
        val (_, other) = repo.startLesson(nb.id, date = day)
        repo.saveInk(p, listOf(stroke()))
        repo.setRecognizedText(p.id, "предел функции")
        repo.renameEntry(e.id, "Пределы")

        repo.delete(TrashKind.ENTRY, e.id)
        assertEquals(listOf(other.id), repo.pages(nb.id).map { it.id })
        assertTrue(repo.searchPages("предел").isEmpty())
        assertTrue(repo.searchEntries("пределы").isEmpty())
        assertEquals(listOf(TrashKind.ENTRY to "Пределы"), repo.trash().map { it.kind to it.title })
        assertEquals(1, repo.observeNotebooks(NotebookKind.NOTEBOOK).first().single().pageCount)

        // the whole section after it: only the section is listed
        repo.delete(TrashKind.SECTION, e.sectionId)
        assertTrue(repo.pages(nb.id).isEmpty())
        assertEquals(listOf(TrashKind.SECTION to "Лекции"), repo.trash().map { it.kind to it.title })
        // restoring the entry brings its section back
        repo.restore(TrashKind.ENTRY, e.id)
        assertEquals(setOf(p.id, other.id), repo.pages(nb.id).map { it.id }.toSet())
        assertEquals(listOf(p.id), repo.searchPages("предел").map { it.pageId })
        assertEquals(1, repo.loadInk(p.id).size)
    }

    @Test
    fun purgedEntryIsGoneAndDetachesCards() = runBlocking {
        val nb = subject()
        val (e, p) = repo.startLesson(nb.id, date = day)
        repo.saveInk(p, listOf(stroke()))
        db.sourceRefs().insert(SourceRefEntity(noteId = "n", kind = SourceKind.PAGE.name, sourceId = p.id, linked = false, createdAt = 1))
        assertFalse(repo.purge(TrashKind.ENTRY, e.id)) // live
        repo.delete(TrashKind.SECTION, e.sectionId)
        // restoring a page of a trashed section restores everything above it
        repo.restore(TrashKind.SECTION, e.sectionId)
        repo.delete(TrashKind.ENTRY, e.id)
        assertEquals(1, repo.purgeExpired(System.currentTimeMillis() + (TRASH_DAYS + 1) * 86_400_000L))
        assertNull(repo.entry(e.id))
        assertNull(repo.page(p.id))
        assertTrue(repo.loadInk(p.id).isEmpty())
        assertTrue(repo.sourceOf("n")!!.detached)
    }

    @Test
    fun purgedSectionAndNotebookLeaveNothing() = runBlocking {
        val nb = subject()
        val (e, _) = repo.startLesson(nb.id, date = day)
        repo.delete(TrashKind.SECTION, e.sectionId)
        assertTrue(repo.purge(TrashKind.SECTION, e.sectionId))
        assertNull(repo.entry(e.id))
        val (again, p) = repo.startLesson(nb.id, date = day)
        repo.delete(TrashKind.NOTEBOOK, nb.id)
        assertTrue(repo.purge(TrashKind.NOTEBOOK, nb.id))
        assertNull(repo.entry(again.id))
        assertNull(repo.section(again.sectionId))
        assertNull(repo.page(p.id))
    }

    @Test
    fun titleFollowsTheFirstLineUntilRenamed() = runBlocking {
        val nb = subject()
        val (e, p) = repo.startLesson(nb.id, date = day)
        val second = repo.addPage(nb, entryId = e.id)
        repo.saveInk(p, listOf(stroke()))
        repo.saveLines(second.id, listOf(line(second.id, 0, "не она")))
        assertEquals("Лекция 1 · 5 декабря", repo.entry(e.id)!!.title)
        repo.saveLines(p.id, listOf(line(p.id, 1, "вторая"), line(p.id, 0, "Теорема Каши")))
        assertEquals("Теорема Каши", repo.entry(e.id)!!.title)
        repo.setLineCorrection(p.id, 100, "Теорема Коши")
        assertEquals("Теорема Коши", repo.entry(e.id)!!.title)
        // an emptied page keeps the last title
        repo.saveLines(p.id, emptyList())
        assertEquals("Теорема Коши", repo.entry(e.id)!!.title)
        repo.renameEntry(e.id, "Коши")
        repo.saveLines(p.id, listOf(line(p.id, 0, "Другое")))
        assertEquals("Коши", repo.entry(e.id)!!.title)
    }

    @Test
    fun searchByEntryTitles() = runBlocking {
        val nb = subject()
        val (e, p) = repo.startLesson(nb.id, date = day)
        repo.renameEntry(e.id, "Приёмы интегрирования")
        val hit = repo.searchEntries("приемы").single()
        assertEquals(listOf(e.id, p.id, nb.id, "Матан", "Лекции"), listOf(hit.entryId, hit.pageId, hit.notebookId, hit.notebookTitle, hit.sectionTitle))
        assertTrue(repo.searchEntries(" ").isEmpty())
        repo.delete(TrashKind.NOTEBOOK, nb.id)
        assertTrue(repo.searchEntries("приёмы").isEmpty())
    }

    @Test
    fun duplicateCopiesTheStructure() = runBlocking {
        val nb = subject()
        val (a, p) = repo.startLesson(nb.id, date = day)
        repo.startLesson(nb.id, section(nb, "ДЗ").id, day)
        repo.saveInk(p, listOf(stroke()))
        repo.setArchived(nb.id, true)
        val copy = repo.duplicateNotebook(nb.id)
        assertFalse(copy.archived)
        assertEquals(repo.sections(nb.id).map { it.title }, repo.sections(copy.id).map { it.title })
        val pages = repo.pages(copy.id)
        assertEquals(2, pages.size)
        assertEquals(1, repo.loadInk(pages[0].id).size)
        val entry = repo.entry(pages[0].entryId!!)!!
        assertEquals(a.title, entry.title)
        assertTrue(entry.id != a.id && entry.sectionId != a.sectionId)
    }

    @Test
    fun lookAndCoverAreStored() = runBlocking {
        val nb = subject()
        val look = NotebookLook("RED", "PHI", "page-cover.jpg", " 1 семестр ")
        repo.setNotebookLook(nb.id, look)
        val n = repo.notebook(nb.id)!!
        assertEquals(look.copy(term = "1 семестр"), NotebookLook(n.color, n.icon, n.cover, n.term))
        assertTrue("page-cover.jpg" in db.notebooks().referencedMedia())
    }
}
