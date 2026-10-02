package ee.nano.data.repository.contract

import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository

class SymptomCatalogFakeContractTest : SymptomCatalogContract() {
    override fun createRepository(): ISymptomCatalogRepository = FakeSymptomCatalogRepository()
}
