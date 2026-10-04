package ee.nano.domain.model

data class ChildLinkPreview(
    val code: String,
    val childUid: String,
    val nickname: String,
    val avatar: String,
    val isAlreadyLinked: Boolean
)

data class RoleChangeRequest(
    val uid: String,
    val nickname: String,
    val avatar: String,
    val timestamp: Long
)

data class AccountDeletionRequest(
    val uid: String,
    val nickname: String,
    val avatar: String,
    val timestamp: Long
)

data class SystemMessage(
    val id: String,
    val type: String,
    val payload: Map<String, Any> = emptyMap(),
    val timestamp: Long? = null
)
