package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncProfileStoreBoundarySourceTest {

    @Test
    fun `only sync, di and the store itself name the sync profile store`() {
        val users = productionSources()
            .filter { NAME.containsMatchIn(kotlinWithoutComments(it.readText())) }
            .map { it.packagePath }
        assertTrue("the scan found ${users.size} files", users.size >= MIN_USERS)

        assertEquals(emptyList<String>(), users.filterNot { path -> ALLOWED.any { path.startsWith(it) } })
    }

    private companion object {
        val NAME = Regex("""\bISyncProfileStore\b""")
        val ALLOWED = listOf("sync/", "di/", "data/local/UserProfileStore.kt", "domain/repository/ISyncProfileStore.kt")
        const val MIN_USERS = 6
    }
}
