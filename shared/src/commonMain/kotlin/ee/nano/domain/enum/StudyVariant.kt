package ee.nano.domain.enum

enum class StudyVariant {
    A,
    B;

    companion object {
        fun fromStored(value: String?): StudyVariant = entries.firstOrNull { it.name == value } ?: A
    }
}
