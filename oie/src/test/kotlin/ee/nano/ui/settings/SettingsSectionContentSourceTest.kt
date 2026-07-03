package ee.nano.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SettingsSectionContentSourceTest {

    @Test
    fun `settings source does not expose google or guest account ui keys`() {
        val source = settingsSourceFile().readText()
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
    fun `obsolete settings auth copy is removed from app strings`() {
        val source = sourceFile("src/main/kotlin/ee/nano/util/AppStrings.kt").readText()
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
        assertFalse(
            "AuthScreen.kt must not remain as a user-facing Google sign-in gate",
            sourceFileOrNull("src/main/kotlin/ee/nano/ui/auth/AuthScreen.kt")?.isFile == true
        )
    }

    @Test
    fun `non google sharing settings controls remain reachable`() {
        val source = settingsSourceFile().readText()
        val requiredKeys = listOf(
            "settings.share_with_parent",
            "settings.generate_code",
            "settings.add_child",
            "settings.managed_persons",
            "settings.add_person",
            "settings.language",
            "settings.default_view"
        )

        requiredKeys.forEach { key ->
            assertTrue("Settings UI must retain non-Google control $key", source.contains(key))
        }
    }

    private fun settingsSourceFile(): File {
        return sourceFile("src/main/kotlin/ee/nano/ui/settings/SettingsSectionContent.kt")
    }

    private fun sourceFile(relativePath: String): File {
        return sourceFileOrNull(relativePath)
            ?: error("$relativePath not found from ${File(".").absolutePath}")
    }

    private fun sourceFileOrNull(relativePath: String): File? {
        val candidates = listOf(
            File(relativePath),
            File("oie/$relativePath")
        )
        return candidates.firstOrNull { it.exists() }
    }
}
