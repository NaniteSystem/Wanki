package app.wanki.search

import app.wanki.data.PageSearchHit

/** Where the search looks when it was opened from a page. */
enum class SearchScope(val title: String) {
    PAGE("Эта страница"),
    ENTRY("Запись"),
    NOTEBOOK("Тетрадь"),
    ALL("Всё"),
    ;

    companion object {
        fun of(name: String?): SearchScope = entries.firstOrNull { it.name == name } ?: ALL
    }
}

/** The page the search was opened from, with its entry and notebook. */
data class SearchPlace(val pageId: String, val entryId: String?, val notebookId: String)

/** Filtering results by [SearchScope]. Pure. */
object ScopeFilter {
    /** Whether a page hit lies in [scope] around [place]; everything does for [SearchScope.ALL] or without a place. */
    fun takes(scope: SearchScope, place: SearchPlace?, hit: PageSearchHit): Boolean {
        if (place == null) return true
        return when (scope) {
            SearchScope.PAGE -> hit.pageId == place.pageId
            SearchScope.ENTRY -> if (place.entryId == null) hit.pageId == place.pageId else hit.entryId == place.entryId
            SearchScope.NOTEBOOK -> hit.notebookId == place.notebookId
            SearchScope.ALL -> true
        }
    }

    /** Whether results other than pages (cards, texts, entries) are shown: only when searching everything. */
    fun takesOthers(scope: SearchScope, place: SearchPlace?): Boolean = place == null || scope == SearchScope.ALL

    /**
     * The ranges of [text] that match [query] (case folded, ё = е, as [SearchMatch]), for marking the excerpt. Empty when
     * folding changed the length (then the excerpt is shown unmarked).
     */
    fun marks(text: String, query: String): List<IntRange> {
        val q = SearchMatch.fold(query.trim())
        if (q.isEmpty()) return emptyList()
        val f = SearchMatch.fold(text)
        if (f.length != text.length) return emptyList()
        val out = ArrayList<IntRange>()
        var i = f.indexOf(q)
        while (i >= 0) {
            out += i until i + q.length
            i = f.indexOf(q, i + q.length)
        }
        return out
    }
}
