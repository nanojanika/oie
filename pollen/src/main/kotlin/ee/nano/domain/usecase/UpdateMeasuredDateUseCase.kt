package ee.nano.domain.usecase

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.repository.ISelectedContextRepository

class UpdateMeasuredDateUseCase(
    private val contextRepo: ISelectedContextRepository
) {

    fun setLastMeasuredDate(date: String?, station: PollenStation): Boolean {
        var accepted = false
        contextRepo.transformContext { current ->
            accepted = current.station == station
            if (accepted && current.lastMeasuredDate != date) current.copy(lastMeasuredDate = date) else current
        }
        return accepted
    }
}
