package ee.nano.quality

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IpadWindowingPlistSourceTest {

    private val plist = repoFile("iosApp/iosApp/Info.plist").readText()

    @Test
    fun `the ipad takes all four orientations`() {
        assertEquals(
            listOf(
                "UIInterfaceOrientationPortrait",
                "UIInterfaceOrientationPortraitUpsideDown",
                "UIInterfaceOrientationLandscapeLeft",
                "UIInterfaceOrientationLandscapeRight",
            ),
            stringArray("UISupportedInterfaceOrientations~ipad"),
        )
    }

    @Test
    fun `the window is resizable and the app has one scene`() {
        assertFalse("UIRequiresFullScreen blocks Split View, Slide Over and Stage Manager", plist.contains("UIRequiresFullScreen"))
        assertTrue(
            "UIApplicationSupportsMultipleScenes must stay false until the multi-scene guard is rechecked",
            Regex("""<key>UIApplicationSupportsMultipleScenes</key>\s*<false/>""").containsMatchIn(plist),
        )
    }

    @Test
    fun `the app is built for iphone and ipad`() {
        val project = repoFile("iosApp/project.yml").readText()
        assertTrue(Regex("""TARGETED_DEVICE_FAMILY:\s*"1,2"""").containsMatchIn(project))
    }

    private fun stringArray(key: String): List<String> {
        val array = Regex("""<key>${Regex.escape(key)}</key>\s*<array>(.*?)</array>""", RegexOption.DOT_MATCHES_ALL)
            .find(plist)?.groupValues?.get(1) ?: return emptyList()
        return Regex("""<string>([^<]*)</string>""").findAll(array).map { it.groupValues[1] }.toList()
    }
}
