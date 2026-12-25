package ee.nano.domain.model

enum class DoseGroup {
    CHOSEN,
    OTHER_ONLY,
    NONE
}

data class DayDoses(val group: DoseGroup, val alsoOther: Boolean = false)
