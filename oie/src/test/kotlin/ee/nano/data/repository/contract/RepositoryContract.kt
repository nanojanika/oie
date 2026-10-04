package ee.nano.data.repository.contract

import android.app.Application
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
abstract class RepositoryContract<R : Any> {

    protected abstract fun createRepository(): R

    protected val repository: R by lazy { createRepository() }
}
