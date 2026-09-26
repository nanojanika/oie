package ee.nano.domain.analysis

import ee.nano.domain.enum.OieSeverity

private fun OieValueSummary.severityBand(): OieSeverity =
    OieSeverity.fromMeasured(averageValue.toString(), indicator)

val OieValueOrdering: Comparator<OieValueSummary> =
    compareByDescending<OieValueSummary> { it.totalCount }
        .thenBy { it.severityBand().ordinal }
        .thenBy { it.indicator.ordinal }

fun hasSeverityTieBreak(values: List<OieValueSummary>): Boolean =
    values.groupBy { it.totalCount }.values.any { tied ->
        tied.map { it.severityBand() }.distinct().size > 1
    }
