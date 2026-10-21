package ee.nano.testsupport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RepoFileTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `a start outside any repository falls through to the next start`() {
        val repo = fakeRepo("repo")
        val outside = temp.newFolder("elsewhere", "deep")

        assertEquals(repo.canonicalFile, findRepoRoot(listOf(outside, File(repo, "shared/build/classes")))?.canonicalFile)
    }

    @Test
    fun `another gradle project around a start is not taken for this repository`() {
        val other = temp.newFolder("other")
        File(other, "settings.gradle.kts").writeText("")
        val repo = fakeRepo("repo")

        assertEquals(repo.canonicalFile, findRepoRoot(listOf(File(other, "sub"), File(repo, "shared")))?.canonicalFile)
    }

    @Test
    fun `no start inside the repository finds nothing`() {
        assertNull(findRepoRoot(listOf(temp.newFolder("nowhere"))))
    }

    @Test
    fun `this checkout is found from the test run`() {
        assertTrue(repoFile("settings.gradle.kts").isFile)
        assertTrue(!repoPath("shared/src/commonMain/kotlin/ee/nano/NoSuchFile.kt").exists())
    }

    private fun fakeRepo(name: String): File {
        val repo = temp.newFolder(name)
        File(repo, "settings.gradle.kts").writeText("")
        File(repo, "shared/src").mkdirs()
        File(repo, "shared/build/classes").mkdirs()
        return repo
    }
}
