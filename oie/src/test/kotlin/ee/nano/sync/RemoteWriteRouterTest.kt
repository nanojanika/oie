package ee.nano.sync

import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_CHILD
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteWriteRouterTest {

    private val profile = FakeUserProfileRepository()
    private val personCache = FakePersonCacheRepository(profile)
    private val sync = FakeSyncRoles().apply {
        currentUid.value = "me"
        linkedChildren.value = listOf(LinkedChild("child", "Mia", "🐱", 0))
        dependents.value = listOf(DependentPerson("dep", "Isa", "👴", 0))
        remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 4L, date = DAY))
    }
    private val router = RemoteWriteRouter(sync, sync, sync, profile, personCache, sync, sync, sync, currentStationId = { 23 })

    private val mark = SymptomMark(id = 1L, date = DAY)
    private val quickMark = QuickMark(id = 2L, date = DAY, icon = "🌧")
    private val entry = MedicationEntry(id = 3L, medicationId = 5L, startDate = DAY)
    private val record = MedicationRecord(id = 5L, name = "Tilgad")
    private val log = MedicationTakenLog(id = 6L, medicationEntryId = 3L, date = DAY)

    private fun everyGatedWrite(target: String?): List<Pair<String, () -> Unit>> = listOf(
        "toggleDependentSymptomMark" to { router.toggleDependentSymptomMark(target ?: "dep", DAY) },
        "uploadDependentSymptomMark" to { router.uploadDependentSymptomMark(target ?: "dep", mark) },
        "deleteDependentSymptomMark" to { router.deleteDependentSymptomMark(target ?: "dep", 1L) },
        "onSymptomMarkToggled" to { router.onSymptomMarkToggled(target.orEmpty(), mark, null) },
        "uploadQuickMark" to { router.uploadQuickMark(quickMark, target) },
        "uploadQuickMarkCorrection" to { router.uploadQuickMarkCorrection(quickMark, target) },
        "deleteQuickMarkRemote" to { router.deleteQuickMarkRemote(2L, target) },
        "uploadDiaryEntryFull" to { router.uploadDiaryEntryFull(DiaryEntry(id = 7L, date = DAY), emptyList(), emptyList(), emptyList(), target) },
        "deleteDiaryEntryRemote" to { router.deleteDiaryEntryRemote(7L, target) },
        "uploadMedicationEntry" to { router.uploadMedicationEntry(entry, target, record) },
        "deleteMedicationEntryRemote" to { router.deleteMedicationEntryRemote(3L, target) },
        "uploadMedicationRecord" to { router.uploadMedicationRecord(record, target) },
        "deleteMedicationRecordRemote" to { router.deleteMedicationRecordRemote(5L, target) },
        "uploadMedicationTakenLog" to { router.uploadMedicationTakenLog(log, target) },
        "deleteMedicationTakenLogRemote" to { router.deleteMedicationTakenLogRemote(6L, target) },
        "deleteOwnRemoteSymptomMarkByDate" to { router.deleteOwnRemoteSymptomMarkByDate(DAY) },
        "updateChildSymptomMark" to { router.updateChildSymptomMark(target ?: "child", mark) },
        "toggleChildSymptomMark" to { router.toggleChildSymptomMark(target ?: "child", DAY) },
    )

    @Test
    fun `a closed own account makes every gated wrapper do nothing`() {
        profile.save(profile.get().copy(isInactive = true))

        everyGatedWrite(null).forEach { (name, write) ->
            write()
            assertEquals("$name wrote although the account is closed", emptyList<FakeSyncRoles.Call>(), sync.calls)
        }
    }

    @Test
    fun `a child the linked list does not confirm blocks every child-aimed wrapper and raises the rejection`() {
        personCache.savePersonType("gone", TYPE_CHILD)

        everyGatedWrite("gone").filterNot { it.first == "deleteOwnRemoteSymptomMarkByDate" }.forEach { (name, write) ->
            sync.calls.clear()
            write()
            assertEquals("$name was not gated", listOf(FakeSyncRoles.Call("reportWriteRejected")), sync.calls)
        }
    }

    @Test
    fun `an inactive linked child is blocked, a dependent never is`() {
        sync.linkedChildren.value = listOf(LinkedChild("child", "Mia", "🐱", 0, isInactive = true))

        router.uploadQuickMark(quickMark, "child")
        router.uploadQuickMark(quickMark, "dep")

        assertEquals(listOf(FakeSyncRoles.Call("reportWriteRejected"), FakeSyncRoles.Call("uploadQuickMark", listOf("dep", quickMark, false))), sync.calls)
    }

    @Test
    fun `allowed writes go to the target or the own namespace`() {
        router.uploadQuickMark(quickMark, null)
        router.uploadQuickMarkCorrection(quickMark, "child")
        router.onSymptomMarkToggled("", null, 9L)
        router.deleteOwnRemoteSymptomMarkByDate(DAY)

        assertEquals(
            listOf(
                FakeSyncRoles.Call("uploadQuickMark", listOf("me", quickMark, false)),
                FakeSyncRoles.Call("uploadQuickMark", listOf("child", quickMark, true)),
                FakeSyncRoles.Call("deleteSymptomMarkRemote", listOf("me", 9L)),
                FakeSyncRoles.Call("deleteSymptomMarkRemote", listOf("me", 4L)),
            ),
            sync.calls
        )
    }

    @Test
    fun `a mark toggled on for a child takes the preselected station`() {
        router.toggleChildSymptomMark("child", DAY)

        val uploaded = sync.calls.single().args[1] as SymptomMark
        assertEquals(DAY to 23, uploaded.date to uploaded.stationId)
    }

    @Test
    fun `a symptom-mark write reports whether it went out`() {
        assertTrue(router.onSymptomMarkToggled("", mark, null))
        assertTrue(router.onSymptomMarkToggled("me", null, 9L))
        assertFalse("nothing to write", router.onSymptomMarkToggled("", null, null))

        sync.currentUid.value = null
        assertFalse("signed out", router.onSymptomMarkToggled("", mark, null))

        sync.currentUid.value = "me"
        profile.save(profile.get().copy(isInactive = true))
        assertFalse("closed account", router.onSymptomMarkToggled("", mark, null))
        assertEquals(2, sync.calls.size)
    }

    private companion object {
        const val DAY = "2026-05-04"
    }
}
