package ee.nano.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.app
import dev.gitlive.firebase.firestore.firestore
import ee.nano.app.FirebaseTarget
import ee.nano.app.PollenApp
import ee.nano.testsupport.firebaseAvailable
import ee.nano.domain.repository.ISyncProfileStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import dev.gitlive.firebase.Firebase as GitLiveFirebase

@RunWith(AndroidJUnit4::class)
class DependentIdsServerConfirmationTest {

    private val pollenApp = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PollenApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val known = ConcurrentHashMap<String, Set<String>>()
    private val unexpectedStoreCalls = CopyOnWriteArrayList<String>()
    private var app: FirebaseApp? = null
    private var db: FirebaseFirestore? = null
    private var manager: ProfileSyncManager? = null

    @Before
    fun setUp() {
        assumeTrue("Firebase is not configured in this build", pollenApp.firebaseAvailable)
        val target = pollenApp.firebaseTarget
        assertTrue("Expected the emulator target, got $target", target is FirebaseTarget.Emulators)
        target as FirebaseTarget.Emulators
        val secondary = FirebaseApp.initializeApp(pollenApp, FirebaseApp.getInstance().options, "secondary-${UUID.randomUUID()}")
        app = secondary
        FirebaseAuth.getInstance(secondary).useEmulator(target.host, FirebaseTarget.AUTH_EMULATOR_PORT)
        db = FirebaseFirestore.getInstance(secondary).also {
            it.useEmulator(target.host, FirebaseTarget.FIRESTORE_EMULATOR_PORT)
        }
    }

    @After
    fun tearDown() {
        manager?.dispose()
        scope.cancel()
        try {
            val _ = app?.let { a -> FirebaseAuth.getInstance(a).currentUser?.let { runCatching { Tasks.await(it.delete(), WAIT_S, TimeUnit.SECONDS) } } }
            db?.let {
                Tasks.await(it.terminate(), WAIT_S, TimeUnit.SECONDS)
                Tasks.await(it.clearPersistence(), WAIT_S, TimeUnit.SECONDS)
            }
        } finally {
            app?.delete()
        }
    }

    @Test
    fun knownIdsArePersistedWhenTheServerOnlyConfirmsTheCache() {
        val auth = FirebaseAuth.getInstance(checkNotNull(app))
        val uid = checkNotNull(Tasks.await(auth.signInAnonymously(), WAIT_S, TimeUnit.SECONDS).user).uid
        val firestore = checkNotNull(db)
        Tasks.await(
            firestore.collection("users").document(uid).collection("dependents").document(DEP)
                .set(mapOf("nickname" to "Vanaema", "avatar" to "👵")),
            WAIT_S,
            TimeUnit.SECONDS
        )

        Tasks.await(firestore.disableNetwork(), WAIT_S, TimeUnit.SECONDS)

        val profileSync = ProfileSyncManager(scope, knownIdsOnlyStore())
        manager = profileSync
        profileSync.listenToDependents(GitLiveFirebase.firestore(GitLiveFirebase.app(checkNotNull(app).name)), uid) { _, _ -> }
        awaitTrue("the cached snapshot") { profileSync.dependents.value.any { it.id == DEP } }
        assertNull("a cached snapshot persists nothing", known[uid])

        Tasks.await(firestore.enableNetwork(), WAIT_S, TimeUnit.SECONDS)
        awaitTrue("the server's confirmation") { known[uid] != null }
        assertEquals(setOf(DEP), known[uid])
        assertEquals(emptyList<String>(), unexpectedStoreCalls)
    }

    private fun awaitTrue(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + WAIT_S * 1_000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(POLL_MS)
        assertTrue("$what did not arrive within $WAIT_S s", condition())
    }

    private fun knownIdsOnlyStore(): ISyncProfileStore = Proxy.newProxyInstance(
        ISyncProfileStore::class.java.classLoader,
        arrayOf(ISyncProfileStore::class.java)
    ) { _, method, args ->
        @Suppress("UNCHECKED_CAST")
        when (method.name) {
            "getKnownDependentIds" -> known[args[0] as String] ?: emptySet<String>()
            "setKnownDependentIds" -> {
                known[args[0] as String] = (args[1] as Set<String>).toSet()
                Unit
            }
            "toString" -> "knownIdsOnlyStore"
            "hashCode" -> System.identityHashCode(known)
            "equals" -> false
            else -> {
                unexpectedStoreCalls += method.name
                null
            }
        }
    } as ISyncProfileStore

    private companion object {
        const val DEP = "dep-secondary"
        const val WAIT_S = 20L
        const val POLL_MS = 100L
    }
}
