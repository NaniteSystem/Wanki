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

    private val today = java.time.LocalDate.of(2026, 12, 4)
    private fun target(text: String, part: String) = PageLinks.at(text, text.indexOf(part), today)

    @Test fun email() {
        val t = "Пишите: ivanov.p@kpi.ua, до пятницы."
        assertEquals("mailto:ivanov.p@kpi.ua", target(t, "kpi"))
        assertNull(target(t, "Пишите"))
    }

    @Test fun phones() {
        assertEquals("tel:+79991234567", target("Деканат +7 (999) 123-45-67 с 9", "999"))
        assertEquals("tel:89991234567", target("тел. 8 999 123 45 67", "999"))
        assertEquals("tel:1234567", target("каб. 123-45-67", "45"))
        assertNull(target("страницы 120 140", "120"), "short numbers are not phones")
        assertNull(target("в 2026 году", "2026"))
    }

    @Test fun dates() {
        assertEquals("date:2026-12-20", target("Экзамен 20.12, ауд. 5", "20.12"))
        assertEquals("date:2027-01-15", target("сдать 15.01.2027", "15.01"))
        assertEquals("date:2027-03-12", target("коллоквиум 12 марта", "марта"), "a day long gone this year is next year's")
        assertEquals("date:2026-11-30", target("было 30 ноября", "30"))
        assertEquals("date:2026-05-01", target("ISO 2026-05-01", "2026"))
        assertNull(target("π ≈ 3.14", "3.14"))
        assertNull(target("вес 1.05 кг", "1.05"))
        assertNull(target("версия 1.2.3", "1.2"))
        assertNull(target("31.02.2026", "31"), "no such day")
        assertEquals(java.time.LocalDate.of(2026, 12, 20), PageLinks.dateOf("date:2026-12-20"))
    }

    @Test fun anAddressWinsOverWhatIsInIt() {
        val t = "https://kpi.ua/doc?d=12.03.2026&mail=a@b.cc"
        val all = PageLinks.all(t, today)
        assertEquals(1, all.size)
        assertEquals(PageLinks.Kind.WEB, all[0].kind)
    }
}
