package ee.nano.domain.enum

enum class UserRole(val key: String, val labelEt: String) {
    CHILD("child",   "Laps"),
    PARENT("parent", "Vanem");

    companion object {
        fun fromKey(key: String): UserRole =
            entries.find { it.key == key } ?: CHILD
    }
}
