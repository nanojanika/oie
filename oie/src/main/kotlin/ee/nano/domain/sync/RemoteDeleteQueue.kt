package ee.nano.domain.sync

interface RemoteDeleteQueue {
    fun queueRemoteDelete(kind: String, remoteId: Long, targetUid: String?, sendTo: String?)

    fun forgetRemoteDelete(kind: String, remoteId: Long, targetUid: String?, upload: () -> Unit = {})

    suspend fun dropRemoteDelete(kind: String, remoteId: Long, targetUid: String?)

    fun forgetRemoteDeleteUnlessKept(kind: String, remoteId: Long, targetUid: String?, keptBeside: List<Long>, upload: () -> Unit)
}
