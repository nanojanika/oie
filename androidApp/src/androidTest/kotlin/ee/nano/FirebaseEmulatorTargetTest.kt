package ee.nano

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import ee.nano.app.FirebaseTarget
import ee.nano.app.PollenApp
import ee.nano.testsupport.firebaseAvailable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class FirebaseEmulatorTargetTest {

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PollenApp

    @Test
    fun firestoreAndAuth_useTheEmulators() {
        assumeTrue("Firebase is not configured in this build", app.firebaseAvailable)
        val target = app.firebaseTarget
        assertTrue("Expected Firestore and Auth on the emulators, got $target", target is FirebaseTarget.Emulators)
        target as FirebaseTarget.Emulators
        assertEquals("${target.host}:${FirebaseTarget.FIRESTORE_EMULATOR_PORT}", FirebaseFirestore.getInstance().firestoreSettings.host)
        assertTrue("The emulator-data marker is missing", File(app.noBackupFilesDir, FirebaseTarget.EMULATOR_DATA_MARKER).isFile)

        val user = awaitSignedInUser()
        assertNotNull("The app did not sign in within $SIGN_IN_WAIT_MS ms", user)
        val token = checkNotNull(Tasks.await(user!!.getIdToken(false), SIGN_IN_WAIT_MS, TimeUnit.MILLISECONDS).token)
        val header = String(Base64.decode(token.substringBefore('.'), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
        assertTrue("Expected an unsigned emulator token, got header $header", header.contains("\"alg\":\"none\""))
    }

    private fun awaitSignedInUser() = FirebaseAuth.getInstance().let { auth ->
        val deadline = System.currentTimeMillis() + SIGN_IN_WAIT_MS
        while (auth.currentUser == null && System.currentTimeMillis() < deadline) Thread.sleep(POLL_MS)
        auth.currentUser
    }

    private companion object {
        const val SIGN_IN_WAIT_MS = 30_000L
        const val POLL_MS = 200L
    }
}
