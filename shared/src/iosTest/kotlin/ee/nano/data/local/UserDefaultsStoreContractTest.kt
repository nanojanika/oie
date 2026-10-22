package ee.nano.data.local

import platform.Foundation.NSUserDefaults
import kotlin.test.AfterTest

class UserDefaultsStoreContractTest : KeyValueStoreContractTest() {

    private val suiteName = "ee.nano.test.key-value-store-contract"

    override fun newStore(): KeyValueStore {
        NSUserDefaults(suiteName = suiteName).removePersistentDomainForName(suiteName)
        return UserDefaultsStore(suiteName)
    }

    @AfterTest
    fun removeSuite() {
        NSUserDefaults(suiteName = suiteName).removePersistentDomainForName(suiteName)
    }
}
