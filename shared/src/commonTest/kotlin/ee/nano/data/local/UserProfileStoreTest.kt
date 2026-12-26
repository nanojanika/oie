package ee.nano.data.local

import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.testsupport.FakeKeyValueStore
import ee.nano.util.AppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UserProfileStoreTest {

    private lateinit var prefs: FakeKeyValueStore
    private lateinit var store: UserProfileStore

    @BeforeTest
    fun setup() {
        prefs = FakeKeyValueStore()
        store = UserProfileStore(prefs)
    }

    @Test
    fun `status flags default to false on an old install`() {
        prefs.edit { putString("nickname", "Mari") }

        val profile = UserProfileStore(prefs).get()

        assertFalse(profile.isInactive)
        assertFalse(profile.pendingDeletion)
    }

    @Test
    fun `role and opening views are stored as keys - and an unknown one falls back`() {
        store.save(UserProfile(nickname = "Mari", role = UserRole.PARENT, startView = StartView.DIARY, diaryTab = DiarySubTab.MEDICATION))
        assertEquals(listOf("parent", "diary", "medication"), listOf("role", "start_view", "diary_tab").map { prefs.getString(it, null) })

        prefs.edit { putString("role", "admin").putString("start_view", "analysis").putString("diary_tab", "other") }
        assertEquals(UserProfile(nickname = "Mari"), store.get())
    }

    @Test
    fun `each old default_tab value reads as its start view and diary tab for both roles`() {
        val migrated = mapOf(
            "symptom" to (StartView.DIARY to DiarySubTab.SYMPTOM),
            "allergy" to (StartView.DIARY to DiarySubTab.ALLERGY),
            "pollen" to (StartView.POLLEN to DiarySubTab.SYMPTOM),
            "" to (null to DiarySubTab.SYMPTOM),
            null to (null to DiarySubTab.SYMPTOM)
        )
        UserRole.entries.forEach { role ->
            val roleDefault = if (role == UserRole.PARENT) StartView.POLLEN else StartView.DIARY
            migrated.forEach { (old, views) ->
                val file = oldInstall(old, role)
                val profile = UserProfileStore(file).profileFlow.value
                assertEquals(views, profile.startView to profile.diaryTab, "$role $old")
                assertEquals(views.first ?: roleDefault, profile.resolvedStartView, "$role $old")

                UserProfileStore(file).save(profile)
                assertFalse(file.contains("default_tab"), "$role $old")
                assertEquals(profile, UserProfileStore(file).get(), "$role $old")
            }
        }
    }

    @Test
    fun `changing one opening view after the update keeps the other half of the old choice`() {
        val tabKept = oldInstall("allergy", UserRole.CHILD)
        UserProfileStore(tabKept).setStartView(StartView.POLLEN)
        assertEquals(StartView.POLLEN to DiarySubTab.ALLERGY, UserProfileStore(tabKept).get().let { it.startView to it.diaryTab })

        val viewKept = oldInstall("pollen", UserRole.CHILD)
        UserProfileStore(viewKept).setDiaryTab(DiarySubTab.MEDICATION)
        assertEquals(StartView.POLLEN to DiarySubTab.MEDICATION, UserProfileStore(viewKept).get().let { it.startView to it.diaryTab })

        val noneChosen = oldInstall("", UserRole.PARENT)
        UserProfileStore(noneChosen).setDiaryTab(DiarySubTab.MEDICATION)
        assertNull(UserProfileStore(noneChosen).get().startView)
        assertEquals(StartView.POLLEN, UserProfileStore(noneChosen).get().resolvedStartView)
    }

    @Test
    fun `a legacy guest backup restores its old default_tab as the two opening views`() {
        store.save(UserProfile(nickname = "Guest", startView = StartView.POLLEN, diaryTab = DiarySubTab.MEDICATION))
        prefs.edit {
            remove("prefs_schema_version").putBoolean("is_guest_session", true)
            putString("backup_nickname", "Owner").putString("backup_default_tab", "allergy")
        }

        store.restoreLegacyGuestBackup()

        assertEquals(StartView.DIARY to DiarySubTab.ALLERGY, store.get().let { it.startView to it.diaryTab })
    }

    private fun oldInstall(defaultTab: String?, role: UserRole) = FakeKeyValueStore().apply {
        edit {
            putString("nickname", "Mari").putString("role", role.key)
            if (defaultTab != null) putString("default_tab", defaultTab)
        }
    }

    @Test
    fun `status flags round-trip through save and survive a restart`() {
        store.save(UserProfile(nickname = "Mari", isInactive = true, pendingDeletion = true))

        val restarted = UserProfileStore(prefs).get()

        assertTrue(restarted.isInactive)
        assertTrue(restarted.pendingDeletion)
        assertEquals("Mari", restarted.nickname)
    }

    @Test
    fun `denied deletion stores pendingDeletion false`() {
        store.save(UserProfile(nickname = "Mari", isInactive = true, pendingDeletion = true))
        store.save(store.get().copy(isInactive = false, pendingDeletion = false))

        assertFalse(store.get().isInactive)
        assertFalse(store.get().pendingDeletion)
    }

    @Test
    fun `clearProfile wipes the status flags`() {
        store.save(UserProfile(nickname = "Mari", isInactive = true, pendingDeletion = true))

        store.clearProfile()

        assertFalse(store.get().isInactive)
        assertFalse(store.get().pendingDeletion)
        assertEquals(UserProfile(), store.profileFlow.value)
    }

    @Test
    fun `the theme is light on a new install - and a picked mode survives a restart and clearProfile`() {
        assertEquals(ThemeMode.LIGHT, store.getThemeMode())
        assertEquals(ThemeMode.LIGHT, store.themeModeFlow.value)

        store.setThemeMode(ThemeMode.SYSTEM)

        assertEquals(ThemeMode.SYSTEM, store.themeModeFlow.value)
        assertEquals(ThemeMode.SYSTEM, UserProfileStore(prefs).getThemeMode())
        store.clearProfile()
        assertEquals(ThemeMode.SYSTEM, store.getThemeMode())
        assertEquals(ThemeMode.SYSTEM, UserProfileStore(prefs).getThemeMode())
    }

    @Test
    fun `a theme saved earlier as the dark_theme boolean is kept`() {
        prefs.edit { putBoolean("dark_theme", true) }
        assertEquals(ThemeMode.DARK, UserProfileStore(prefs).getThemeMode())

        prefs.edit { putBoolean("dark_theme", false) }
        assertEquals(ThemeMode.LIGHT, UserProfileStore(prefs).getThemeMode())
    }

    @Test
    fun `an old dark theme survives clearProfile before any new pick`() {
        prefs.edit { putBoolean("dark_theme", true) }

        UserProfileStore(prefs).clearProfile()

        assertEquals(ThemeMode.DARK, UserProfileStore(prefs).getThemeMode())
    }

    @Test
    fun `a pick mirrors the old boolean for older builds - and theme_mode wins over it`() {
        prefs.edit { putBoolean("dark_theme", true) }
        val upgraded = UserProfileStore(prefs)

        upgraded.setThemeMode(ThemeMode.SYSTEM)
        assertEquals(false, prefs.getBoolean("dark_theme", true))
        assertEquals(ThemeMode.SYSTEM, UserProfileStore(prefs).getThemeMode())

        upgraded.setThemeMode(ThemeMode.DARK)
        assertEquals(true, prefs.getBoolean("dark_theme", false))

        prefs.edit { putBoolean("dark_theme", false) }
        assertEquals(ThemeMode.DARK, UserProfileStore(prefs).getThemeMode())
    }

    @Test
    fun `an unknown or mistyped stored theme reads as light`() {
        prefs.edit { putString("theme_mode", "sepia") }
        assertEquals(ThemeMode.LIGHT, UserProfileStore(prefs).getThemeMode())

        prefs.edit { putInt("theme_mode", 2) }
        assertEquals(ThemeMode.LIGHT, UserProfileStore(prefs).getThemeMode())

        prefs.edit { remove("theme_mode").putString("dark_theme", "yes") }
        assertEquals(ThemeMode.LIGHT, UserProfileStore(prefs).getThemeMode())
    }

    @Test
    fun `clearProfile pins no theme for a user who never picked one`() {
        store.clearProfile()

        assertFalse(prefs.contains("theme_mode"))
        assertFalse(prefs.contains("dark_theme"))
        assertEquals(ThemeMode.DEFAULT, store.getThemeMode())
    }

    @Test
    fun `profileFlow starts from the stored profile`() {
        store.save(UserProfile(nickname = "Mari", isInactive = true))

        val flow = UserProfileStore(prefs).profileFlow

        assertTrue(flow.value.isInactive)
        assertEquals("Mari", flow.value.nickname)
    }

    @Test
    fun `profileFlow publishes every write that changes get`() {
        store.save(UserProfile(nickname = "Mari", isInactive = true, pendingDeletion = true))
        assertEquals(store.get(), store.profileFlow.value)
        assertTrue(store.profileFlow.value.isInactive)

        store.setPairingCode("ABCD1234")
        assertEquals("ABCD1234", store.profileFlow.value.pairingCode)

        store.setStartView(StartView.POLLEN)
        assertEquals(StartView.POLLEN, store.profileFlow.value.startView)

        store.setDiaryTab(DiarySubTab.MEDICATION)
        assertEquals(DiarySubTab.MEDICATION, store.profileFlow.value.diaryTab)

        store.setSelectedStation(3)
        assertEquals(3, store.profileFlow.value.selectedStation)

        store.setShowSymptoms(false)
        assertFalse(store.profileFlow.value.showSymptoms)

        store.setFirebaseUid("uid-1")
        assertEquals("uid-1", store.profileFlow.value.firebaseUid)

        assertEquals(store.get(), store.profileFlow.value)
    }

    @Test
    fun `profileFlow publishes a legacy guest backup restored at startup`() {
        store.save(UserProfile(nickname = "Guest"))
        prefs.edit { putBoolean("is_guest_session", true).putString("backup_nickname", "Owner") }

        assertTrue(store.neutralizeLegacyGuestSession())

        assertEquals("Owner", store.profileFlow.value.nickname)
        assertFalse(store.neutralizeLegacyGuestSession())
    }

    @Test
    fun `languageFlow starts from the stored language and publishes each pick at once`() {
        assertEquals(AppLanguage.ET, store.languageFlow.value)
        prefs.edit { putString("language", "en") }
        val restarted = UserProfileStore(prefs)
        assertEquals(AppLanguage.EN, restarted.languageFlow.value)

        restarted.setLanguage(AppLanguage.ET)

        assertEquals(AppLanguage.ET, restarted.languageFlow.value)
        assertEquals(AppLanguage.ET, UserProfileStore(prefs).getLanguage())
    }

    @Test
    fun `languageFlow publishes the language a legacy guest backup restores - and clearProfile keeps it`() {
        store.setLanguage(AppLanguage.ET)
        prefs.edit { putBoolean("is_guest_session", true).putString("backup_nickname", "Owner").putString("backup_language", "en") }

        store.neutralizeLegacyGuestSession()
        assertEquals(AppLanguage.EN, store.languageFlow.value)

        store.clearProfile()
        assertEquals(AppLanguage.EN, store.languageFlow.value)
        assertEquals(AppLanguage.EN, store.getLanguage())
    }

    @Test
    fun `a new firebase uid resets the previous account's status flags`() {
        store.save(UserProfile(nickname = "Mari", firebaseUid = "uid-a", isInactive = true, pendingDeletion = true))

        store.setFirebaseUid("uid-b")

        assertEquals("uid-b", store.get().firebaseUid)
        assertFalse(store.get().isInactive)
        assertFalse(store.get().pendingDeletion)
        assertEquals("Mari", store.get().nickname)
        assertEquals(store.get(), store.profileFlow.value)
        val restarted = UserProfileStore(prefs).get()
        assertFalse(restarted.isInactive || restarted.pendingDeletion)
    }

    @Test
    fun `a new firebase uid drops the previous account's pairing code`() {
        store.save(UserProfile(nickname = "Mari", firebaseUid = "uid-a", pairingCode = "ABC123"))

        store.setFirebaseUid("uid-b")

        assertNull(store.get().pairingCode)
        assertEquals(store.get(), store.profileFlow.value)
        assertNull(UserProfileStore(prefs).get().pairingCode)
    }

    @Test
    fun `the same or a first stored firebase uid keeps the pairing code`() {
        store.save(UserProfile(nickname = "Mari", firebaseUid = "uid-a", pairingCode = "ABC123"))
        store.setFirebaseUid("uid-a")
        assertEquals("ABC123", store.get().pairingCode)

        store.save(UserProfile(nickname = "Mari", pairingCode = "XYZ789"))
        store.setFirebaseUid("uid-a")
        assertEquals("XYZ789", store.get().pairingCode)
    }

    @Test
    fun `the same firebase uid keeps the status flags`() {
        store.save(UserProfile(nickname = "Mari", firebaseUid = "uid-a", isInactive = true, pendingDeletion = true))

        store.setFirebaseUid("uid-a")

        assertTrue(store.get().isInactive)
        assertTrue(store.get().pendingDeletion)
    }

    @Test
    fun `a first stored firebase uid keeps the status flags`() {
        store.save(UserProfile(nickname = "Mari", isInactive = true, pendingDeletion = true))

        store.setFirebaseUid("uid-a")

        assertTrue(store.get().isInactive && store.get().pendingDeletion)
    }

    @Test
    fun `a uid switch records the previous uid with the new one - and a restart still sees it`() {
        store.save(UserProfile(nickname = "Mari", firebaseUid = "uid-a"))

        store.setFirebaseUid("uid-b")

        assertEquals(setOf("uid-a"), store.pendingIdentitySwitches())
        val restarted = UserProfileStore(prefs)
        assertEquals("uid-b" to setOf("uid-a"), restarted.get().firebaseUid to restarted.pendingIdentitySwitches())
    }

    @Test
    fun `a first install - the sign-in after a cleared profile and the same uid record no switch`() {
        store.setFirebaseUid("uid-a")
        assertEquals(emptySet<String>(), store.pendingIdentitySwitches())

        store.setFirebaseUid("uid-a")
        assertEquals(emptySet<String>(), store.pendingIdentitySwitches())

        store.clearProfile()
        store.setFirebaseUid("uid-b")
        assertEquals(emptySet<String>(), store.pendingIdentitySwitches())
    }

    @Test
    fun `a second switch before the tidy-up adds to the record - and the tidy-up ends only the uids it handled`() {
        store.save(UserProfile(nickname = "Mari", firebaseUid = "uid-a"))
        store.setFirebaseUid("uid-b")
        store.setFirebaseUid("uid-c")
        assertEquals(setOf("uid-a", "uid-b"), store.pendingIdentitySwitches())

        store.finishIdentitySwitch(setOf("uid-a"))

        assertEquals(setOf("uid-b"), store.pendingIdentitySwitches())
        store.finishIdentitySwitch(setOf("uid-b"))
        assertEquals(emptySet<String>(), store.pendingIdentitySwitches())
        assertFalse(prefs.contains("identity_switch_from"))
    }

    @Test
    fun `ending a switch forgets the previous uid's known dependents and shown messages - not the new uid's`() {
        store.save(UserProfile(nickname = "Mari", firebaseUid = "uid-a"))
        store.setKnownDependentIds("uid-a", setOf("dep-1"))
        store.setShownMessageIds("uid-a", setOf("m@1"))
        store.setFirebaseUid("uid-b")
        store.setKnownDependentIds("uid-b", setOf("dep-2"))
        store.setShownMessageIds("uid-b", setOf("m@2"))

        store.finishIdentitySwitch(setOf("uid-a"))

        assertEquals(emptySet<String>(), store.getKnownDependentIds("uid-a"))
        assertEquals(emptySet<String>(), store.getShownMessageIds("uid-a"))
        assertEquals(setOf("dep-2"), store.getKnownDependentIds("uid-b"))
        assertEquals(setOf("m@2"), store.getShownMessageIds("uid-b"))
    }

    @Test
    fun `dependents to adopt are added - removed one by one - and cleared with the profile`() {
        store.addDependentsToAdopt(setOf("dep-1", "dep-2"))
        store.addDependentsToAdopt(setOf("dep-3"))
        store.removeDependentToAdopt("dep-2")
        assertEquals(setOf("dep-1", "dep-3"), UserProfileStore(prefs).dependentsToAdopt())

        store.save(UserProfile(nickname = "Mari", firebaseUid = "uid-a"))
        store.setFirebaseUid("uid-b")
        store.clearProfile()

        assertEquals(emptySet<String>(), store.dependentsToAdopt())
        assertEquals(emptySet<String>(), store.pendingIdentitySwitches())
    }

    @Test
    fun `a dependent's avatar is cached and forgotten with the person`() {
        store.savePersonAvatar("dep-1", "👵")
        assertEquals("👵", store.getPersonAvatar("dep-1"))

        store.clearPerson("dep-1")

        assertNull(store.getPersonAvatar("dep-1"))
    }

    @Test
    fun `the local backup restore keeps the guest flag until the session is neutralized`() {
        store.save(UserProfile(nickname = "Guest"))
        prefs.edit { putBoolean("is_guest_session", true).putString("backup_nickname", "Owner") }

        store.restoreLegacyGuestBackup()
        assertEquals("Owner", store.profileFlow.value.nickname)
        assertTrue(prefs.getBoolean("is_guest_session", false))

        assertTrue(store.neutralizeLegacyGuestSession())
        assertEquals("Owner", store.get().nickname)
        assertFalse(store.neutralizeLegacyGuestSession())
    }

    @Test
    fun `a restored legacy guest backup does not keep the guest's status flags`() {
        store.save(UserProfile(nickname = "Guest", isInactive = true, pendingDeletion = true))
        prefs.edit { putBoolean("is_guest_session", true).putString("backup_nickname", "Owner") }

        assertTrue(store.neutralizeLegacyGuestSession())

        assertFalse(store.profileFlow.value.isInactive)
        assertFalse(store.profileFlow.value.pendingDeletion)
    }

    @Test
    fun `the legacy guest backup step runs once and records the prefs schema version`() {
        store.save(UserProfile(nickname = "Owner"))
        assertFalse(prefs.contains("prefs_schema_version"))

        store.restoreLegacyGuestBackup()
        assertEquals(1, prefs.getInt("prefs_schema_version", 0))

        prefs.edit { putBoolean("is_guest_session", true).putString("backup_nickname", "Guest backup") }
        store.restoreLegacyGuestBackup()
        assertEquals("Owner", store.get().nickname)
        assertTrue(prefs.contains("backup_nickname"))
    }

    @Test
    fun `a pre-version file with stale backup keys has them cleared and is versioned in the same step`() {
        store.save(UserProfile(nickname = "Owner"))
        prefs.edit { putString("backup_nickname", "Stale").putInt("backup_selected_station", 3) }

        store.restoreLegacyGuestBackup()

        assertEquals("Owner", store.get().nickname)
        assertFalse(prefs.contains("backup_nickname") || prefs.contains("backup_selected_station"))
        assertEquals(1, prefs.getInt("prefs_schema_version", 0))
    }

    @Test
    fun `a pre-version guest session is restored once and still neutralized once firebase is up`() {
        store.save(UserProfile(nickname = "Guest"))
        prefs.edit { putBoolean("is_guest_session", true).putString("backup_nickname", "Owner") }

        store.restoreLegacyGuestBackup()
        assertEquals(1, prefs.getInt("prefs_schema_version", 0))
        assertEquals("Owner", store.get().nickname)

        assertTrue(store.neutralizeLegacyGuestSession())
        assertEquals("Owner", store.get().nickname)
        assertFalse(store.neutralizeLegacyGuestSession())
    }

    @Test
    fun `clearProfile keeps the prefs schema version - so the legacy step does not run on the emptied file`() {
        store.restoreLegacyGuestBackup()

        store.clearProfile()

        assertEquals(1, prefs.getInt("prefs_schema_version", 0))
    }

    @Test
    fun `person keys are the stored strings from before and clearPerson removes all three`() {
        store.savePersonName("kid", "Kai")
        store.savePersonType("kid", IPersonCacheRepository.TYPE_CHILD)
        store.savePersonInactive("kid", true)

        assertEquals("Kai", prefs.getString("person_name_kid", null))
        assertEquals(IPersonCacheRepository.TYPE_CHILD, prefs.getString("person_type_kid", null))
        assertTrue(prefs.getBoolean("person_inactive_kid", false))

        prefs.edit { putString("person_name_dep", "Ann").putString("person_type_dep", IPersonCacheRepository.TYPE_DEPENDENT) }
        assertEquals("Ann", store.getPersonName("dep"))
        assertEquals(IPersonCacheRepository.TYPE_DEPENDENT, store.getPersonType("dep"))

        store.clearPerson("kid")
        assertFalse(prefs.all().keys.any { it.endsWith("_kid") })
    }

    @Test
    fun `concurrent writers leave profileFlow on the stored profile`() = runTest {
        withContext(Dispatchers.Default) {
            val writers = (0 until 4).map { t ->
                launch {
                    repeat(300) { i ->
                        if (t % 2 == 0) store.setSelectedStation(t * 1000 + i)
                        else store.setDiaryTab(DiarySubTab.entries[(t + i) % DiarySubTab.entries.size])
                    }
                }
            }
            writers.forEach { it.join() }
        }

        assertEquals(store.get(), store.profileFlow.value)
    }

    @Test
    fun `the singleton and a second store over the same prefs read the same values`() {
        val singleton = store
        val second = UserProfileStore(prefs)

        singleton.save(UserProfile(nickname = "Mari", firebaseUid = "own", isInactive = true))
        singleton.setLanguage(AppLanguage.EN)
        singleton.setSelectedStation(PollenStation.TARTU.id)
        singleton.savePersonName("kid", "Kai")
        singleton.savePersonType("kid", IPersonCacheRepository.TYPE_CHILD)
        singleton.savePersonInactive("kid", true)
        assertSameReads(singleton, second)

        second.save(UserProfile(nickname = "Jaan", role = UserRole.PARENT))
        second.setLanguage(AppLanguage.ET)
        second.setSelectedStation(PollenStation.JOHVI.id)
        second.savePersonName("dep", "Ann")
        second.savePersonType("dep", IPersonCacheRepository.TYPE_DEPENDENT)
        second.savePersonInactive("kid", false)
        assertSameReads(singleton, second)
    }

    private fun assertSameReads(first: UserProfileStore, second: UserProfileStore) {
        assertEquals(first.get(), second.get())
        assertEquals(first.getLanguage(), second.getLanguage())
        assertEquals(first.getSelectedStation(), second.getSelectedStation())
        for (uid in listOf("kid", "dep", "unknown")) {
            assertEquals(first.getPersonType(uid), second.getPersonType(uid))
            assertEquals(first.isPersonInactive(uid), second.isPersonInactive(uid))
            assertEquals(first.getPersonName(uid), second.getPersonName(uid))
        }
        assertEquals(first.getPersonName(null), second.getPersonName(null))
    }
}
