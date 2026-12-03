package app.wanki.ui.theme

/** The look of the whole interface, chosen in settings; independent of the light/dark mode ([ThemeMode]). */
enum class AppStyle(val title: String, val subtitle: String, /** The mode while the user has not chosen one. */ val defaultMode: ThemeMode) {
    MINIMAL("Светлый минимализм", "Белый, тонкие линии, синий акцент", ThemeMode.SYSTEM),
    STUDIO("Тёмная студия", "Плотно и контрастно, фиолетовый акцент", ThemeMode.DARK),
    PAPER("Современная бумага", "Тёплый крем, заголовки с засечками", ThemeMode.SYSTEM),
    EXPRESSIVE("Яркий Material You", "Крупные скругления, цвета обоев на Android 12+", ThemeMode.SYSTEM);

    companion object {
        /** The style closest to what the app looked like before styles existed. */
        val DEFAULT = PAPER

        /** The style stored as [name]; unknown values (a backup from a newer version) fall back to [DEFAULT]. */
        fun of(name: String): AppStyle = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** Light, dark or as in the system; [key] is the value stored in settings. */
enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "Как в системе"),
    LIGHT("light", "Светлая"),
    DARK("dark", "Тёмная");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        /** The stored mode; when none was ever chosen the style decides («Тёмная студия» starts dark). */
        fun resolve(stored: String, style: AppStyle): ThemeMode = entries.firstOrNull { it.key == stored } ?: style.defaultMode
    }
}
