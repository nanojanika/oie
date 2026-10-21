package ee.nano.data.repository

import org.junit.Rule
import org.junit.rules.TemporaryFolder

class PendingExportFileStoreImplJvmTest : PendingExportFileStoreImplScenarios() {

    @get:Rule
    val temp = TemporaryFolder()

    override fun newCacheFileSystem(): CacheFileSystem = JvmCacheFileSystem(temp.root)
}
