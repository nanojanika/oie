package ee.nano.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import ee.nano.app.FirebaseTarget
import ee.nano.app.PollenApp
import ee.nano.di.metro.appGraph
import ee.nano.di.metro.startAndroidRuntime
import ee.nano.di.metro.uninstallTestAppGraph
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.SyncState
import ee.nano.domain.usecase.SaveDiaryEntryUseCase
import ee.nano.testsupport.firebaseAvailable
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
class ProxyEntryWithoutNetworkTest {

    private val pollenApp = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PollenApp
    private var host: String? = null
    private var childToken: String? = null
    private var parentDb: FirebaseFirestore? = null
    private var parentUid: String? = null
    private var childUid: String? = null
    private val dependentIds = mutableSetOf<String>()

    @Before
    fun setUp() {
        assumeTrue("Firebase is not configured in this build", pollenApp.firebaseAvailable)
        val target = pollenApp.firebaseTarget
        assertTrue("Expected the emulator target, got $target", target is FirebaseTarget.Emulators)
        host = (target as FirebaseTarget.Emulators).host
        parentDb = FirebaseFirestore.getInstance()
    }

    @After
    fun tearDown() {
        val db = parentDb ?: return
        val _ = runCatching { await(db.enableNetwork()) }
        val parent = parentUid
        val child = childUid
        if (child != null) {
            for (collection in listOf(MARKS, ENTRIES)) {
                runCatching {
                    childDocumentNames("marks/$child/$collection")
                }.getOrDefault(emptyList()).forEach { val _ = runCatching { asChild("DELETE", it) } }
            }
            if (parent != null) {
                val _ = runCatching { asChild("DELETE", "${documents()}/users/$child/linkedParents/$parent") }
            }
            val _ = runCatching { asChild("DELETE", "${documents()}/users/$child/profile/data") }
            runBlocking { runCatching { appGraph.diaryDao.deleteAllForTarget(child) } }
        }
        if (parent != null) {
            if (child != null) {
                val _ = runCatching { await(db.collection("users").document(parent).collection("linkedChildren").document(child).delete()) }
            }
            dependentIds.forEach { id ->
                val root = db.collection("marks").document(parent).collection("dependents").document(id)
                for (collection in listOf(MARKS, ENTRIES)) {
                    runCatching { await(root.collection(collection).get(Source.SERVER)).documents }
                        .getOrDefault(emptyList()).forEach { val _ = runCatching { await(it.reference.delete()) } }
                }
                val _ = runCatching { await(db.collection("users").document(parent).collection("dependents").document(id).delete()) }
                runBlocking { val _ = runCatching { appGraph.diaryDao.deleteAllForTarget(id) } }
            }
            val _ = runCatching { await(db.waitForPendingWrites()) }
        }
        val _ = childToken?.let { token -> runCatching { authCall("accounts:delete", JSONObject().put("idToken", token)) } }
    }

    @Test
    fun recordsMadeForAChildAndADependentWithoutANetworkAreShownKeptAfterARestartAndSentAfterReconnecting() {
        val db = checkNotNull(parentDb)
        val parent = checkNotNull(runBlocking { appGraph.syncService.awaitCurrentUid(WAIT_S.seconds) }) { "the app did not sign in" }
        parentUid = parent
        val signedUp = authCall("accounts:signUp", JSONObject().put("returnSecureToken", true))
        childToken = signedUp.getString("idToken")
        val child = signedUp.getString("localId")
        childUid = child
        asChild("PATCH", "${documents()}/users/$child/profile/data", fields("nickname" to CHILD_NAME, "avatar" to "🐣", "role" to "child"))
        asChild("PATCH", "${documents()}/users/$child/linkedParents/$parent", fields("nickname" to "Vanem", "avatar" to "🦊"))
        await(
            db.collection("users").document(parent).collection("linkedChildren").document(child)
                .set(mapOf("nickname" to CHILD_NAME, "avatar" to "🐣"))
        )
        appGraph.syncService.createDependent(parent, DEPENDENT_NAME, "👵")
        awaitTrue("the linked child") { appGraph.syncService.linkedChildren.value.any { it.uid == child && !it.isInactive } }
        awaitTrue("the managed dependent") { dependentNamed(DEPENDENT_NAME) != null }
        val dependent = checkNotNull(dependentNamed(DEPENDENT_NAME))
        dependentIds += dependent
        await(db.waitForPendingWrites())

        await(db.disableNetwork())

        assertNull("adding a day mark returns no removed mark", appGraph.remoteWriteRouter.toggleChildSymptomMark(child, DAY))
        assertNull("adding a day mark returns no removed mark", appGraph.remoteWriteRouter.toggleDependentSymptomMark(dependent, DAY))
        runBlocking {
            appGraph.saveDiaryEntryUseCase(entryForm(child), emptyList())
            appGraph.saveDiaryEntryUseCase(entryForm(dependent), emptyList())
        }
        appGraph.syncService.createDependent(parent, NEW_DEPENDENT_NAME, "👴")

        awaitTrue("the child's day mark at once") { childMarkShown(child) }
        awaitTrue("the dependent's day mark at once") { dependentMarkShown(dependent) }
        awaitTrue("the new dependent at once") { dependentNamed(NEW_DEPENDENT_NAME) != null }
        val newDependent = checkNotNull(dependentNamed(NEW_DEPENDENT_NAME))
        dependentIds += newDependent
        val childEntry = checkNotNull(storedEntry(child)) { "the child's diary entry is not stored" }
        val dependentEntry = checkNotNull(storedEntry(dependent)) { "the dependent's diary entry is not stored" }
        assertEquals(listOf(NOTES, NOTES), listOf(childEntry.notes, dependentEntry.notes))
        assertEquals(listOf(parent, parent), listOf(childEntry.authorUid, dependentEntry.authorUid))
        assertFalse("nothing was refused while offline", appGraph.syncService.writeRejected.value)

        appGraph.syncService.dispose()
        uninstallTestAppGraph()
        startAndroidRuntime(pollenApp, pollenApp.flags)

        assertEquals(parent, runBlocking { appGraph.syncService.awaitCurrentUid(WAIT_S.seconds) })
        awaitTrue("the linked child after the restart") { appGraph.syncService.linkedChildren.value.any { it.uid == child } }
        awaitTrue("both dependents after the restart") { dependentNamed(DEPENDENT_NAME) == dependent && dependentNamed(NEW_DEPENDENT_NAME) == newDependent }
        awaitTrue("the child's day mark after the restart") { childMarkShown(child) }
        awaitTrue("the dependent's day mark after the restart") { dependentMarkShown(dependent) }
        assertEquals(SyncState.PENDING, storedEntry(child)?.syncState)
        assertEquals(SyncState.PENDING, storedEntry(dependent)?.syncState)
        assertEquals(childEntry.id, storedEntry(child)?.id)
        assertEquals(dependentEntry.id, storedEntry(dependent)?.id)

        val childMark = childMarks(db, child).document(shownChildMarkId(child))
        val dependentMark = dependentRoot(db, parent, dependent).collection(MARKS).document(shownDependentMarkId(dependent))
        val childEntryDoc = db.collection("marks").document(child).collection(ENTRIES).document(childEntry.id.toString())
        val dependentEntryDoc = dependentRoot(db, parent, dependent).collection(ENTRIES).document(dependentEntry.id.toString())
        val newDependentDoc = db.collection("users").document(parent).collection("dependents").document(newDependent)
        val sent = listOf(childMark, dependentMark, childEntryDoc, dependentEntryDoc, newDependentDoc)
        sent.forEach { doc ->
            val cached = await(doc.get(Source.CACHE))
            assertTrue("${doc.path} is not in the local cache", cached.exists())
            assertTrue("${doc.path} was sent although the network is off", cached.metadata.hasPendingWrites())
        }

        await(db.enableNetwork())
        await(db.waitForPendingWrites())

        val onServer = sent.map { doc -> await(doc.get(Source.SERVER)).also { assertTrue("${doc.path} did not reach the server", it.exists()) } }
        assertEquals(listOf(DAY, DAY, DAY, DAY), onServer.take(4).map { it.getString("date") })
        assertEquals(listOf(parent, parent, parent, parent), onServer.take(4).map(::authorOf))
        assertEquals(listOf(NOTES, NOTES), onServer.subList(2, 4).map { it.getString("notes") })
        assertEquals(NEW_DEPENDENT_NAME, onServer[4].getString("nickname"))
        assertEquals("the child reads one day mark from the server", 1, childDocumentNames("marks/$child/$MARKS").size)
        awaitTrue("the stored entries are marked as sent") {
            storedEntry(child)?.syncState == SyncState.SYNCED && storedEntry(dependent)?.syncState == SyncState.SYNCED
        }
        assertFalse("nothing was refused by the rules", appGraph.syncService.writeRejected.value)
    }

    private fun entryForm(targetUid: String) = SaveDiaryEntryUseCase.EntryForm(
        dateStr = DAY,
        existingEntry = null,
        timeSlot = TimeSlot.FULL_DAY,
        hour = null,
        overallSeverity = 3,
        notes = NOTES,
        symptoms = emptyMap(),
        allergens = emptyList(),
        stationId = PollenStation.DEFAULT.id,
        targetUid = targetUid
    )

    private fun dependentNamed(nickname: String): String? =
        appGraph.syncService.dependents.value.singleOrNull { it.nickname == nickname }?.id

    private fun childMarkShown(child: String): Boolean =
        appGraph.syncService.childrenSymptomMarks.value[child].orEmpty().any { it.date == DAY }

    private fun dependentMarkShown(dependent: String): Boolean =
        appGraph.syncService.dependentSymptomMarks.value[dependent].orEmpty().any { it.date == DAY }

    private fun shownChildMarkId(child: String): String =
        appGraph.syncService.childrenSymptomMarks.value[child].orEmpty().single { it.date == DAY }.id.toString()

    private fun shownDependentMarkId(dependent: String): String =
        appGraph.syncService.dependentSymptomMarks.value[dependent].orEmpty().single { it.date == DAY }.id.toString()

    private fun storedEntry(targetUid: String) = runBlocking { appGraph.diaryDao.getEntryWithRowsForDate(DAY, targetUid)?.entry }

    private fun childMarks(db: FirebaseFirestore, child: String) = db.collection("marks").document(child).collection(MARKS)

    private fun dependentRoot(db: FirebaseFirestore, parent: String, dependent: String): DocumentReference =
        db.collection("marks").document(parent).collection("dependents").document(dependent)

    private fun authorOf(doc: DocumentSnapshot): String? = doc.getString("authorUid")

    private fun documents(): String =
        "projects/${FirebaseApp.getInstance().options.projectId}/databases/(default)/documents"

    private fun fields(vararg pairs: Pair<String, String>): JSONObject =
        JSONObject().put("fields", JSONObject().apply { pairs.forEach { (key, value) -> put(key, JSONObject().put("stringValue", value)) } })

    private fun authCall(method: String, body: JSONObject): JSONObject = http(
        "POST",
        "http://${checkNotNull(host)}:${FirebaseTarget.AUTH_EMULATOR_PORT}/identitytoolkit.googleapis.com/v1/$method?key=emulator",
        body,
        token = null
    )

    private fun asChild(method: String, documentName: String, body: JSONObject? = null): JSONObject = http(
        method,
        "http://${checkNotNull(host)}:${FirebaseTarget.FIRESTORE_EMULATOR_PORT}/v1/$documentName",
        body,
        token = checkNotNull(childToken)
    )

    private fun childDocumentNames(collectionPath: String): List<String> {
        val listed = asChild("GET", "${documents()}/$collectionPath").optJSONArray("documents") ?: return emptyList()
        return (0 until listed.length()).map { listed.getJSONObject(it).getString("name") }
    }

    private fun http(method: String, url: String, body: JSONObject?, token: String?): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = HTTP_TIMEOUT_MS
            connection.readTimeout = HTTP_TIMEOUT_MS
            if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            check(code in 200..299) { "$method $url answered $code: $text" }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }

    private fun <T> await(task: Task<T>): T = Tasks.await(task, WAIT_S, TimeUnit.SECONDS)

    private fun awaitTrue(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + WAIT_S * 1_000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(POLL_MS)
        assertTrue("$what did not arrive within $WAIT_S s", condition())
    }

    private companion object {
        const val DAY = "2026-03-14"
        const val NOTES = "nohu"
        const val CHILD_NAME = "Laps"
        const val DEPENDENT_NAME = "Vanaema"
        const val NEW_DEPENDENT_NAME = "Vanaisa"
        const val MARKS = "symptomMarks"
        const val ENTRIES = "diaryEntries"
        const val WAIT_S = 20L
        const val POLL_MS = 100L
        const val HTTP_TIMEOUT_MS = 10_000
    }
}
