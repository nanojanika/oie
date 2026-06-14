package ee.nano.domain.enum

enum class DefaultTab(val key: String, val labelEt: String) {
    SYMPTOM("symptom", "Sümptom"),
    ALLERGY("allergy", "Allergia"),
    OIE("oie",   "Õietolm");

    companion object {
        fun fromKey(key: String): DefaultTab =
            entries.find { it.key == key } ?: SYMPTOM
    }
}
