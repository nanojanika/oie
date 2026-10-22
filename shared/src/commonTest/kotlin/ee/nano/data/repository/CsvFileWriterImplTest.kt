package ee.nano.data.repository

import ee.nano.testsupport.FakeCacheFileSystem

class CsvFileWriterImplTest : CsvFileWriterImplScenarios() {

    private lateinit var fake: FakeCacheFileSystem

    override fun newCacheFileSystem(nowMillis: () -> Long): CacheFileSystem = FakeCacheFileSystem(nowMillis).also { fake = it }

    override fun setLastModified(path: String, millis: Long) = fake.setLastModified(path, millis)

    override fun readBytes(path: String): ByteArray? = fake.readBytes(path)

    override fun newDocuments(): TestDocuments = InMemoryDocuments()
}
