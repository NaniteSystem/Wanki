package app.wanki.data

/** «1 страница», «2 страницы», «5 страниц». */
object RussianCount {
    fun form(n: Int, one: String, few: String, many: String): String = when {
        n % 100 in 11..14 -> many
        n % 10 == 1 -> one
        n % 10 in 2..4 -> few
        else -> many
    }

    fun pages(n: Int): String = "$n " + form(n, "страница", "страницы", "страниц")
}
