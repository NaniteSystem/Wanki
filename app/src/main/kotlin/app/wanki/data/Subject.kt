package app.wanki.data

/** Colours of notebooks and sections; how they look is the theme's business. The order is the order new ones take. */
enum class SubjectColor {
    BLUE, GREEN, ORANGE, PURPLE, RED, TEAL, PINK, AMBER, INDIGO, BROWN, GRAY;

    companion object {
        /** The stored colour, or one picked by [seed] (an id): always the same for the same notebook. */
        fun of(stored: String, seed: String): SubjectColor = entries.firstOrNull { it.name == stored } ?: at(seed.hashCode())
        fun at(i: Int): SubjectColor = entries[Math.floorMod(i, entries.size)]
    }
}

/** The badge on a notebook's cover: a [glyph], a drawable (chosen by the interface), or the title's first letter. */
enum class SubjectIcon(val glyph: String? = null) {
    LETTER, INTEGRAL("∫"), PHI("Φ"), FUNCTIONS, CALCULATE, SCIENCE, ATOM, BIOTECH, ECO, MEDICINE, HISTORY, PUBLIC, LANGUAGE, BOOK, LAW,
    ECONOMICS, STATE, PSYCHOLOGY, CODE, ARCHITECTURE, ART, MUSIC;

    companion object {
        fun of(stored: String): SubjectIcon = entries.firstOrNull { it.name == stored } ?: LETTER

        /** The first letter or digit of a title, upper case; «?» when there is none. */
        fun letter(title: String): String = title.firstOrNull(Char::isLetterOrDigit)?.uppercase() ?: "?"
    }
}

/** Built-in cover drawings. */
enum class CoverPattern { LINES, GRID, DOTS, WAVES, STRIPES }

/** What [NotebookEntity.cover] holds. */
sealed interface Cover {
    data object Plain : Cover
    data class Pattern(val pattern: CoverPattern) : Cover
    /** A picture in the media store. */
    data class Photo(val media: String) : Cover

    companion object {
        private const val BUILTIN = "builtin:"

        /** An unknown built-in drawing (from a newer version) shows as a plain cover. */
        fun of(stored: String?): Cover = when {
            stored.isNullOrEmpty() -> Plain
            stored.startsWith(BUILTIN) -> CoverPattern.entries.firstOrNull { BUILTIN + it.name == stored }?.let(::Pattern) ?: Plain
            else -> Photo(stored)
        }

        fun store(pattern: CoverPattern): String = BUILTIN + pattern.name
    }
}

/** The shelf's filter: [term] null = all semesters; the archive is shown on its own. */
data class ShelfFilter(val term: String? = null, val archive: Boolean = false) {
    fun shows(n: NotebookEntity): Boolean = n.archived == archive && (archive || term == null || n.term == term)

    companion object {
        /** The semesters of the notebooks not in the archive, in order; blank ones are left out. */
        fun terms(all: List<NotebookEntity>): List<String> = all.filter { !it.archived }.map { it.term }.filter { it.isNotBlank() }.distinct().sorted()
    }
}
