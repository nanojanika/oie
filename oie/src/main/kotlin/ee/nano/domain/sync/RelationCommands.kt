package ee.nano.domain.sync

import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.LinkedChild

interface RelationCommands {
    suspend fun generatePairingCode(): String?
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
