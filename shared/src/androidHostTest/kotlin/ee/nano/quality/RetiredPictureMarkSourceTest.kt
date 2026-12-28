package ee.nano.quality

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetiredPictureMarkSourceTest {

    @Test
    fun `only the old migrations and the cloud deletion name the picture mark or its icons`() {
        val sources = productionSources(EXTENSIONS) + testSources(EXTENSIONS) +
            sourcesIn(listOf(repoRootDir.resolve("iosApp/iosApp")), EXTENSIONS)
        assertTrue("Scanned only ${sources.size} files", sources.size > 500)

        val naming = sources.filter { RETIRED.containsMatchIn(it.readText()) || RETIRED.containsMatchIn(it.name) }.map { it.path }.toSet()

        assertEquals("The picture mark is gone: remove the name, or keep it in the old migrations only", ALLOWED, naming)
    }

    @Test
    fun `the retired names are recognised in every spelling`() {
        listOf(
            "QuickMark",
            "quick_marks",
            "quickMarks",
            "QUICK_MARK",
            "quick mark",
            "pictureMark",
            "Picture marks",
            "customIcons",
            "custom_icons",
            "Pildimärgised"
        )
            .forEach { assertTrue(it, RETIRED.containsMatchIn(it)) }
        listOf("a quick tap", "QUICKBOOT_POWERON", "a mark and a quick unmark", "onAddCustom(name, icon)", "customSymptomIcon")
            .forEach { assertTrue(it, !RETIRED.containsMatchIn(it)) }
    }

    private companion object {
        val EXTENSIONS = setOf("kt", "swift", "xml", "csv", "json", "strings", "plist")
        val RETIRED = Regex("""quick[ _-]?mark|picture[ _-]?mark|custom[ _-]?icon|pildim[äa]r""", RegexOption.IGNORE_CASE)

        private const val COMMON_TEST = "shared/src/commonTest/kotlin/ee/nano/data/local"
        private const val HOST_TEST = "shared/src/androidHostTest/kotlin/ee/nano"

        val ALLOWED = setOf(
            "shared/src/commonMain/kotlin/ee/nano/data/local/DiaryDatabase.kt",
            "shared/src/commonMain/kotlin/ee/nano/sync/SyncTarget.kt",
            "$COMMON_TEST/DiaryDatabaseLegacyMigrationTest.kt",
            "$COMMON_TEST/SqlQueryLogTest.kt",
            "$HOST_TEST/data/local/DiaryDatabaseMigrationRegistrationTest.kt",
            "$HOST_TEST/data/local/Room2FileCompatibilityTest.kt",
            "$HOST_TEST/quality/RetiredPictureMarkSourceTest.kt",
            "androidApp/src/androidTest/kotlin/ee/nano/data/local/DiaryDatabaseMigrationTest.kt",
        )
    }
}
