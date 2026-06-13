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

enum class SortMode(val labelEt: String, val labelEn: String) {
    BY_VALUE("Väärtus", "Value"),
    BY_NAME("Nimi",     "Name"),
    BY_TREND("Trend",   "Trend");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}

enum class ActiveTab(val labelEt: String, val labelEn: String) {
    CURRENT("Trendid",   "Trends"),
    HISTORY("Väärtused", "Values");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}

enum class NavSection(val labelEt: String, val labelEn: String) {
    OIE("Õietolm",  "Oie"),
    DIARY("Päevik",    "Diary"),
    ANALYSIS("Analüüs", "Analysis"),
    SETTINGS("Seaded", "Settings");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}

enum class AnalysisViewMode { GRAPH, TABLE }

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
