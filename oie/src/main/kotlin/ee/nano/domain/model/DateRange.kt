package ee.nano.domain.model

data class DateRange(
    val startIso: String? = null,
    val endIso: String? = null
) {
    val bounds: Pair<String, String>?
        get() {
            val start = startIso
            val end = endIso
            return if (start.isNullOrBlank() || end.isNullOrBlank()) null else start to end
        }

    val isComplete: Boolean get() = bounds != null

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
