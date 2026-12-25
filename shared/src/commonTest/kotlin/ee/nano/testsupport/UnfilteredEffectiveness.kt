package ee.nano.testsupport

import ee.nano.domain.analysis.FilterableEffectiveness
import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.Result
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase

internal suspend operator fun GetEffectivenessTimelineUseCase.invoke(
    startDate: String,
    endDate: String,
    target: PersonTarget,
    station: PollenStation = PollenStation.DEFAULT
): Result<EffectivenessAnalysis> = when (val loaded = load(startDate, endDate, target, station)) {
    is Result.Success -> Result.Success(loaded.data.withFilter(OverlapFilter()))
    is Result.Error -> loaded
    is Result.Loading -> loaded
}

internal fun loadedEffectiveness(analysis: EffectivenessAnalysis): Result<FilterableEffectiveness> =
    Result.Success(FilterableEffectiveness { analysis })
