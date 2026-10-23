package ee.nano.notification

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class BootReceiverActionsTest {

    private val manifestActions: Set<String> by lazy {
        val receivers = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(repoFile("androidApp/src/main/AndroidManifest.xml"))
            .getElementsByTagName("receiver")
        val boot = (0 until receivers.length).map { receivers.item(it) as Element }
            .single { it.getAttributeNS(ANDROID_NS, "name") == BootReminderReceiver::class.java.name }
        val actions = boot.getElementsByTagName("action")
        (0 until actions.length).map { (actions.item(it) as Element).getAttributeNS(ANDROID_NS, "name") }.toSet()
    }

    @Test
    fun `the manifest filter and the receiver accept the same actions`() {
        assertEquals(RESCHEDULE_ACTIONS, manifestActions)
    }

    @Test
    fun `only protected system broadcasts trigger a replan`() {
        val protectedBroadcasts = setOf(
            "android.intent.action.BOOT_COMPLETED",
            "android.intent.action.MY_PACKAGE_REPLACED",
            "android.intent.action.TIME_SET",
            "android.intent.action.TIMEZONE_CHANGED",
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        )
        assertEquals(protectedBroadcasts, RESCHEDULE_ACTIONS)
        assertTrue(RESCHEDULE_ACTIONS.none { "QUICKBOOT" in it })
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
