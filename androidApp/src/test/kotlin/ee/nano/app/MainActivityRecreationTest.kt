package ee.nano.app

import android.app.Application
import android.content.ComponentName
import android.content.pm.ActivityInfo
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class MainActivityRecreationTest {

    @Test
    fun `main activity handles only android 17's default configuration changes itself`() {
        val context = RuntimeEnvironment.getApplication()
        val info = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
        assertEquals(
            "expected keyboard, keyboard hidden, navigation, touchscreen and colour mode (0x4078) only",
            ANDROID_17_DEFAULTS,
            info.configChanges and (ActivityInfo.CONFIG_MCC or ActivityInfo.CONFIG_MNC).inv()
        )
    }

    @Test
    fun `the manifest declares no configuration handling of its own`() {
        listOf("androidApp/src/main/AndroidManifest.xml", "shared/src/androidMain/AndroidManifest.xml").forEach { path ->
            val manifest = repoFile(path).readText()
            assertFalse(path, manifest.contains("android:configChanges"))
            assertFalse(path, manifest.contains("android:recreateOnConfigChanges"))
        }
    }

    @Test
    fun `no resource depends on a configuration android 17 no longer recreates the activity for`() {
        val qualified = listOf("androidApp/src", "shared/src").flatMap { root ->
            repoFile(root).walkTopDown().filter { it.isDirectory && it.parentFile?.name == "res" }
                .filter { dir -> dir.name.split('-').drop(1).any { it in NON_RECREATING_QUALIFIERS } }
                .map { it.path }.toList()
        }
        assertEquals(emptyList<String>(), qualified)
    }

    private companion object {
        val NON_RECREATING_QUALIFIERS = setOf(
            "keysexposed", "keyshidden", "keyssoft", "nokeys", "qwerty", "12key",
            "navexposed", "navhidden", "nonav", "dpad", "trackball", "wheel",
            "notouch", "finger", "stylus", "widecg", "nowidecg", "highdr", "lowdr",
        )
        const val ANDROID_17_DEFAULTS = ActivityInfo.CONFIG_KEYBOARD or ActivityInfo.CONFIG_KEYBOARD_HIDDEN or
            ActivityInfo.CONFIG_NAVIGATION or ActivityInfo.CONFIG_TOUCHSCREEN or ActivityInfo.CONFIG_COLOR_MODE
    }
}
