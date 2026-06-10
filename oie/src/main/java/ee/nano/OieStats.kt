package ee.nano

data class OieStats(
    val indicatorId: Int,
    val maxValue: Float,
    val avgValue: Float,
    val peakDate: String,
    val totalReadings: Int,
    val trend: OieTrend,
    val dataPoints: List<Pair<String, Float>>
)

enum class OieTrend {
    UP,
    DOWN,
    STABLE
}

enum class SortMode(val labelEt: String) {
    BY_VALUE("Väärtus"),
    BY_NAME("Nimi"),
    BY_TREND("Trend")
}

enum class ActiveTab(val labelEt: String) {
    CURRENT("Trendid"),
    HISTORY("Vaartused")
}

enum class NavSection(val labelEt: String) {
    OIE("Õietolm"),
    DIARY("Päevik"),
    ANALYSIS("Analüüs"),
    SETTINGS("Seaded")
}

enum class AnalysisViewMode { GRAPH, TABLE }

enum class AnalysisSubTab(val labelEt: String) {
    DATA("Andmed"),
    CORRELATION("Korrelatsioon")
}

data class MedicationPeriodDisplay(
    val medicationName: String,
    val category:       MedicationCategory,
    val startDate:      String,
    val endDate:        String?,
    val status:         MedicationStatus
) {
    fun coversDate(date: String): Boolean =
        date >= startDate && (endDate == null || date <= endDate)
}
