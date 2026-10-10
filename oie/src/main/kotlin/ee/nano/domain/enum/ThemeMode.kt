package ee.nano.domain.enum

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT  -> false
        DARK   -> true
    }

    companion object {
        val DEFAULT = LIGHT

        fun fromKey(key: String?): ThemeMode = entries.find { it.key == key } ?: DEFAULT
    }
}
