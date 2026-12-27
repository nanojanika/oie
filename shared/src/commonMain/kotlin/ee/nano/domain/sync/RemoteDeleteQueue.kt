package ee.nano.domain.sync

import ee.nano.domain.enum.MedicationStatus

interface RemoteDeleteQueue {
    fun queueRemoteDelete(kind: String, remoteId: Long, targetUid: String?, sendTo: String?)

    suspend fun deleteRowsAndQueue(kind: String, targetUid: String?, sendTo: () -> String?, deleteRows: suspend () -> List<Long>)

    fun forgetRemoteDelete(kind: String, remoteId: Long, targetUid: String?, upload: () -> Unit = {})

    suspend fun dropRemoteDelete(kind: String, remoteId: Long, targetUid: String?)

    fun forgetRemoteDeleteUnlessKept(kind: String, remoteId: Long, targetUid: String?, keptBeside: List<Long>, upload: () -> Unit)

    suspend fun queueStatusChange(courseId: Long, status: MedicationStatus, derivedFrom: Long, targetUid: String?)
}
