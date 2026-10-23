package ee.nano.app

import android.app.Application
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import ee.nano.R
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import org.xmlpull.v1.XmlPullParser
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class BackupRulesTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private data class Rule(val kind: String, val domain: String, val path: String, val requireFlags: String? = null)

    private fun sectionAttributes(xmlRes: Int): Map<String, Map<String, String>> {
        val parser = app.resources.getXml(xmlRes)
        val attributes = linkedMapOf<String, Map<String, String>>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name in SECTIONS) {
                attributes[parser.name] = (0 until parser.attributeCount).associate { parser.getAttributeName(it) to parser.getAttributeValue(it) }
            }
        }
        return attributes
    }

    private fun sections(xmlRes: Int): Map<String, List<Rule>> {
        val parser = app.resources.getXml(xmlRes)
        val sections = linkedMapOf<String, MutableList<Rule>>()
        var current: String? = null
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            when (parser.name) {
                in SECTIONS -> {
                    current = parser.name
                    check(sections.put(parser.name, mutableListOf()) == null) { "two <${parser.name}> sections" }
                }
                "include", "exclude" -> {
                    val section = checkNotNull(current) { "<${parser.name}> outside a section" }
                    sections.getValue(section) += Rule(
                        parser.name,
                        checkNotNull(parser.getAttributeValue(null, "domain")) { "<${parser.name}> without a domain" },
                        checkNotNull(parser.getAttributeValue(null, "path")) { "<${parser.name}> without a path" },
                        parser.getAttributeValue(null, "requireFlags"),
                    )
                }
            }
        }
        return sections
    }

    private val legacy get() = sections(R.xml.backup_rules)
    private val modern get() = sections(R.xml.data_extraction_rules)

    private val includes = setOf(
        Rule("include", "database", "."),
        Rule("include", "sharedpref", "."),
        Rule("include", "file", "."),
    )

    private fun firestoreCache(projectId: String) = "firestore.%5BDEFAULT%5D.$projectId.%28default%29"

    private fun persistenceKey(appId: String): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        return encoder.encodeToString("[DEFAULT]".toByteArray()) + "+" + encoder.encodeToString(appId.toByteArray())
    }

    private fun firebaseInstallFiles(key: String) = setOf(
        Rule("exclude", "sharedpref", "$AUTH_STORE$key.xml"),
        Rule("exclude", "sharedpref", "com.google.firebase.auth.api.crypto.$key.xml"),
        Rule("exclude", "file", "datastore/FirebaseHeartBeat$key.preferences_pb"),
        Rule("exclude", "sharedpref", "FirebaseHeartBeat$key.xml"),
    )

    private fun List<Rule>.unflagged() = map { it.copy(requireFlags = null) }.distinct()

    private fun sharedPrefsName(className: String): String =
        Class.forName(className).getField("PREFS").get(null) as String

    @Test
    fun `the legacy file and both Android 12 sections carry the same rules`() {
        val legacyRules = legacy.getValue("full-backup-content").unflagged()
        assertEquals(setOf("full-backup-content"), legacy.keys)
        assertEquals(setOf("cloud-backup", "device-transfer"), modern.keys)
        assertEquals(legacyRules, modern.getValue("cloud-backup"))
        assertEquals(legacyRules, modern.getValue("device-transfer"))
    }

    @Test
    fun `cloud backup needs end-to-end encryption and device transfer does not`() {
        val attributes = sectionAttributes(R.xml.data_extraction_rules)
        assertEquals(mapOf("disableIfNoEncryptionCapabilities" to "true"), attributes.getValue("cloud-backup"))
        assertEquals(emptyMap<String, String>(), attributes.getValue("device-transfer"))

        val legacyIncludes = legacy.getValue("full-backup-content").filter { it.kind == "include" }
        assertEquals(
            includes.flatMap { listOf(it.copy(requireFlags = "clientSideEncryption"), it.copy(requireFlags = "deviceToDeviceTransfer")) }.toSet(),
            legacyIncludes.toSet()
        )
        assertEquals(legacyIncludes.size, legacyIncludes.toSet().size)
        assertTrue(legacy.getValue("full-backup-content").filter { it.kind == "exclude" }.all { it.requireFlags == null })
        assertTrue(modern.values.flatten().all { it.requireFlags == null })
    }

    @Test
    fun `whole domains are included and only the device-bound files and caches are left out`() {
        val rules = legacy.getValue("full-backup-content").unflagged().toSet()
        assertEquals(includes, rules.filter { it.kind == "include" }.toSet())

        val cache = rules.single { it.kind == "exclude" && it.path.startsWith("firestore.") && it.path.endsWith("%28default%29") }.path
        val authKey = rules.single { it.kind == "exclude" && it.path.startsWith(AUTH_STORE) }.path.removePrefix(AUTH_STORE).removeSuffix(".xml")
        val expectedExcludes = setOf(
            Rule("exclude", "database", "pollen_diary.db-shm"),
            Rule("exclude", "database", "pollen_diary.db.lck"),
            Rule("exclude", "database", cache),
            Rule("exclude", "database", "$cache-journal"),
            Rule("exclude", "database", "$cache-wal"),
            Rule("exclude", "database", "$cache-shm"),
            Rule("exclude", "sharedpref", "${sharedPrefsName(EXACT_ALARM_GRANT)}.xml"),
            Rule("exclude", "sharedpref", "${sharedPrefsName(REMINDER_FIRE_LOG)}.xml"),
            Rule("exclude", "sharedpref", "com.google.firebase.auth.api.crypto.GenericIdpKeyset.xml"),
            Rule("exclude", "file", "profileInstalled"),
        ) + firebaseInstallFiles(authKey)
        assertEquals(expectedExcludes, rules.filter { it.kind == "exclude" }.toSet())
    }

    @Test
    fun `the diary and the identity prefs are never excluded`() {
        val excluded = legacy.getValue("full-backup-content").filter { it.kind == "exclude" }.map { it.path }
        listOf("pollen_diary.db", "pollen_diary.db-wal", "user_profile.xml", ".").forEach {
            assertFalse("$it must be backed up", it in excluded)
        }
    }

    @Test
    fun `the persistence key matches Firebase's own encoding and the rules use pollen's app`() {
        val key = "W0RFRkFVTFRd+MTowMDAwMDAwMDAwMDA6YW5kcm9pZDowMDAwMDAwMDAwMDAwMDAwMDAwMDAw"
        assertEquals(key, persistenceKey(POLLEN_APP_ID))
        val excluded = legacy.getValue("full-backup-content").filter { it.kind == "exclude" }.toSet()
        val missing = firebaseInstallFiles(key) - excluded
        assertTrue("not excluded: $missing", missing.isEmpty())
    }

    @Test
    fun `the excluded Auth session, keyset and heartbeat are this build's Firebase app`() {
        val appId = app.getString(R.string.google_app_id)
        assumeTrue("placeholder google-services.json", appId != CI_PLACEHOLDER_APP_ID)
        val excluded = legacy.getValue("full-backup-content").filter { it.kind == "exclude" }.toSet()
        val missing = firebaseInstallFiles(persistenceKey(appId)) - excluded
        assertTrue("not excluded: $missing", missing.isEmpty())
    }

    @Test
    fun `the excluded Firestore cache is this build's Firebase project`() {
        val projectId = app.getString(R.string.project_id)
        assumeTrue("placeholder google-services.json", projectId != "pollen-ci")
        val excluded = legacy.getValue("full-backup-content").map { it.path }
        assertTrue("${firestoreCache(projectId)} is not excluded", firestoreCache(projectId) in excluded)
    }

    @Test
    fun `the manifest takes allowBackup from the per-API resource and points at both rule files`() {
        val application = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(repoFile("androidApp/src/main/AndroidManifest.xml"))
            .getElementsByTagName("application").item(0) as Element
        fun attr(name: String) = application.getAttributeNS(ANDROID_NS, name)

        assertEquals("@bool/pollen_allow_backup", attr("allowBackup"))
        assertEquals("@xml/data_extraction_rules", attr("dataExtractionRules"))
        assertEquals("@xml/backup_rules", attr("fullBackupContent"))
    }

    private val allowBackupFlag get() = app.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0

    @Test
    @Config(sdk = [24, 26, 27])
    fun `allowBackup resolves off on API 24 to 27`() {
        assertFalse(app.resources.getBoolean(R.bool.pollen_allow_backup))
        assertFalse(allowBackupFlag)
    }

    @Test
    @Config(sdk = [28, RobolectricSdk.TARGET])
    fun `allowBackup resolves on from API 28`() {
        assertTrue(app.resources.getBoolean(R.bool.pollen_allow_backup))
        assertTrue(allowBackupFlag)
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        val SECTIONS = setOf("full-backup-content", "cloud-backup", "device-transfer")
        const val AUTH_STORE = "com.google.firebase.auth.api.Store."
        const val CI_PLACEHOLDER_APP_ID = "1:000000000000:android:0000000000000000"
        const val POLLEN_APP_ID = "1:000000000000:android:0000000000000000000000"
        const val EXACT_ALARM_GRANT = "ee.nano.notification.ExactAlarmGrant"
        const val REMINDER_FIRE_LOG = "ee.nano.notification.ReminderFireLog"
    }
}
