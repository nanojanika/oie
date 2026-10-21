package ee.nano.domain.model

import ee.nano.domain.enum.PollenIndicator
import ee.nano.util.DateUtils

fun measuredIndicatorIds(): String = PollenIndicator.entries.map { it.id }.sorted().joinToString(",")

fun measuredLookupRange(startIso: String, endIso: String, today: String): String {
    val lookupEnd = if (endIso < today && endIso >= DateUtils.addDays(today, -FORECAST_PAST_DAYS)) today else endIso
    return "${DateUtils.isoToApiFormat(startIso)},${DateUtils.isoToApiFormat(lookupEnd)}"
}
