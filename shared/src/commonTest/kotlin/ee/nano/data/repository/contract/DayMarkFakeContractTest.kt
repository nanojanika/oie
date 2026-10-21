package ee.nano.data.repository.contract

import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.testsupport.FakeDayMarkRepository

class DayMarkFakeContractTest : DayMarkContract() {
    override fun createRepository(): IDayMarkRepository = FakeDayMarkRepository()
}
