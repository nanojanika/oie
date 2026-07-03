package ee.nano.domain.model

data class DateRange(
    val startIso: String? = null,
    val endIso: String? = null
) {
    val isComplete: Boolean get() = !startIso.isNullOrBlank() && !endIso.isNullOrBlank()

    fun normalized(): DateRange {
        val start = startIso
        val end = endIso
        return if (!start.isNullOrBlank() && !end.isNullOrBlank() && start > end) {
            copy(startIso = end, endIso = start)
        } else {
            this
        }
    }

    companion object {
        fun of(startIso: String?, endIso: String?): DateRange =
            DateRange(startIso, endIso).normalized()
    }
}
