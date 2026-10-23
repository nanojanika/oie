package ee.nano.ui.analysis

import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.HealthEvent
import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import java.time.DateTimeException

internal const val TREND_LEGEND_HEALTH_ENTRY_LIMIT = 10

private const val ALLERGEN_ICON = "🤧"

internal data class InBetweenSymptomDay(
    val date:         String,
    val leftIndex:    Int,
    val rightIndex:   Int,
    val fraction:     Float,
    val isMarkedDay:  Boolean,
    val badgeFeeling: Int?
)

internal fun symptomDayBadgeFeeling(feeling: Int?, isMarkedDay: Boolean): Int? =
    if (isMarkedDay) null else feeling?.coerceIn(1, 5)

internal fun inBetweenSymptomDays(
    markedDates:           Set<String>,
    allDates:              List<String>,
    symptomSeverityByDate: Map<String, Int>,
    healthEventsByDate:    Map<String, HealthEvent>
): List<InBetweenSymptomDay> {
    if (allDates.size < 2 || markedDates.isEmpty()) return emptyList()
    val onGrid = allDates.toHashSet()
    val first  = allDates.first()
    val last   = allDates.last()
    return markedDates.sorted()
        .filter { it !in onGrid && it > first && it < last }
        .mapNotNull { date ->
            val leftIndex  = allDates.indexOfLast { it < date }
            val rightIndex = allDates.indexOfFirst { it > date }
            if (leftIndex < 0 || rightIndex < 0) return@mapNotNull null
            val span   = daysBetween(allDates[leftIndex], allDates[rightIndex]) ?: return@mapNotNull null
            val offset = daysBetween(allDates[leftIndex], date) ?: return@mapNotNull null
            if (span <= 0 || offset <= 0 || offset >= span) return@mapNotNull null
            val isMarkedDay = healthEventsByDate[date]?.hasMarkedDay == true
            InBetweenSymptomDay(
                date         = date,
                leftIndex    = leftIndex,
                rightIndex   = rightIndex,
                fraction     = offset.toFloat() / span,
                isMarkedDay  = isMarkedDay,
                badgeFeeling = symptomDayBadgeFeeling(symptomSeverityByDate[date], isMarkedDay)
            )
        }
}

internal fun trendLegendShowsMarkedDay(healthEventsByDate: Map<String, HealthEvent>): Boolean =
    healthEventsByDate.values.any { it.hasMarkedDay }

private fun AllergenEvent.displayName(): String = name.trim()
private fun String.nameKey(): String = lowercase()

internal fun healthEventIcons(event: HealthEvent?, allSymptoms: List<SymptomRecord>): List<String> {
    if (event == null) return emptyList()
    val icons = mutableListOf<String>()
    if (event.hasAllergenEvent) {
        val distinctAllergens = event.allergens.distinctBy { it.displayName().nameKey() }.size
        icons.add(if (distinctAllergens > 1) "$ALLERGEN_ICON+" else ALLERGEN_ICON)
    }
    event.symptomIds.forEach { id ->
        val icon = allSymptoms.find { it.id == id }?.icon
        if (!icon.isNullOrEmpty()) icons.add(icon)
    }
    return icons.distinct()
}

internal fun trendLegendHealthEntries(
    healthEventsByDate: Map<String, HealthEvent>,
    allSymptoms:        List<SymptomRecord>,
    lang:               AppLanguage
): List<Pair<String, String>> {
    val events = healthEventsByDate.toSortedMap().values
    val symptoms = events
        .flatMap { event ->
            event.symptomIds.mapNotNull { id ->
                allSymptoms.find { it.id == id }?.let { s -> s.icon to AppStrings.translateSymptomName(s.nameEt, lang) }
            }
        }
        .distinctBy { it.second }
    val allAllergens = events.flatMap { it.allergens }
    val named = allAllergens
        .map { it.displayName() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.nameKey() }
        .sortedBy { it.nameKey() }
        .map { ALLERGEN_ICON to it }
    val unnamed = if (allAllergens.any { it.displayName().isEmpty() }) {
        listOf(ALLERGEN_ICON to AppStrings.get("allergen.name_label", lang))
    } else {
        emptyList()
    }
    val allergens = (named + unnamed).distinctBy { it.second.nameKey() }

    val limit = TREND_LEGEND_HEALTH_ENTRY_LIMIT
    val allergenRoom = minOf(allergens.size, maxOf(limit - symptoms.size, limit / 2))
    val symptomRoom  = limit - allergenRoom
    return symptoms.take(symptomRoom) + allergens.take(allergenRoom)
}

private fun daysBetween(isoA: String, isoB: String): Int? =
    try {
        DateUtils.daysBetween(isoA, isoB)
    } catch (_: DateTimeException) {
        null
    }
