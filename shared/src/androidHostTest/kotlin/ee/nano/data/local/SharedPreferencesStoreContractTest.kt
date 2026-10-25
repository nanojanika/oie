package ee.nano.data.local

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ee.nano.testsupport.RobolectricSdk
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SharedPreferencesStoreContractTest : KeyValueStoreContractTest() {

    override fun newStore(): KeyValueStore {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("key_value_store_contract", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        return SharedPreferencesStore(prefs)
    }
}
