package ee.nano.sync

import ee.nano.util.DefaultClock
import android.util.SparseArray
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.testsupport.commonFirestore
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.unmockkConstructor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WriteRejectionReportingTest {

    private val nativeDb = mockk<FirebaseFirestore>()

    private val db = commonFirestore(nativeDb)
    private val doc = mockk<DocumentReference>()
    private var rejections = 0

    @Before
    fun setup() {
        stubAndroidLog()
        mockkConstructor(SparseArray::class)
        every { anyConstructed<SparseArray<Any>>().get(any()) } returns null
        every { anyConstructed<SparseArray<Any>>().put(any(), any()) } returns Unit
        val coll = mockk<CollectionReference>()
        every { nativeDb.collection(any()) } returns coll
        every { coll.document(any()) } returns doc
        every { doc.collection(any()) } returns coll
    }

    @After
    fun tearDown() {
        unstubAndroidLog()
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
    fun `medication write rejected by the rules is reported`() {
        every { doc.set(any()) } returns failed(permissionDenied())

        runMedicationUpload()

        assertEquals(1, rejections)
    }

    @Test
    fun `medication write failing with a plain exception is not reported`() {
        every { doc.set(any()) } returns failed(IllegalStateException("offline"))

        runMedicationUpload()

        assertEquals(0, rejections)
    }

    private fun runDiaryUpload() {
        val scope = TestScope()
        DiarySyncManager(scope) { rejections++ }
            .uploadSymptomMark(db, "parent", "kid", SymptomMark(id = 1L, date = "2026-09-26"), isDependent = false)
        scope.advanceUntilIdle()
    }

    private fun runMedicationUpload() {
        val scope = TestScope()
        MedicationSyncManager(scope, DefaultClock()) { rejections++ }
            .uploadMedicationRecord(db, "parent", "kid", MedicationRecord(id = 7L, name = "Zyrtec", isCustom = true), isDependent = false)
        scope.advanceUntilIdle()
    }

    private fun permissionDenied() = firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED)

    private fun firestoreError(code: FirebaseFirestoreException.Code): FirebaseFirestoreException =
        mockk<FirebaseFirestoreException>(relaxed = true).also { every { it.code } returns code }

    private fun <T> failed(e: Exception): Task<T> = Tasks.forException(e)
}
