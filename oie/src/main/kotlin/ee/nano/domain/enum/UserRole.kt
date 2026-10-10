package ee.nano.domain.enum

enum class UserRole(val key: String) {
    CHILD("child"),
    PARENT("parent");

    companion object {
        fun fromKey(key: String): UserRole =
            entries.find { it.key == key } ?: CHILD
    }
}
