package app.wanki.data

import kotlin.test.Test
import kotlin.test.assertEquals

class RussianCountTest {
    @Test
    fun pages() {
        assertEquals(
            listOf("1 страница", "2 страницы", "5 страниц", "11 страниц", "12 страниц", "21 страница", "104 страницы", "111 страниц", "0 страниц"),
            listOf(1, 2, 5, 11, 12, 21, 104, 111, 0).map(RussianCount::pages),
        )
    }
}
