package app.wanki.ui.theme

import app.wanki.data.SubjectColor
import kotlin.test.Test
import kotlin.test.assertEquals

class SubjectColorsTest {
    @Test
    fun titlesAreReadableOnEveryColour() {
        val weak = SubjectColor.entries.filter { contrastRatio(OnSubject, it.fill) < 4.5 }
        assertEquals(emptyList(), weak)
    }

    @Test
    fun coloursDiffer() = assertEquals(SubjectColor.entries.size, SubjectColor.entries.map { it.fill }.toSet().size)
}
