package ee.nano.data.repository.contract

import ee.nano.domain.repository.IMedicationRepository
import ee.nano.testsupport.FakeMedicationRepository

class MedicationFakeContractTest : MedicationContract() {
    override fun createRepository(): IMedicationRepository = FakeMedicationRepository()
}
