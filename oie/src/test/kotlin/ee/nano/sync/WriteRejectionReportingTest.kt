package ee.nano.sync

import android.util.Log
import android.util.SparseArray
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import ee.nano.domain.model.SymptomMark
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.unmockkConstructor
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class WriteRejectionReportingTest {

    private val db = mockk<FirebaseFirestore>()
    private val doc = mockk<DocumentReference>()
    private var rejections = 0

    @Before
    fun setup() {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        mockkConstructor(SparseArray::class)
        every { anyConstructed<SparseArray<Any>>().get(any()) } returns null
        every { anyConstructed<SparseArray<Any>>().put(any(), any()) } returns Unit
        val coll = mockk<CollectionReference>()
        every { db.collection(any()) } returns coll
        every { coll.document(any()) } returns doc
        every { doc.collection(any()) } returns coll
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
        unmockkConstructor(SparseArray::class)
    }

    @Test
    fun `diary write rejected by the rules is reported`() {
        every { doc.set(any()) } returns failed(permissionDenied())

        runDiaryUpload()

        assertEquals(1, rejections)
    }

    @Test
    fun `diary write failing for another reason is not reported`() {
        every { doc.set(any()) } returns failed(firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE))

        runDiaryUpload()

        assertEquals(0, rejections)
    }

    @Test
    fun `medication delete rejected by the rules is reported`() {
        every { doc.delete() } returns failed(permissionDenied())

        runMedicationDelete()

        assertEquals(1, rejections)
    }

    @Test
    fun `medication delete failing with a plain exception is not reported`() {
        every { doc.delete() } returns failed(IllegalStateException("offline"))

        runMedicationDelete()

        assertEquals(0, rejections)
    }

    private fun runDiaryUpload() {
        val scope = TestScope()
        DiarySyncManager(scope) { rejections++ }
            .uploadSymptomMark(db, "kid", SymptomMark(id = 1L, date = "2026-09-26"))
        scope.advanceUntilIdle()
    }

    private fun runMedicationDelete() {
        val scope = TestScope()
        MedicationSyncManager(scope) { rejections++ }
            .deleteMedicationEntryRemote(db, "parent", "kid", entryId = 7L, isDependent = false)
        scope.advanceUntilIdle()
    }

    private fun permissionDenied() = firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED)

    private fun firestoreError(code: FirebaseFirestoreException.Code): FirebaseFirestoreException =
        mockk<FirebaseFirestoreException>(relaxed = true).also { every { it.code } returns code }

    private fun <T> failed(e: Exception): Task<T> = Tasks.forException(e)
}
