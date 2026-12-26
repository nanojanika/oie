package ee.nano.domain.enum

enum class StartView(val key: String, val section: NavSection) {
    POLLEN("pollen", NavSection.POLLEN),
    DIARY("diary", NavSection.DIARY);

    companion object {
        fun fromKeyOrNull(key: String?): StartView? = entries.find { it.key == key }
    }
}
