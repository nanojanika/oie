package ee.nano.data.repository.contract

import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.LocalRow

class LocalDataWipeFakeContractTest : LocalDataWipeContract() {

    private val fake = FakeLocalDataWipe()

    override fun createRepository(): ILocalDataWipe = fake

    override suspend fun seedPerson(targetUid: String?) = fake.seed(PERSON_TABLES.map { LocalRow(it, targetUid) })

    override suspend fun seedCatalog() = fake.seed(CATALOG_TABLES.map { LocalRow(it, null) })

    override suspend fun rows() = fake.rows
}
