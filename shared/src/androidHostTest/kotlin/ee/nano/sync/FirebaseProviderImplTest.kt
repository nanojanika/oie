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
import org.junit.Assert.assertSame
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

    private fun nativeOf(auth: FirebaseAuth): Any? = field(auth, "android")

    private fun nativeOf(firestore: FirebaseFirestore): Any? = field(field(firestore, "wrapper")!!, "native")

    private fun field(owner: Any, name: String): Any? =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner)
}
