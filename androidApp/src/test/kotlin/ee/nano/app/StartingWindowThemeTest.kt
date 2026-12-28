package ee.nano.app

import android.app.Application
import android.content.Context
import androidx.compose.ui.graphics.toArgb
import ee.nano.R
import ee.nano.domain.enum.ThemeMode
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import ee.nano.ui.theme.pollenBackground
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class StartingWindowThemeTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun `the saved theme picks the matching starting theme`() {
        assertEquals(R.style.Theme_Pollen_Starting_Dark, startingWindowTheme(ThemeMode.DARK))
        assertEquals(R.style.Theme_Pollen_Starting_Light, startingWindowTheme(ThemeMode.LIGHT))
        assertEquals(R.style.Theme_Pollen_Starting_System, startingWindowTheme(ThemeMode.SYSTEM))
    }

    @Test
    @Config(qualifiers = "notnight")
    fun `the system starting theme is light on a light phone, and the fixed ones keep their colours`() {
        assertEquals(LIGHT_BACKGROUND, splashBackground(R.style.Theme_Pollen_Starting_System))
        assertEquals(LIGHT_BACKGROUND, splashBackground(R.style.Theme_Pollen_Starting_Light))
        assertEquals(DARK_BACKGROUND, splashBackground(R.style.Theme_Pollen_Starting_Dark))
    }

    @Test
    @Config(qualifiers = "night")
    fun `the system starting theme is dark on a dark phone, and the fixed ones keep their colours`() {
        assertEquals(DARK_BACKGROUND, splashBackground(R.style.Theme_Pollen_Starting_System))
        assertEquals(LIGHT_BACKGROUND, splashBackground(R.style.Theme_Pollen_Starting_Light))
        assertEquals(DARK_BACKGROUND, splashBackground(R.style.Theme_Pollen_Starting_Dark))
        assertEquals(DARK_BACKGROUND, splashBackground(R.style.Theme_Pollen))
    }

    @Test
    fun `the starting themes draw the compose backgrounds`() {
        assertEquals(DARK_BACKGROUND, splashBackground(R.style.Theme_Pollen_Starting_Dark))
        assertEquals(LIGHT_BACKGROUND, splashBackground(R.style.Theme_Pollen_Starting_Light))
    }

    @Test
    fun `the manifest theme starts dark, never light`() {
        assertEquals(DARK_BACKGROUND, splashBackground(R.style.Theme_Pollen))
    }

    @Test
    fun `the manifest theme shows no preview window before the splash api`() {
        val attrs = context.obtainStyledAttributes(
            R.style.Theme_Pollen,
            intArrayOf(android.R.attr.windowDisablePreview)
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
            repoFile("androidApp/src/main/kotlin/ee/nano/app/MainActivity.kt").readText()
        )
        assertTrue(source.contains("private fun applySystemBars("))
        val body = source.substringAfter("private fun applySystemBars(").substringBefore("\n    }\n")
        assertTrue(body.contains("Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU"))
        assertTrue(body.contains("splashScreen.setSplashScreenTheme(startingWindowTheme(themeMode))"))
        assertTrue(source.contains("val themeMode = appViewModel.themeMode.value"))
        assertTrue(source.contains("applySystemBars(themeMode, themeMode.isDark(resources.configuration.isNightMode()))"))
        assertTrue(source.contains("val darkTheme = themeMode.isDarkTheme()"))
        assertTrue(source.contains("LaunchedEffect(themeMode, darkTheme) { applySystemBars(themeMode, darkTheme) }"))
        val lightBranch = body.substringAfter("} else {")
        assertTrue(lightBranch.contains("statusBarStyle = SystemBarStyle.light(transparent, transparent)"))
        assertTrue(lightBranch.contains("navigationBarStyle = SystemBarStyle.light(transparent, transparent)"))
    }

    @Test
    fun `only the system starting theme follows the night mode`() {
        val res = repoFile("androidApp/src/main/res")
        val nightDirs = res.listFiles().orEmpty().filter { it.name.contains("night") }.map { it.name }
        assertEquals(listOf("values-night-v31"), nightDirs)
        val nightFiles = res.resolve("values-night-v31").listFiles().orEmpty().map { it.name }
        assertEquals(listOf("themes.xml"), nightFiles)
        val styles = Regex("<style name=\"([^\"]+)\"")
            .findAll(res.resolve("values-night-v31/themes.xml").readText()).map { it.groupValues[1] }.toList()
        assertEquals(listOf("Theme.Pollen.Starting.System"), styles)
        res.walkTopDown().filter { it.extension == "xml" }.forEach {
            assertFalse(it.path, it.readText().contains("DayNight"))
        }
        val sharedRes = repoFile("shared/src/androidMain/res")
        assertEquals(emptyList<String>(), sharedRes.listFiles().orEmpty().filter { it.name.contains("night") }.map { it.name })
        sharedRes.walkTopDown().filter { it.extension == "xml" }.forEach {
            assertFalse(it.path, it.readText().contains("DayNight"))
        }
    }

    @Test
    fun `before api 31 the base theme disables the preview and sets no splash`() {
        val base = repoFile("androidApp/src/main/res/values/themes.xml").readText()
        val baseStyle = base.substringAfter("<style name=\"Base.Theme.Pollen\"").substringBefore("</style>")
        assertTrue(baseStyle.contains("<item name=\"android:windowDisablePreview\">true</item>"))
        assertTrue(base.contains("<style name=\"Theme.Pollen\" parent=\"Base.Theme.Pollen\""))
        assertFalse(base.contains("windowSplashScreenBackground"))
        val v31 = repoFile("androidApp/src/main/res/values-v31/themes.xml").readText()
        assertTrue(v31.contains("<style name=\"Theme.Pollen\" parent=\"Base.Theme.Pollen\">"))
    }

    private fun splashBackground(style: Int): Int {
        val attrs = context.obtainStyledAttributes(
            style,
            intArrayOf(android.R.attr.windowSplashScreenBackground)
        )
        try {
            assertTrue("windowSplashScreenBackground missing", attrs.hasValue(0))
            return attrs.getColor(0, 0)
        } finally {
            attrs.recycle()
        }
    }

    private companion object {
        val LIGHT_BACKGROUND = pollenBackground(darkTheme = false).toArgb()
        val DARK_BACKGROUND = pollenBackground(darkTheme = true).toArgb()
    }
}
