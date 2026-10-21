package ee.nano.domain.model

internal fun symptomFeelingByDate(
    sources: List<Map<String, List<DiarySymptom>>>,
    monitoredIds: Set<Long>
): Map<String, Int> =
    sources
        .flatMap { it.entries }
        .flatMap { (date, symptoms) -> symptoms.map { date to it } }
        .filter { (_, s) -> monitoredIds.isEmpty() || s.symptomId in monitoredIds }
        .mapNotNull { (date, s) -> s.severity?.takeIf { it in 1..5 }?.let { date to it } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, feelings) -> feelings.max() }
