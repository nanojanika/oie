package ee.nano.domain.model

import ee.nano.util.DateUtils
import java.time.DateTimeException

const val MAX_ANALYSIS_RANGE_DAYS = 366

fun isAnalysisRangeTooLong(startIso: String, endIso: String): Boolean = try {
    DateUtils.daysBetween(startIso.take(ISO_DATE_LENGTH), endIso.take(ISO_DATE_LENGTH)) > MAX_ANALYSIS_RANGE_DAYS
} catch (_: DateTimeException) {
    false
}

private const val ISO_DATE_LENGTH = 10
