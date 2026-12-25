package ee.nano.domain.usecase

import ee.nano.domain.analysis.EffectivenessCalculator
import ee.nano.domain.analysis.FilterableEffectiveness
import ee.nano.domain.analysis.LoadedPollen
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.*
import ee.nano.domain.model.isAnalysisRangeTooLong
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.model.savedCopyUpTo
import ee.nano.domain.repository.IPollenRepository
import ee.nano.util.DateUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow

private const val ISO_DATE_LENGTH = 10

class GetEffectivenessTimelineUseCase(
    private val pollenRepository:   IPollenRepository,
    private val evidenceRepository: IEffectivenessEvidenceRepository
) {

    fun observeEvidenceChanges(target: PersonTarget): Flow<Unit> =
        evidenceRepository.observeEvidenceChanges(target)

    suspend fun load(
        startDate: String,
        endDate:   String,
        target:    PersonTarget,
        station:   PollenStation = PollenStation.DEFAULT
    ): Result<FilterableEffectiveness> = try {
        val start = startDate.take(ISO_DATE_LENGTH)
        val end = endDate.take(ISO_DATE_LENGTH)
        val rangeError = rangeErrorOf(start, end)
        if (rangeError == null) loadRange(start, end, target, station) else Result.Error(rangeError)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.Error("Failed to fetch effectiveness analysis: ${e.message}", e)
    }

    private fun rangeErrorOf(start: String, end: String): String? = when {
        start > end -> "Invalid date range"
        isAnalysisRangeTooLong(start, end) -> "Date range too large (max 1 year)"
        else -> null
    }

    private suspend fun loadRange(start: String, end: String, target: PersonTarget, station: PollenStation): Result<FilterableEffectiveness> =
        when (val evidence = evidenceRepository.getEvidenceInRange(start, end, target)) {
            is Result.Error -> Result.Error(evidence.message, evidence.cause)
            is Result.Loading -> Result.Loading
            is Result.Success -> withPollen(evidence.data, DateUtils.generateDateSequence(start, end).toList(), station)
        }

    private class FetchedPollen(val station: PollenStation, val readings: List<PollenMeasurement>?, val failure: Exception?)

    private suspend fun withPollen(evidence: EffectivenessEvidence, days: List<String>, station: PollenStation): Result<FilterableEffectiveness> {
        val recordStations = recordStationsByDate(evidence)
        val stations = recordStations.values.flatten().toSet() + station
        val fetched = fetchPollen(stations, "${DateUtils.isoToApiFormat(days.first())},${DateUtils.isoToApiFormat(days.last())}")
        val unavailable = fetched.filter { it.readings == null }.map { it.station }.toSet()
        if (unavailable == stations) {
            val cause = fetched.firstNotNullOfOrNull { it.failure }
            return Result.Error("Failed to fetch effectiveness analysis: ${cause?.message}", cause)
        }
        val stationsOf = { date: String -> recordStations[date] ?: setOf(station) }
        val byStation = fetched.mapNotNull { loaded -> loaded.readings?.let { loaded.station to indexByDate(it) } }.toMap()
        return Result.Success(
            EffectivenessCalculator(
                days = days,
                evidence = evidence,
                pollen = LoadedPollen(
                    byDate = days.associateWith { date -> highestOf(stationsOf(date).mapNotNull { byStation[it]?.get(date) }) },
                    unknownDays = days.filterTo(HashSet()) { date -> stationsOf(date).all { it in unavailable } },
                    unavailableStations = unavailable,
                    savedCopyUpTo = fetched.flatMap { it.readings.orEmpty() }.savedCopyUpTo()
                ),
                selectedStation = station.takeIf { days.any { it !in recordStations } }
            )
        )
    }

    private fun recordStationsByDate(evidence: EffectivenessEvidence): Map<String, Set<PollenStation>> =
        (evidence.diaryEntries.map { it.date to it.stationId } + evidence.symptomMarks.map { it.date to it.stationId })
            .groupBy({ (date, _) -> DateUtils.dayKey(date) }, { (_, stationId) -> PollenStation.fromIdOrDefault(stationId) })
            .mapValues { (_, stations) -> stations.toSet() }

    private suspend fun fetchPollen(stations: Set<PollenStation>, apiRange: String): List<FetchedPollen> = coroutineScope {
        stations.map { station ->
            async {
                try {
                    FetchedPollen(station, pollenRepository.getPollenData(apiRange, station), null)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    FetchedPollen(station, null, e)
                }
            }
        }.awaitAll()
    }

    private fun highestOf(perStation: List<Map<PollenIndicator, Float>>): Map<PollenIndicator, Float> =
        perStation.flatMap { it.entries }.groupBy({ it.key }, { it.value }).mapValues { (_, values) -> values.max() }

    private fun indexByDate(pollenData: List<PollenMeasurement>): Map<String, Map<PollenIndicator, Float>> {
        val byDate = HashMap<String, MutableMap<PollenIndicator, Float>>()
        pollenData.forEach { measurement ->
            if (measurement.isForecast) return@forEach
            val indicator = PollenIndicator.fromId(measurement.indicator) ?: return@forEach
            val value = measurement.concentration?.takeIf { it > 0f } ?: return@forEach
            val date = measurement.date
            val values = byDate.getOrPut(date) { mutableMapOf() }
            val previous = values[indicator]
            if (previous == null || value > previous) values[indicator] = value
        }
        return byDate
    }
}
