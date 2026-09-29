package ee.nano.data.local

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DiaryDatabaseSourceTest {

    @Test
    fun `current app uses the original diary database`() {
        val database = sourceFile("src/main/kotlin/ee/nano/data/local/DiaryDatabase.kt").readText()

        assertTrue(database.contains("\"pollen_diary.db\""))
    }

    private fun sourceFile(relativePath: String): File = repoFile("oie/$relativePath")
}
