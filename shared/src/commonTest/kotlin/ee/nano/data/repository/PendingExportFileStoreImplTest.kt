package ee.nano.data.repository

import ee.nano.testsupport.FakeCacheFileSystem

class PendingExportFileStoreImplTest : PendingExportFileStoreImplScenarios() {

    override fun newCacheFileSystem(): CacheFileSystem = FakeCacheFileSystem()
}
