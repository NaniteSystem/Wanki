package app.wanki.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PageLinksTest {
    private fun at(text: String, part: String) = PageLinks.at(text, text.indexOf(part))

    @Test fun anAddressInASentence() {
        val t = "Слайды: https://example.org/a?b=1&c=2, читать до пары."
        assertEquals("https://example.org/a?b=1&c=2", at(t, "example"))
        assertEquals("https://example.org/a?b=1&c=2", at(t, "https"))
        assertNull(at(t, "Слайды"))
        assertNull(at(t, ", читать"), "the comma is not of the address")
    }

    @Test fun withoutAScheme() = assertEquals("https://www.kpi.ua/lec", at("см. www.kpi.ua/lec.", "kpi"))

    @Test fun brackets() {
        assertEquals("https://ru.wikipedia.org/wiki/Ряд_(математика)", at("https://ru.wikipedia.org/wiki/Ряд_(математика)", "wiki"))
        assertEquals("https://a.b/c", at("(https://a.b/c)", "a.b"))
    }

    @Test fun twoAddresses() {
        val t = "http://one.ru http://two.ru"
        assertEquals("http://one.ru", at(t, "one"))
        assertEquals("http://two.ru", at(t, "two"))
        assertNull(PageLinks.at(t, t.indexOf(' ')))
    }
}
