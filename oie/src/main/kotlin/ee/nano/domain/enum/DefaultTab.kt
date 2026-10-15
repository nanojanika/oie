package ee.nano.domain.enum

enum class DefaultTab(val key: String) {
    SYMPTOM("symptom"),
    ALLERGY("allergy"),
    OIE("oie");

    companion object {
        fun fromKeyOrNull(key: String?): DefaultTab? = entries.find { it.key == key }
    }
}
