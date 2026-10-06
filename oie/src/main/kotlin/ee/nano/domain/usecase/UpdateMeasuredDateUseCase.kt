package ee.nano.domain.usecase

import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.DateRange
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.util.DateUtils

class UpdateMeasuredDateUseCase(
    private val contextRepo: ISelectedContextRepository
) {

    fun setLastMeasuredDate(date: String?, station: OieStation): Boolean {
        val current = contextRepo.selectedContext.value
        if (current.station != station) return false
        if (current.lastMeasuredDate == date) return true
        contextRepo.updateContext(current.copy(lastMeasuredDate = date))

        if (date != null) {
            val nextDay = DateUtils.nextDay(date)
            val currentRange = contextRepo.selectedContext.value.forecastDateRange
            if (currentRange.startIso != nextDay) {
                val end = currentRange.endIso ?: DateUtils.daysAhead(FORECAST_HORIZON_DAYS - 1)
                setForecastDateRange(nextDay, end)
            }
        }
        return true
    }

    fun setForecastDateRange(start: String, end: String) {
        val minDate = contextRepo.selectedContext.value.lastMeasuredDate?.let { DateUtils.nextDay(it) } ?: DateUtils.today()
        val safeStart = if (start < minDate) minDate else start
        val maxEnd = DateUtils.addDays(safeStart, FORECAST_HORIZON_DAYS - 1)
        val safeEnd = when {
            end < safeStart -> safeStart
            end > maxEnd -> maxEnd
            else -> end
        }
        contextRepo.updateContext(contextRepo.selectedContext.value.copy(
            forecastDateRange = DateRange.of(safeStart, safeEnd)
        ))
    }

    companion object {
        const val FORECAST_HORIZON_DAYS = 4
    }
}
