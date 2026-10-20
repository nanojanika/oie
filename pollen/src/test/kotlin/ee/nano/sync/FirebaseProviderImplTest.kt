package ee.nano.sync

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import ee.nano.app.PollenApp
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
    fun tearDown() = unmockkStatic(FirebaseAuth::class, FirebaseFirestore::class)

    private fun contextOf(app: Context): Context = mockk<Context>().also {
        every { it.applicationContext } returns app
    }

    @Test
    fun `a PollenApp without Firebase is unavailable`() {
        val app = mockk<PollenApp> { every { firebaseAvailable } returns false }

        assertFalse(FirebaseProviderImpl(contextOf(app)).isAvailable)
    }

    @Test
    fun `a PollenApp with Firebase is available`() {
        val app = mockk<PollenApp> { every { firebaseAvailable } returns true }

        assertTrue(FirebaseProviderImpl(contextOf(app)).isAvailable)
    }

    @Test
    fun `any other application leaves the verdict to getInstance`() {
        assertTrue(FirebaseProviderImpl(contextOf(mockk<Context>())).isAvailable)
    }

    @Test
    fun `availability is read when asked, not when the provider is built`() {
        var available = false
        val app = mockk<PollenApp> { every { firebaseAvailable } answers { available } }
        val provider = FirebaseProviderImpl(contextOf(app))

        available = true

        assertTrue(provider.isAvailable)
    }

    @Test
    fun `auth and firestore are the Firebase singletons`() {
        val auth = mockk<FirebaseAuth>()
        val firestore = mockk<FirebaseFirestore>()
        mockkStatic(FirebaseAuth::class, FirebaseFirestore::class)
        every { FirebaseAuth.getInstance() } returns auth
        every { FirebaseFirestore.getInstance() } returns firestore

        val provider = FirebaseProviderImpl(contextOf(mockk<Context>()))

        assertSame(auth, provider.auth)
        assertSame(firestore, provider.firestore)
    }
}
