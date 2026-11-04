package ee.nano.ui.settings

import ee.nano.testsupport.repoFile
import ee.nano.testsupport.repoPath
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SettingsSectionContentSourceTest {

    @Test
    fun `settings source does not expose google or guest account ui keys`() {
        val source = settingsSource()
        val forbiddenVisibleKeys = listOf(
            "settings.google_account",
            "settings.signed_in_google",
            "settings.sign_in_google",
            "settings.sign_in_guest",
            "settings.sign_in_google_desc",
            "settings.sign_in_guest_desc",
            "settings.guest_session",
            "settings.guest_active_desc",
            "settings.guest_logout_title",
            "settings.guest_logout_body",
            "settings.guest_logout_confirm"
        )

        forbiddenVisibleKeys.forEach { key ->
            assertFalse("Settings UI must not reference $key", source.contains(key))
        }
    }

    @Test
    fun `app shell does not wire a google auth gate or guest identity mode`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()
        val forbiddenTerms = listOf(
            "AuthViewModel",
            "authState",
            "isGuestSession",
            "onGoogleSignInComplete",
            "onGuestSignInComplete",
            "signOutAndRestoreSession"
        )

        forbiddenTerms.forEach { term ->
            assertFalse("AppShell must not wire auth gate term $term", source.contains(term))
        }
    }

    @Test
    fun `seaded is drawn only inside the account deletion gate, which is why it has no deletion state of its own`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()
        val gateCall = "AccountDeletionGate(running = accountDeletionRunning) {"
        assertEquals("one gate call", 1, Regex(Regex.escape("AccountDeletionGate(")).findAll(source).count())
        assertTrue("the gate call", source.contains(gateCall))
        val restart = Regex("""SectionRestartOnDeletionEffect\(running = accountDeletionRunning\)\s*\{\s*sectionGenerations = sectionStates\.restartSections\(NavSection\.entries, sectionGenerations\)""")
        val restartAt = restart.find(source)?.range?.first ?: -1
        assertTrue("the shell restarts every section on a deletion", restartAt >= 0)
        assertTrue("before the editor branch", restartAt < source.indexOf("if (showEditProfile) {"))
        val gateBody = bracedBody(source, source.indexOf(gateCall) + gateCall.length - 1)
        assertEquals("SectionContent is called once", 1, Regex("""(?<!fun )\bSectionContent\(""").findAll(source).count())
        assertTrue("SectionContent is called inside the gate", gateBody.contains("SectionContent("))

        val sectionStart = source.indexOf("private fun SectionContent(")
        assertTrue("SectionContent is defined in AppShell", sectionStart >= 0)
        val sectionBody = bracedBody(source, source.indexOf(") {", sectionStart) + 2)
        assertEquals("SettingsRoute is called once in AppShell", 1, Regex("""\bSettingsRoute\(""").findAll(source).count())
        assertTrue("SettingsRoute is called from SectionContent", sectionBody.contains("SettingsRoute("))

        val mainSets = listOf("commonMain", "androidMain", "iosMain")
        val hosts = mainSets.flatMap { set -> repoFile("shared/src/$set/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
            .plus(repoFile("androidApp/src/main/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" })
            .filter { it.name != "SettingsPreviews.kt" }
            .filter { Regex("""(?<!fun )\b(SettingsRoute|SettingsScreen)\(""").containsMatchIn(it.readText()) }
            .map { it.name }.sorted()
        assertEquals("only AppShell hosts Seaded (its route draws the screen)", listOf("AppShell.kt", "SettingsSectionContent.kt"), hosts)
    }

    private fun bracedBody(source: String, open: Int): String {
        assertEquals('{', source[open])
        var depth = 0
        for (i in open until source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return source.substring(open + 1, i)
            }
        }
        error("unbalanced braces after $open")
    }

    @Test
    fun `app root always enters app shell without google auth gate`() {
        val source = sourceFile("src/main/kotlin/ee/nano/App.kt").readText() + "\n" +
            sourceFile("src/main/kotlin/ee/nano/app/MainActivity.kt").readText()
        val forbiddenTerms = listOf(
            "AuthViewModel",
            "AuthScreen",
            "Google Sign-In",
            "signInWithGoogle",
            "FirebaseAuth"
        )

        assertTrue(
            "AppRoot must always render AppShell, held only by local setup, with no sign-in gate",
            source.contains("AppShell(") && Regex("""forcePollenTab\s*=\s*!setupDone""").containsMatchIn(source)
        )
        assertTrue(
            "AppRoot must name both user-facing entry gates: local profile setup and the account-deletion gate",
            source.contains("Two user-facing entry gates: local profile setup") && source.contains("`AccountDeletionGate`")
        )
        forbiddenTerms.forEach { term ->
            assertFalse("AppRoot must not expose auth gate term $term", source.contains(term))
        }
    }

    @Test
    fun `the view model bindings do not expose google auth view model to ui`() {
        val source = sourceFile("src/main/kotlin/ee/nano/di/metro/ViewModelBindings.kt").readText()

        assertFalse("User-facing DI must not bind AuthViewModel", source.contains("AuthViewModel"))
    }

    @Test
    fun `sync startup neutralizes legacy guest session before firebase routing`() {
        val source = sourceFile("src/main/kotlin/ee/nano/sync/SessionStart.kt").readText()
        assertTrue(
            "Sync startup must purge or restore stale guest-session state before routing Firebase identity",
            source.contains("profileStore.neutralizeLegacyGuestSession()")
        )
    }

    @Test
    fun `profile store exposes local first guest session cleanup`() {
        val source = sourceFile("src/main/kotlin/ee/nano/data/local/UserProfileStore.kt").readText()

        assertTrue(
            "UserProfileStore must expose cleanup for stale Google guest-session state",
            source.contains("fun neutralizeLegacyGuestSession()")
        )
        assertTrue(
            "Guest cleanup must restore the local backup when one exists",
            source.contains("restoreFromBackup()")
        )
        assertTrue(
            "Guest cleanup must clear the stale guest-session flag",
            source.contains("KEY_IS_GUEST_SESSION")
        )
    }

    @Test
    fun `obsolete settings auth copy is removed from app strings`() {
        val source = allStringsSource()
        val forbiddenCopy = listOf(
            "settings.guest_session",
            "settings.google_account",
            "settings.signed_in_google",
            "settings.sign_out",
            "settings.guest_active_desc",
            "settings.guest_logout_title",
            "settings.guest_logout_body",
            "settings.guest_logout_confirm",
            "settings.signing_in",
            "settings.google_prompt",
            "settings.sign_in_google",
            "settings.sign_in_guest",
            "settings.sign_in_google_desc",
            "settings.sign_in_guest_desc",
            "settings.no_google_account_error",
            "settings.other_google",
            "google-services.json",
            "Google Sign-In is available as an opt-in upgrade from Settings"
        )

        forbiddenCopy.forEach { term ->
            assertFalse("User-facing local-first copy must not contain $term", source.contains(term))
        }
    }

    @Test
    fun `auth screen source is not present as a user-facing entry gate`() {
        MAIN_SOURCE_ROOTS.forEach { root ->
            assertFalse(
                "AuthScreen.kt must not remain as a user-facing Google sign-in gate",
                repoPath("$root/ee/nano/ui/auth/AuthScreen.kt").exists()
            )
        }
    }

    @Test
    fun `non google sharing settings controls remain reachable`() {
        val source = settingsSource()
        val requiredKeys = listOf(
            "settings.share_with_parent",
            "settings.generate_code",
            "settings.add_child",
            "settings.managed_persons",
            "settings.add_person",
            "settings.default_view",
            "settings.language"
        )

        requiredKeys.forEach { key ->
            assertTrue("Settings UI must retain non-Google control $key", source.contains(key))
        }
    }

    @Test
    fun `managed dependent copy says the data syncs with the account`() {
        val et = AppStrings.get("settings.managed_persons_desc", AppLanguage.ET)
        val en = AppStrings.get("settings.managed_persons_desc", AppLanguage.EN)

        assertTrue(et.contains("sünkroonitakse sinu kontoga"))
        assertTrue(en.contains("syncs with your account"))
        assertFalse(et.contains("kohalikult") || et.contains("selles seadmes"))
        assertFalse(en.contains("locally") || en.contains("on this device"))
    }

    @Test
    fun `unlink dialog never calls the unlink a deletion`() {
        listOf(AppLanguage.ET, AppLanguage.EN).forEach { lang ->
            listOf("settings.unlink_child_body", "settings.unlink_child_no_data_body").forEach { key ->
                val body = AppStrings.get(key, lang)
                assertTrue("$key/$lang names the link", body.contains(if (lang == AppLanguage.ET) "eemaldada seose" else "remove the link"))
                assertTrue(
                    "$key/$lang says the account and own data stay",
                    body.contains(if (lang == AppLanguage.ET) "Tema konto ja tema enda andmed jäävad alles" else "Their account and their own data stay")
                )
            }
        }
        assertTrue(AppStrings.get("settings.unlink_child_body", AppLanguage.ET).contains("selles seadmes olev koopia neist kustutatakse"))
        assertTrue(AppStrings.get("settings.unlink_child_body", AppLanguage.EN).contains("this device's copy of it is deleted"))
        val source = sourceFile("src/main/kotlin/ee/nano/ui/settings/SettingsPairingSection.kt").readText()
        assertTrue(source.contains("private fun UnlinkChildDialog"))
        val dialog = source.substringAfter("private fun UnlinkChildDialog").substringBefore("\n}\n")
        assertFalse(dialog.contains("action.delete"))
        assertFalse(dialog.contains("delete_child"))
    }

    @Test
    fun `diary wellbeing tab does not expose symptom selector`() {
        val source = sourceFile("src/main/kotlin/ee/nano/ui/diary/CalendarSectionView.kt").readText()
        val symptomBranch = source.substringAfter("DiarySubTab.SYMPTOM ->")
            .substringBefore("DiarySubTab.ALLERGY ->")

        assertFalse("Diary wellbeing tab must not render the symptom selector", symptomBranch.contains("MonitoredSymptomSelector"))
        assertFalse("Diary wellbeing tab must not change monitored symptom selection", symptomBranch.contains("setMonitoredSymptom"))
        assertTrue("Diary wellbeing tab must still render the symptom mark calendar", symptomBranch.contains("SymptomMarkCalendar("))
    }

    @Test
    fun `managed dependents can be edited from settings`() {
        val settingsSource = settingsSource()
        val settingsVmSource = sourceFile("src/main/kotlin/ee/nano/ui/settings/SettingsViewModel.kt").readText()
        val syncServiceSource = sourceFile("src/main/kotlin/ee/nano/sync/SyncService.kt").readText()

        assertTrue(settingsSource.contains("settings.edit_managed_title"))
        assertTrue(settingsSource.contains("onEdit    = { state.editingDependentId = dep.id }"))
        assertTrue(settingsSource.contains("onEvent(SettingsEvent.UpdateDependent("))
        assertTrue(settingsVmSource.contains("is SettingsEvent.UpdateDependent -> updateDependent("))
        assertTrue(settingsVmSource.contains("fun updateDependent(id: String, nickname: String, avatar: String)"))
        assertTrue(syncServiceSource.contains("fun updateDependent(parentUid: String, depId: String, nickname: String, avatar: String)"))
    }

    @Test
    fun `linked relation profile names and avatars are synchronized`() {
        val source = sourceFile("src/main/kotlin/ee/nano/sync/ProfileSyncManager.kt").readText()

        assertTrue(source.contains("updateLinkedParentProfileCopies(db, uid, uploaded.nickname, uploaded.avatar)"))
        assertTrue(source.contains("collection(\"linkedParents\").document(uid)"))
        assertTrue(source.contains("private val linkedChildProfileListeners"))
        assertTrue(source.contains("private fun listenToLinkedChildProfile(db: FirebaseFirestore, childUid: String)"))
        assertTrue(source.contains("it.copy(nickname = nickname, avatar = avatar"))
    }

    @Test
    fun `settings renders firebase warning only when isFirebase is false`() {
        val source = settingsSource()

        assertTrue(
            "Settings must render the Firebase warning based on isFirebase availability flag",
            source.contains("if (!isFirebase)") && source.contains("settings.firebase_warning")
        )
    }

    @Test
    fun `settings localized warning contains the correct Estonian and English copy`() {
        val source = allStringsSource()

        assertTrue(
            "Firebase warning Estonian copy must match the baseline contract",
            source.contains("Firebase pole saadaval. Lisa Firebase projekti seadistus, et sünkroonimine lubada.")
        )
        assertTrue(
            "Firebase warning English copy must match the baseline contract",
            source.contains("Firebase is not available. Add Firebase project configuration to enable sync.")
        )
    }

    @Test
    fun `a debug build shows the debug variant of the firebase warning`() {
        assertEquals("settings.firebase_warning_debug", firebaseWarningKey(debugBuild = true))
        assertEquals("settings.firebase_warning", firebaseWarningKey(debugBuild = false))
        assertTrue(settingsSource().contains("val debugBuild = LocalBuildFlags.current.debug"))
        assertTrue(settingsSource().contains("AppStrings.get(firebaseWarningKey(debugBuild), lang)"))
        assertTrue(AppStrings.get("settings.firebase_warning_debug", AppLanguage.ET).contains("arendusversioonis"))
        assertTrue(AppStrings.get("settings.firebase_warning_debug", AppLanguage.EN).contains("debug build"))
    }

    private fun allStringsSource(): String {
        val dir = sourceFile("src/main/kotlin/ee/nano/util/strings")
        return if (dir.isDirectory) {
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.joinToString("\n") { it.readText() }
        } else {
            sourceFile("src/main/kotlin/ee/nano/util/AppStrings.kt").readText()
        }
    }

    private fun settingsSource(): String =
        listOf("SettingsSectionContent", "SettingsAccountSection", "SettingsPairingSection", "SettingsDependentsSection", "SettingsSourcesSection")
            .joinToString("\n") { sourceFile("src/main/kotlin/ee/nano/ui/settings/$it.kt").readText() }

    private fun sourceFile(relativePath: String): File {
        val path = relativePath.removePrefix("src/main/kotlin/")
        return MAIN_SOURCE_ROOTS.map { repoPath("$it/$path") }.firstOrNull { it.exists() }
            ?: repoFile("shared/src/commonMain/kotlin/$path")
    }

    private companion object {
        val MAIN_SOURCE_ROOTS = listOf(
            "shared/src/commonMain/kotlin",
            "shared/src/androidMain/kotlin",
            "shared/src/iosMain/kotlin",
            "androidApp/src/main/kotlin",
        )
    }
}
