package ee.nano.sync

import com.google.firebase.auth.FirebaseAuth as NativeFirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore as NativeFirebaseFirestore
import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.FirebaseFirestore
import ee.nano.app.BuildFlags
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseProviderImplTest {

    @After
    fun tearDown() = unmockkStatic(NativeFirebaseAuth::class, NativeFirebaseFirestore::class)

    @Test
    fun `auth and firestore are the Firebase singletons`() {
        val auth = mockk<NativeFirebaseAuth>()
        val firestore = mockk<NativeFirebaseFirestore>()
        mockkStatic(NativeFirebaseAuth::class, NativeFirebaseFirestore::class)
        every { NativeFirebaseAuth.getInstance() } returns auth
        every { NativeFirebaseFirestore.getInstance() } returns firestore

        val provider = FirebaseProviderImpl(BuildFlags.PRODUCTION)

        assertSame(auth, nativeOf(provider.auth))
        assertSame(firestore, nativeOf(provider.firestore))
    }

    @Test
    fun `a build without a default Firebase app is unavailable, whatever the other switches say`() {
        assertFalse(FirebaseProviderImpl(BuildFlags.PRODUCTION.copy(firebaseConfigured = false)).isAvailable)
        assertFalse(FirebaseProviderImpl(DEBUG_EMULATORS.copy(firebaseConfigured = false)).isAvailable)
    }

    @Test
    fun `a build with a default Firebase app is available when its target is on`() {
        assertTrue(FirebaseProviderImpl(BuildFlags.PRODUCTION).isAvailable)
        assertTrue(FirebaseProviderImpl(DEBUG_EMULATORS).isAvailable)
        assertFalse("a debug build without an opt-in stays off", FirebaseProviderImpl(DEBUG_EMULATORS.copy(useFirebaseEmulators = false)).isAvailable)
    }

    private companion object {
        val DEBUG_EMULATORS = BuildFlags(debug = true, useFirebaseEmulators = true, firebaseEmulatorHost = "10.0.2.2", firebaseDebugProduction = false)
    }

    private fun nativeOf(auth: FirebaseAuth): Any? = field(auth, "android")

    private fun nativeOf(firestore: FirebaseFirestore): Any? = field(field(firestore, "wrapper")!!, "native")

    private fun field(owner: Any, name: String): Any? =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner)
}
