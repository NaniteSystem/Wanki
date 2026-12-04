package app.wanki.data

import androidx.room.withTransaction
import app.wanki.ink.InkCodec
import app.wanki.ink.InkDrawing
import app.wanki.ink.InkRect

/** Where a page was. */
data class PagePlace(val notebookId: String, val entryId: String)

/** What [NotebookPages.undo] needs to take an operation on pages back. */
class PageUndo(
    /** The live pages of each entry the operation changed, as they were. */
    val orders: Map<String, List<String>> = emptyMap(),
    /** Pages the operation made, with their `updatedAt` then and how many outline items came with them. */
    val created: Map<String, MadePage> = emptyMap(),
    val trashed: List<String> = emptyList(),
    /** Where moved pages were. */
    val moved: Map<String, PagePlace> = emptyMap(),
    /** Positions of the outline items that moved along. */
    val outline: Map<String, Int> = emptyMap(),
    /** The paper pages had. */
    val templates: Map<String, String> = emptyMap(),
    /** Pages turned by [turns] quarter turns. */
    val turned: List<String> = emptyList(),
    val turns: Int = 0,
) {
    class MadePage(val updatedAt: Long, val outlineItems: Int)
}

/**
 * Work with whole pages of notebooks (each operation is one transaction and returns what undoes it), bookmarks and
 * tables of contents. Pages keep their ids when they move, so cards made from them keep their source.
 */
class NotebookPages internal constructor(private val db: WankiDatabase, private val repo: Repository) {
    private val notebooks = db.notebooks()
    private val structure = db.structure()
    private val marks = db.pageMarks()
    private val sourceRefs = db.sourceRefs()

    // --- pages -------------------------------------------------------------------------------

    /** A blank page at position [at] of an entry (clamped), with the notebook's paper. */
    suspend fun insert(entryId: String, at: Int): PageUndo = db.withTransaction {
        val before = ids(entryId)
        val page = repo.insertPage(entryId, at)
        PageUndo(orders = mapOf(entryId to before), created = made(page.id))
    }

    /** Copies of pages of one entry, right after the last of them. */
    suspend fun duplicate(pageIds: Collection<String>): PageUndo = db.withTransaction {
        val entryId = entryOf(pageIds)
        val before = ids(entryId)
        val sources = before.filter { it in pageIds }
        val copies = copyInto(sources, repo.notebookOfEntry(entryId), entryId, withOutline = false)
        setOrder(entryId, PageOrder.inserted(before, PageOrder.afterLast(before, pageIds), copies))
        PageUndo(orders = mapOf(entryId to before), created = copies.flatMap { made(it).entries }.associate { it.key to it.value })
    }

    /** Pages of one entry to the trash; at least one stays. */
    suspend fun trash(pageIds: Collection<String>): PageUndo = db.withTransaction {
        val entryId = entryOf(pageIds)
        val before = ids(entryId)
        val going = before.filter { it in pageIds }
        check(going.size < before.size) { "last page" }
        // one by one: each keeps the place it would be restored to from the trash
        going.forEach { repo.delete(TrashKind.PAGE, it) }
        PageUndo(orders = mapOf(entryId to before), trashed = going)
    }

    /** The entry's pages in this order (pages not in [order] keep their place after the one they follow). */
    suspend fun reorder(entryId: String, order: List<String>): PageUndo = db.withTransaction {
        val before = ids(entryId)
        setOrder(entryId, PageOrder.restored(before, order))
        before.firstOrNull()?.let { repo.touchOwners(it, System.currentTimeMillis()) }
        PageUndo(orders = mapOf(entryId to before))
    }

    suspend fun setTemplate(pageIds: Collection<String>, template: PageTemplate): PageUndo = db.withTransaction {
        val now = System.currentTimeMillis()
        val old = pageIds.mapNotNull { notebooks.page(it) }.filter { it.template != template.name }
        old.forEach { notebooks.setPageTemplate(it.id, template.name, now) }
        PageUndo(templates = old.associate { it.id to it.template })
    }

    /**
     * Moves pages of one entry to the end of entry [toEntry], of any notebook. An entry all pages left gets a blank one.
     * [EndlessPagesException], [WidePagesException]: the target's paper could not show all of them.
     */
    suspend fun move(pageIds: Collection<String>, toEntry: String): PageUndo = db.withTransaction {
        val fromEntry = entryOf(pageIds)
        require(fromEntry != toEntry) { "already there" }
        val from = repo.notebookOfEntry(fromEntry)
        val to = liveTarget(toEntry)
        val before = ids(fromEntry)
        val target = ids(toEntry)
        val going = before.filter { it in pageIds }
        checkPaper(going, from, to)
        val items = going.toSet().let { set -> marks.outline(fromEntry).map { it.item }.filter { it.pageId in set } }
        val next = (marks.outline(toEntry).maxOfOrNull { it.item.position } ?: -1) + 1
        val last = target.size
        going.forEachIndexed { i, id -> marks.setPagePlace(id, to.id, toEntry, last + i) }
        items.forEachIndexed { i, it -> marks.setOutlinePosition(it.id, next + i) }
        val blank = if (going.size == before.size) listOf(repo.firstPage(from, fromEntry).id) else emptyList()
        setOrder(fromEntry, before - going.toSet() + blank)
        setOrder(toEntry, target + going)
        touch(from.id, fromEntry)
        touch(to.id, toEntry)
        PageUndo(
            orders = mapOf(fromEntry to before, toEntry to target),
            created = blank.flatMap { made(it).entries }.associate { it.key to it.value },
            moved = going.associateWith { PagePlace(from.id, fromEntry) },
            outline = items.associate { it.id to it.position },
        )
    }

    /** Copies pages of one entry, with their outline items, to the end of entry [toEntry]; refused as [move] is. */
    suspend fun copy(pageIds: Collection<String>, toEntry: String): PageUndo = db.withTransaction {
        val fromEntry = entryOf(pageIds)
        val to = liveTarget(toEntry)
        val target = ids(toEntry)
        val sources = ids(fromEntry).filter { it in pageIds }
        checkPaper(sources, repo.notebookOfEntry(fromEntry), to)
        val copies = copyInto(sources, to, toEntry, withOutline = fromEntry != toEntry)
        setOrder(toEntry, target + copies)
        touch(to.id, toEntry)
        PageUndo(orders = mapOf(toEntry to target), created = copies.flatMap { made(it).entries }.associate { it.key to it.value })
    }

    /**
     * Turns pages by [turns] quarter turns clockwise with everything on them: ink, objects, lines, outline and card areas,
     * the background. Nothing falls off the sheet. Not on endless paper; a page whose ink cannot be read is never
     * overwritten (throws).
     */
    suspend fun turn(pageIds: Collection<String>, turns: Int): PageUndo = db.withTransaction {
        val now = System.currentTimeMillis()
        val pages = pageIds.mapNotNull { notebooks.page(it) }
        for (p in pages) {
            val nb = notebooks.get(p.notebookId) ?: error("no notebook")
            check(nb.pageSize != PageSize.ENDLESS.name) { "endless pages do not turn" }
            check(!p.hasMargins) { "a page with margins does not turn" }
            turnPage(p, turns, now)
        }
        PageUndo(turned = pages.map { it.id }, turns = turns)
    }

    private suspend fun turnPage(p: PageEntity, turns: Int, now: Long) {
        val m = PageTurn.map(p.landscape, turns)
        repo.inkRow(p.id)?.let { row ->
            val strokes = InkCodec.decode(row.strokes).strokes
            notebooks.upsertInk(row.copy(strokes = InkCodec.encode(InkDrawing(strokes.map(m::apply))), updatedAt = now))
        }
        val objects = notebooks.objects(p.id)
        if (objects.isNotEmpty()) {
            notebooks.deleteObjects(p.id)
            notebooks.insertObjects(objects.map { PageTurn.turned(m, turns, it).copy(updatedAt = now) })
        }
        // the lines stay readable and searchable; the next recognition (after an edit) replaces them
        val lines = notebooks.lines(p.id)
        if (lines.isNotEmpty()) {
            notebooks.deleteLines(p.id)
            notebooks.insertLines(lines.map { PageTurn.turned(m, it) })
        }
        marks.upsertOutline(
            marks.outlineOfPage(p.id).map { o -> o.area()?.let { PageTurn.rect(m, it) }?.let { o.copy(x = it.left, y = it.top, w = it.width, h = it.height) } ?: o },
        )
        for (r in sourceRefs.ofPage(p.id)) {
            val (x, y, w, h) = listOf(r.x ?: continue, r.y ?: continue, r.w ?: continue, r.h ?: continue)
            PageTurn.rect(m, InkRect(x, y, x + w, y + h)).let { sourceRefs.setArea(r.id, it.left, it.top, it.width, it.height) }
        }
        marks.setPageTurn(p.id, PageTurn.landscape(p.landscape, turns), Math.floorMod(p.backgroundTurn + turns, 4), now)
        repo.touchOwners(p.id, now)
    }

    /**
     * Takes an operation back. A page it made is removed when nothing was put on it since, else it goes to the trash.
     * Throws (changing nothing) when an entry would be left without pages.
     */
    suspend fun undo(u: PageUndo) = db.withTransaction {
        val now = System.currentTimeMillis()
        if (u.turned.isNotEmpty()) for (id in u.turned) notebooks.page(id)?.let { turnPage(it, -u.turns, now) }
        for ((id, template) in u.templates) notebooks.setPageTemplate(id, template, now)
        for (id in u.trashed) notebooks.untrashPage(id)
        for ((id, place) in u.moved) if (notebooks.page(id) != null) marks.setPagePlace(id, place.notebookId, place.entryId, 0)
        for ((id, position) in u.outline) marks.setOutlinePosition(id, position)
        for ((id, made) in u.created) {
            val page = notebooks.page(id)?.takeIf { !it.deleted } ?: continue
            val untouched = page.updatedAt == made.updatedAt && marks.bookmark(id) == null && sourceRefs.ofPage(id).isEmpty() &&
                marks.outlineOfPage(id).size == made.outlineItems
            if (untouched) repo.removePage(id) else notebooks.trashPage(id, now)
        }
        for ((entryId, before) in u.orders) {
            val live = ids(entryId)
            check(live.isNotEmpty()) { "last page" }
            setOrder(entryId, PageOrder.restored(live, before))
            repo.touchOwners(live[0], now)
        }
    }

    /** Where pages can be moved or copied to. */
    suspend fun entryChoices(): List<EntryChoice> = marks.entryChoices()

    private suspend fun ids(entryId: String): List<String> = structure.pages(entryId).map { it.id }

    private suspend fun setOrder(entryId: String, order: List<String>) {
        val byId = structure.pages(entryId).associateBy { it.id }
        repo.renumber(order.mapNotNull { byId[it] })
    }

    /** The one entry [pageIds] belong to. */
    private suspend fun entryOf(pageIds: Collection<String>): String {
        require(pageIds.isNotEmpty()) { "no pages" }
        return pageIds.map { notebooks.page(it)?.entryId ?: error("no page $it") }.distinct().single().also { repo.notebookOfEntry(it) }
    }

    private suspend fun liveTarget(entryId: String): NotebookEntity {
        val nb = repo.notebookOfEntry(entryId)
        val entry = structure.entry(entryId)!!
        require(!entry.deleted && !structure.section(entry.sectionId)!!.deleted && !nb.deleted) { "the target is in the trash" }
        return nb
    }

    private suspend fun checkPaper(pageIds: List<String>, from: NotebookEntity, to: NotebookEntity) {
        val endless = PageSize.ENDLESS.name
        if (from.pageSize == to.pageSize) return
        if (from.pageSize == endless) throw EndlessPagesException()
        if (to.pageSize == endless && pageIds.any { notebooks.page(it)?.landscape == true }) throw WidePagesException()
    }

    /** Copies with their ink, objects and lines; objects get new ids, so cards from tape stay with the original. */
    private suspend fun copyInto(sources: List<String>, notebook: NotebookEntity, entryId: String, withOutline: Boolean): List<String> {
        val now = System.currentTimeMillis()
        val copies = sources.map { id ->
            val src = notebooks.page(id) ?: error("no page")
            val copy = src.copy(id = newId(), notebookId = notebook.id, entryId = entryId, updatedAt = now, deleted = false, deletedAt = null)
            notebooks.insertPages(listOf(copy))
            repo.inkRow(id)?.let { notebooks.upsertInk(it.copy(pageId = copy.id, updatedAt = now)) }
            repo.copyObjectsAndLines(id, copy.id, now)
            // the background's text goes along; pictures get new ids and are read again
            notebooks.pageTexts(id).filter { it.source == PageTextEntity.BACKGROUND }.forEach { notebooks.upsertPageText(it.copy(pageId = copy.id)) }
            copy.id
        }
        if (withOutline) {
            var position = (marks.outline(entryId).maxOfOrNull { it.item.position } ?: -1) + 1
            val items = sources.flatMapIndexed { i, id -> marks.outlineOfPage(id).map { it to copies[i] } }.sortedBy { it.first.position }
            marks.upsertOutline(items.map { (o, page) -> o.copy(id = newId(), pageId = page, position = position++) })
        }
        touch(notebook.id, entryId)
        return copies
    }

    private suspend fun touch(notebookId: String, entryId: String) {
        val now = System.currentTimeMillis()
        notebooks.touch(notebookId, now)
        structure.touchEntry(entryId, now)
    }

    private suspend fun made(id: String): Map<String, PageUndo.MadePage> =
        mapOf(id to PageUndo.MadePage(notebooks.page(id)!!.updatedAt, marks.outlineOfPage(id).size))

    // --- bookmarks ---------------------------------------------------------------------------

    /** A notebook's bookmarks in reading order. */
    fun observeBookmarks(notebookId: String) = marks.observeBookmarks(notebookId)

    suspend fun bookmark(pageId: String): BookmarkEntity? = marks.bookmark(pageId)

    /** Sets (or changes) the bookmark of a notebook page. */
    suspend fun setBookmark(pageId: String, title: String, color: SubjectColor) = db.withTransaction {
        repo.requireNumbered((notebooks.page(pageId) ?: error("no page")).notebookId)
        val old = marks.bookmark(pageId)
        marks.upsertBookmark(
            old?.copy(title = title.trim(), color = color.name) ?: BookmarkEntity(pageId = pageId, title = title.trim(), color = color.name),
        )
    }

    /** Returns the bookmark removed, for [restoreBookmark]. */
    suspend fun removeBookmark(pageId: String): BookmarkEntity? = db.withTransaction {
        marks.bookmark(pageId).also { marks.deleteBookmark(pageId) }
    }

    /** Undo of [removeBookmark]: nothing when the page is gone or has a new one. */
    suspend fun restoreBookmark(bookmark: BookmarkEntity) = db.withTransaction {
        if (notebooks.page(bookmark.pageId) != null && marks.bookmark(bookmark.pageId) == null) marks.upsertBookmark(bookmark)
    }

    // --- table of contents -------------------------------------------------------------------

    fun observeOutline(entryId: String) = marks.observeOutline(entryId)
    suspend fun outline(entryId: String): List<OutlinePlace> = marks.outline(entryId)

    /** A new item at its place in reading order; [area] null = the top of the page. */
    suspend fun addOutlineItem(pageId: String, title: String, level: Int, area: InkRect?): OutlineItemEntity = db.withTransaction {
        val page = notebooks.page(pageId) ?: error("no page")
        val entryId = page.entryId ?: error("no entry")
        require(title.isNotBlank()) { "no title" }
        val places = marks.outline(entryId)
        val item = OutlineItemEntity(
            pageId = pageId, title = title.trim(), level = Outline.level(level),
            x = area?.left, y = area?.top, w = area?.width, h = area?.height, position = 0,
        )
        val at = Outline.insertAt(places, page.pageIndex, area?.top ?: 0f)
        val items = Outline.opened(places.map { it.item }, at, item.level)
        marks.upsertOutline(renumbered(items.take(at) + item + items.drop(at)))
        marks.outlineItem(item.id)!!
    }

    suspend fun renameOutlineItem(id: String, title: String) = db.withTransaction {
        require(title.isNotBlank()) { "no title" }
        marks.outlineItem(id)?.let { marks.upsertOutline(listOf(it.copy(title = title.trim()))) }
        Unit
    }

    suspend fun setOutlineCollapsed(id: String, collapsed: Boolean) = db.withTransaction {
        marks.outlineItem(id)?.let { marks.upsertOutline(listOf(it.copy(collapsed = collapsed))) }
        Unit
    }

    /** The item with everything under it [by] levels deeper (negative: higher). */
    suspend fun shiftOutlineItem(entryId: String, id: String, by: Int) = changeOutline(entryId) { Outline.shifted(it, id, by) }

    /** The item with everything under it before [beforeId] (null: at the end). */
    suspend fun moveOutlineItem(entryId: String, id: String, beforeId: String?) = changeOutline(entryId) { Outline.moved(it, id, beforeId) }

    /** Removes an item; what was under it goes up a level. Returns the outline as it was, for [restoreOutlineItem]. */
    suspend fun removeOutlineItem(entryId: String, id: String): List<OutlineItemEntity> = db.withTransaction {
        val before = marks.outline(entryId).map { it.item }
        val after = Outline.without(before, id)
        marks.deleteOutlineItem(id)
        marks.upsertOutline(renumbered(after))
        before
    }

    /** Undo of [removeOutlineItem] ([before]: what it returned); nothing when the item's page is gone. */
    suspend fun restoreOutlineItem(entryId: String, id: String, before: List<OutlineItemEntity>) = db.withTransaction {
        val page = before.firstOrNull { it.id == id }?.let { notebooks.page(it.pageId) }
        if (page != null) marks.upsertOutline(renumbered(Outline.putBack(marks.outline(entryId).map { it.item }, before, id)))
    }

    private suspend fun changeOutline(entryId: String, change: (List<OutlineItemEntity>) -> List<OutlineItemEntity>) = db.withTransaction {
        val before = marks.outline(entryId).map { it.item }
        val after = change(before)
        if (after != before) marks.upsertOutline(renumbered(after))
    }

    private fun renumbered(items: List<OutlineItemEntity>) = items.mapIndexed { i, o -> o.copy(position = i) }
}

/** The item's area on its page in world units; null = the page as a whole. */
fun OutlineItemEntity.area(): InkRect? {
    val l = x ?: return null
    val t = y ?: return null
    return InkRect(l, t, l + (w ?: return null), t + (h ?: return null))
}
