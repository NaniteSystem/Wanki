package app.wanki.export

/** Which pages an export takes. */
enum class ExportRange(val title: String) {
    PAGE("Эта страница"),
    SELECTED("Выбранные страницы"),
    ENTRY("Вся запись"),
    SECTION("Весь раздел"),
    NOTEBOOK("Вся тетрадь"),
}

/** What file an export makes. */
enum class ExportFormat(val title: String, val extension: String, val mime: String) {
    /** One PDF, without bookmarks. */
    PDF("PDF", "pdf", "application/pdf"),
    /** One PDF with the table of contents and the bookmarks as PDF bookmarks. */
    PDF_OUTLINE("PDF с оглавлением", "pdf", "application/pdf"),
    PNG("PNG", "png", "image/png"),
    JPEG("JPEG", "jpg", "image/jpeg"),
    ;

    val isPdf: Boolean get() = this == PDF || this == PDF_OUTLINE
}

/**
 * What is drawn on exported pages. [onlyMarks] leaves only the handwriting (no paper template, background, text blocks or
 * pictures) — notes to lay over the original.
 */
data class ExportLayers(
    val background: Boolean = true,
    val texts: Boolean = true,
    val pictures: Boolean = true,
    val onlyMarks: Boolean = false,
) {
    /** The paper's template and the PDF or picture background. */
    val drawBackground: Boolean get() = background && !onlyMarks
    val drawTexts: Boolean get() = texts && !onlyMarks
    val drawPictures: Boolean get() = pictures && !onlyMarks
    /** White paper behind the ink; only marks are drawn on a transparent sheet where the format allows it. */
    val drawPaper: Boolean get() = !onlyMarks

    /** Whether an object of [kind] is drawn (tape never is: it is a study aid). */
    fun takes(kind: app.wanki.data.PageObjectKind): Boolean = when (kind) {
        app.wanki.data.PageObjectKind.TEXT -> drawTexts
        app.wanki.data.PageObjectKind.IMAGE -> drawPictures
        else -> false
    }

    companion object {
        val ALL = ExportLayers()
    }
}

/** A page with where it is in its notebook, for choosing what to export. */
data class PageRef(val id: String, val entryId: String?, val sectionId: String?)

/** Choosing the pages of an export. Pure. */
object ExportPages {
    /**
     * The pages [range] takes of [pages] (the notebook in reading order), around [current]: its entry, its section, or
     * [selected] (ids) for [ExportRange.SELECTED]. Pages keep the notebook's order. A page without entry (diary, board)
     * has the entry and section ranges to itself.
     */
    fun pick(range: ExportRange, current: PageRef, pages: List<PageRef>, selected: Set<String> = emptySet()): List<PageRef> = when (range) {
        ExportRange.PAGE -> listOf(current)
        ExportRange.SELECTED -> pages.filter { it.id in selected }
        ExportRange.ENTRY -> if (current.entryId == null) listOf(current) else pages.filter { it.entryId == current.entryId }
        ExportRange.SECTION -> if (current.sectionId == null) listOf(current) else pages.filter { it.sectionId == current.sectionId }
        ExportRange.NOTEBOOK -> pages.ifEmpty { listOf(current) }
    }

    /**
     * Page numbers typed as «1-3, 5, 8–10» (1-based, as the pages are numbered on screen) into 0-based indexes below
     * [count], ascending and without repeats; a reversed range counts too. Null when anything in it is not a page number or
     * outside 1..[count], or nothing is given.
     */
    fun parseRanges(text: String, count: Int): List<Int>? {
        val parts = text.replace(Regex("\\s*([-–—])\\s*"), "$1").split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val out = sortedSetOf<Int>()
        for (p in parts) {
            val ends = p.split('-', '–', '—').map { it.trim() }
            val nums = ends.map { it.toIntOrNull() ?: return null }
            when (nums.size) {
                1 -> nums[0].let { if (it !in 1..count) return null; out += it - 1 }
                2 -> {
                    val (a, b) = nums.let { minOf(it[0], it[1]) to maxOf(it[0], it[1]) }
                    if (a < 1 || b > count) return null
                    for (n in a..b) out += n - 1
                }
                else -> return null
            }
        }
        return out.toList()
    }

    /** «1-3, 5» for sorted 0-based [indexes]. */
    fun formatRanges(indexes: Collection<Int>): String {
        val sorted = indexes.toSortedSet().toList()
        val out = ArrayList<String>()
        var i = 0
        while (i < sorted.size) {
            var j = i
            while (j + 1 < sorted.size && sorted[j + 1] == sorted[j] + 1) j++
            out += if (j == i) "${sorted[i] + 1}" else "${sorted[i] + 1}-${sorted[j] + 1}"
            i = j + 1
        }
        return out.joinToString(", ")
    }

    /** The file name of the [index]-th (0-based) of [count] pictures of one export: « стр. N» when there are several. */
    fun pictureName(base: String, index: Int, count: Int, extension: String): String =
        if (count <= 1) "$base.$extension" else "$base ${(index + 1).toString().padStart(count.toString().length, '0')}.$extension"
}
