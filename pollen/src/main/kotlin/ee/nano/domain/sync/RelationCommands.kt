package ee.nano.domain.sync

import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.LinkedChild

data class GeneratedPairingCode(val code: String, val sinceCreatedMs: Long)

interface RelationCommands {
    suspend fun generatePairingCode(): GeneratedPairingCode?
    fun withdrawPairingCode(code: String)
    fun listenToPairingCodeDeletion(code: String, onDeleted: () -> Unit)
    suspend fun previewChildByCode(code: String): ChildLinkPreview?
    suspend fun linkChildByCode(code: String, allowExistingUpdate: Boolean = false): LinkedChild?
    fun unlinkChild(childUid: String)
    fun requestRoleChange()
    fun approveRoleChange(childUid: String)
    fun denyRoleChange(childUid: String)
    fun requestAccountDeletion()
    fun approveAccountDeletion(childUid: String)
    fun denyAccountDeletion(childUid: String)
    fun deleteMessage(messageId: String)
}
