package ee.nano.app

import android.app.Application
import android.content.Context
import androidx.compose.ui.graphics.toArgb
import ee.nano.R
import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import ee.nano.ui.theme.DarkColors
import ee.nano.ui.theme.LightColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class StartingWindowThemeTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun `the saved theme picks the matching starting theme`() {
        assertEquals(R.style.Theme_Oie_Starting_Dark, startingWindowTheme(darkTheme = true))
        assertEquals(R.style.Theme_Oie_Starting_Light, startingWindowTheme(darkTheme = false))
    }

    @Test
    fun `the starting themes draw the compose backgrounds`() {
        assertEquals(DarkColors.background.toArgb(), splashBackground(R.style.Theme_Oie_Starting_Dark))
        assertEquals(LightColors.background.toArgb(), splashBackground(R.style.Theme_Oie_Starting_Light))
    }

    @Test
    fun `the manifest theme starts dark, never light`() {
        assertEquals(DarkColors.background.toArgb(), splashBackground(R.style.Theme_Oie))
    }

    @Test
    fun `the manifest theme shows no preview window before the splash api`() {
        val attrs = context.obtainStyledAttributes(
            R.style.Theme_Oie, intArrayOf(android.R.attr.windowDisablePreview)
        )
        try {
            assertTrue(attrs.getBoolean(0, false))
        } finally {
            attrs.recycle()
        }
    }

    @Test
    fun `the activity records the next launch's splash theme with the bars`() {
        val source = kotlinWithoutComments(
            repoFile("oie/src/main/kotlin/ee/nano/app/MainActivity.kt").readText()
        )
        assertTrue(source.contains("private fun applySystemBars("))
        val body = source.substringAfter("private fun applySystemBars(").substringBefore("\n    }\n")
        assertTrue(body.contains("Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU"))
        assertTrue(body.contains("splashScreen.setSplashScreenTheme(startingWindowTheme(darkTheme))"))
        assertTrue(source.contains("applySystemBars(darkTheme = get<IUserProfileRepository>().isDarkTheme())"))
        assertTrue(source.contains("LaunchedEffect(darkTheme) { applySystemBars(darkTheme) }"))
    }

    @Test
    fun `no theme follows the system night mode`() {
        val res = repoFile("oie/src/main/res")
        val nightDirs = res.listFiles().orEmpty().filter { it.name.contains("night") }
        assertTrue("night resource dirs: $nightDirs", nightDirs.isEmpty())
        res.walkTopDown().filter { it.extension == "xml" }.forEach {
            assertFalse(it.path, it.readText().contains("DayNight"))
        }
    }

    @Test
    fun `before api 31 the base theme disables the preview and sets no splash`() {
        val base = repoFile("oie/src/main/res/values/themes.xml").readText()
        val baseStyle = base.substringAfter("<style name=\"Base.Theme.Oie\"").substringBefore("</style>")
        assertTrue(baseStyle.contains("<item name=\"android:windowDisablePreview\">true</item>"))
        assertTrue(base.contains("<style name=\"Theme.Oie\" parent=\"Base.Theme.Oie\""))
        assertFalse(base.contains("windowSplashScreenBackground"))
        val v31 = repoFile("oie/src/main/res/values-v31/themes.xml").readText()
        assertTrue(v31.contains("<style name=\"Theme.Oie\" parent=\"Base.Theme.Oie\">"))
    }

    private fun splashBackground(style: Int): Int {
        val attrs = context.obtainStyledAttributes(
            style, intArrayOf(android.R.attr.windowSplashScreenBackground)
        )
        try {
            assertTrue("windowSplashScreenBackground missing", attrs.hasValue(0))
            return attrs.getColor(0, 0)
        } finally {
            attrs.recycle()
        }
    }
}
