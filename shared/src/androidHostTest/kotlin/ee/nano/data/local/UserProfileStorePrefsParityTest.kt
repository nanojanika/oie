package ee.nano.data.local

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class UserProfileStorePrefsParityTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun prefs(): SharedPreferences = context.getSharedPreferences(UserProfileStore.PREFS_NAME, Context.MODE_PRIVATE)

    @Test
    fun `a write of every key family leaves pollen's keys with pollen's types in the user_profile file`() {
        val prefs = prefs().also { it.edit().clear().commit() }
        val store = UserProfileStore(SharedPreferencesStore(prefs))

        store.save(
            UserProfile(
                nickname = "Mari",
                avatar = "🐱",
                role = UserRole.PARENT,
                firebaseUid = "uid-a",
                pairingCode = "ABCD1234",
                startView = StartView.POLLEN,
                diaryTab = DiarySubTab.MEDICATION,
                selectedStation = PollenStation.TARTU.id,
                showSymptoms = false,
                isInactive = true,
                pendingDeletion = true,
            )
        )
        store.setFirebaseUid("uid-b")
        store.setPairingCode("WXYZ5678")
        store.setLanguage(AppLanguage.EN)
        store.setThemeMode(ThemeMode.DARK)
        store.setMonitoredSymptomIds(setOf(3L, 5L))
        store.setChosenCourses(CHOSEN_COURSES)
        store.setShownMessageIds("uid-b", setOf("m@1"))
        store.setKnownDependentIds("uid-b", setOf("dep-1"))
        store.addDependentsToAdopt(setOf("dep-9"))
        store.addUnlinkedChildId("kid-2")
        store.savePersonName("kid", "Kai")
        store.savePersonType("kid", IPersonCacheRepository.TYPE_CHILD)
        store.savePersonAvatar("kid", "🐸")
        store.savePersonInactive("kid", true)
        store.holdRemovedDependent("dep-7", 1_761_000_000_000L)
        store.restoreLegacyGuestBackup()

        val expected = mapOf(
            "nickname" to "Mari",
            "avatar" to "🐱",
            "role" to "parent",
            "firebase_uid" to "uid-b",
            "pairing_code" to "WXYZ5678",
            "start_view" to "pollen",
            "diary_tab" to "medication",
            "selected_station" to PollenStation.TARTU.id,
            "show_symptoms" to false,
            "is_inactive" to false,
            "pending_deletion" to false,
            "identity_switch_from" to setOf("uid-a"),
            "language" to "en",
            "theme_mode" to "dark",
            "dark_theme" to true,
            "monitored_symptom_ids" to "3,5",
            "chosen_medication_courses" to setOf("self|7", "child:kid|8", "child:kid|9", "dependent:dep-1|7"),
            "shown_message_ids_uid-b" to setOf("m@1"),
            "known_dependent_ids_uid-b" to setOf("dep-1"),
            "identity_switch_dependents_to_adopt" to setOf("dep-9"),
            "unlinked_child_ids" to setOf("kid-2"),
            "person_name_kid" to "Kai",
            "person_type_kid" to "child",
            "person_avatar_kid" to "🐸",
            "person_inactive_kid" to true,
            "person_removal_held_dep-7" to 1_761_000_000_000L,
            "prefs_schema_version" to 1,
        )
        assertEquals(expected.keys, prefs.all.keys)
        assertEquals<Map<String, Any?>>(expected, prefs.all)
        assertTrue(
            prefs.all.filterKeys { !it.startsWith("person_removal_held_") }.values.none { it is Long || it is Float },
            "only String, Int, Boolean and Set values besides the holds: ${prefs.all}"
        )

        val restarted = UserProfileStore(SharedPreferencesStore(prefs()))
        assertEquals(
            UserProfile(
                nickname = "Mari",
                avatar = "🐱",
                role = UserRole.PARENT,
                firebaseUid = "uid-b",
                pairingCode = "WXYZ5678",
                startView = StartView.POLLEN,
                diaryTab = DiarySubTab.MEDICATION,
                selectedStation = PollenStation.TARTU.id,
                showSymptoms = false,
            ),
            restarted.get()
        )
        assertEquals(AppLanguage.EN to ThemeMode.DARK, restarted.getLanguage() to restarted.getThemeMode())
        assertEquals(CHOSEN_COURSES, restarted.getChosenCourses())
        restarted.setChosenCourses(emptyMap())
        assertEquals(emptyMap(), restarted.getChosenCourses())
    }

    @Test
    fun `clearProfile leaves only the device keys, in their stored types`() {
        val prefs = prefs().also { it.edit().clear().commit() }
        val store = UserProfileStore(SharedPreferencesStore(prefs))
        store.save(UserProfile(nickname = "Mari", firebaseUid = "uid-a"))
        store.setLanguage(AppLanguage.EN)
        store.setThemeMode(ThemeMode.SYSTEM)
        store.savePersonName("kid", "Kai")
        store.holdRemovedDependent("dep-7", 1L)
        store.setChosenCourses(CHOSEN_COURSES)

        store.clearProfile()

        assertEquals<Map<String, Any?>>(
            mapOf("language" to "en", "theme_mode" to "system", "dark_theme" to false, "prefs_schema_version" to 1),
            prefs.all
        )
    }

    @Test
    fun `a user_profile file pollen wrote reads back value for value`() {
        val file = File(context.dataDir, "shared_prefs/${UserProfileStore.PREFS_NAME}.xml")
        file.parentFile!!.mkdirs()
        file.delete()
        file.writeText(POLLEN_FILE)

        val store = UserProfileStore(SharedPreferencesStore(prefs()))

        assertEquals(
            UserProfile(
                nickname = "Mari",
                avatar = "🐱",
                role = UserRole.PARENT,
                firebaseUid = "uid-a",
                pairingCode = "ABCD1234",
                startView = StartView.POLLEN,
                diaryTab = DiarySubTab.SYMPTOM,
                selectedStation = 25,
                showSymptoms = false,
                isInactive = true,
                pendingDeletion = true,
            ),
            store.get()
        )
        assertEquals(AppLanguage.EN, store.getLanguage())
        assertEquals(ThemeMode.DARK, store.getThemeMode())
        assertEquals(setOf(3L, 5L), store.getMonitoredSymptomIds())
        assertEquals(setOf("uid-0"), store.pendingIdentitySwitches())
        assertEquals(setOf("m@1"), store.getShownMessageIds("uid-a"))
        assertEquals(setOf("dep-1"), store.getKnownDependentIds("uid-a"))
        assertEquals(setOf("dep-9"), store.dependentsToAdopt())
        assertEquals(setOf("kid-2"), store.unlinkedChildIds())
        assertEquals("Kai", store.getPersonName("kid"))
        assertEquals(IPersonCacheRepository.TYPE_CHILD, store.getPersonType("kid"))
        assertEquals("🐸", store.getPersonAvatar("kid"))
        assertTrue(store.isPersonInactive("kid"))
        assertEquals(1_761_000_000_000L, store.removedDependentHeldSince("dep-7"))
        assertEquals(null, store.removedDependentHeldSince("kid"))
        store.restoreLegacyGuestBackup()
        assertEquals("Mari", store.get().nickname)
        assertEquals(1, prefs().getInt("prefs_schema_version", 0))
    }

    private companion object {
        val CHOSEN_COURSES = mapOf(
            PersonTarget.Self to setOf(7L),
            PersonTarget.LinkedChild("kid") to setOf(8L, 9L),
            PersonTarget.ManagedDependent("dep-1") to setOf(7L)
        )

        val POLLEN_FILE = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
                <string name="nickname">Mari</string>
                <string name="avatar">🐱</string>
                <string name="role">parent</string>
                <string name="firebase_uid">uid-a</string>
                <string name="pairing_code">ABCD1234</string>
                <string name="default_tab">pollen</string>
                <int name="selected_station" value="25" />
                <boolean name="show_symptoms" value="false" />
                <boolean name="is_inactive" value="true" />
                <boolean name="pending_deletion" value="true" />
                <string name="language">en</string>
                <string name="theme_mode">dark</string>
                <boolean name="dark_theme" value="true" />
                <string name="monitored_symptom_ids">3,5</string>
                <set name="identity_switch_from">
                    <string>uid-0</string>
                </set>
                <set name="shown_message_ids_uid-a">
                    <string>m@1</string>
                </set>
                <set name="known_dependent_ids_uid-a">
                    <string>dep-1</string>
                </set>
                <set name="identity_switch_dependents_to_adopt">
                    <string>dep-9</string>
                </set>
                <set name="unlinked_child_ids">
                    <string>kid-2</string>
                </set>
                <string name="person_name_kid">Kai</string>
                <string name="person_type_kid">child</string>
                <string name="person_avatar_kid">🐸</string>
                <boolean name="person_inactive_kid" value="true" />
                <long name="person_removal_held_dep-7" value="1761000000000" />
                <int name="prefs_schema_version" value="1" />
            </map>
        """.trimIndent()
    }
}
