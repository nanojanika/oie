package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenSeverity

private fun PollenValueSummary.severityBand(): PollenSeverity =
    PollenSeverity.fromMeasured(averageValue, indicator)

val PollenValueOrdering: Comparator<PollenValueSummary> =
    compareByDescending<PollenValueSummary> { it.totalCount }
        .thenBy { it.severityBand().ordinal }
        .thenBy { it.indicator.ordinal }

fun hasSeverityTieBreak(values: List<PollenValueSummary>): Boolean =
    values.groupBy { it.totalCount }.values.any { tied ->
        tied.map { it.severityBand() }.distinct().size > 1
    }
