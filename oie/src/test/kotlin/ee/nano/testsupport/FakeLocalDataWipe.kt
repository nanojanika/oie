package ee.nano.testsupport

import ee.nano.domain.model.OwnDocIdentity
import ee.nano.domain.model.SweptOwnRecord
import ee.nano.domain.repository.ILocalDataWipe

enum class LocalTable {
    DIARY_ENTRIES, QUICK_MARKS, SYMPTOM_MARKS, MEDICATION_COURSES, TAKEN_LOGS, CUSTOM_MEDICATIONS,
    PREDEFINED_MEDICATIONS, CUSTOM_SYMPTOMS, PREDEFINED_SYMPTOMS, CUSTOM_ICONS, PENDING_CLEANUPS,
}

data class LocalRow(val table: LocalTable, val targetUid: String?)

internal class FakeLocalDataWipe(
    private val pendingCleanups: FakePendingCleanupRepository? = null,
) : ILocalDataWipe {

    private val stored = mutableListOf<LocalRow>()

    val rows: List<LocalRow> get() = stored.toList()

    fun seed(rows: List<LocalRow>) {
        stored += rows
    }

    override suspend fun clearAllUserData() {
        stored.retainAll { it.table in PREDEFINED_CATALOG }
        pendingCleanups?.wipeWhere { true }
    }

    override suspend fun deleteAllForTarget(targetUid: String) {
        stored.removeAll { it.targetUid == targetUid && it.table in PERSON_TABLES }
        pendingCleanups?.wipeWhere { it.targetUid == targetUid }
    }

    override suspend fun deleteUnlinkedChildData(targetUid: String) = deleteAllForTarget(targetUid)

    override suspend fun rowTargets(): Set<String> =
        stored.filter { it.table in PERSON_TABLES }.mapNotNull { it.targetUid }.toSet() +
            pendingCleanups?.cleanups.orEmpty().mapNotNull { it.targetUid }

    val ownDeletions = mutableListOf<List<OwnDocIdentity>>()

    var swept: (OwnDocIdentity) -> SweptOwnRecord? = { null }

    val restored = mutableListOf<SweptOwnRecord>()

    override suspend fun deleteSyncedOwnRecords(gone: List<OwnDocIdentity>): List<SweptOwnRecord> {
        ownDeletions += gone
        return gone.mapNotNull(swept)
    }

    override suspend fun restoreSweptOwnRecord(record: SweptOwnRecord): Boolean {
        restored += record
        return true
    }

    private companion object {
        val PREDEFINED_CATALOG = setOf(LocalTable.PREDEFINED_MEDICATIONS, LocalTable.PREDEFINED_SYMPTOMS)
        val COURSE_TABLES = setOf(LocalTable.MEDICATION_COURSES, LocalTable.TAKEN_LOGS)
        val PERSON_TABLES = COURSE_TABLES + setOf(
            LocalTable.CUSTOM_MEDICATIONS, LocalTable.DIARY_ENTRIES, LocalTable.QUICK_MARKS,
            LocalTable.SYMPTOM_MARKS, LocalTable.PENDING_CLEANUPS,
        )
    }
}
