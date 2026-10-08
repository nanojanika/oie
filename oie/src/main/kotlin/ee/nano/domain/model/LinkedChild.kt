package ee.nano.domain.model

data class LinkedChild(
    val uid: String,
    val nickname: String,
    val avatar: String,
    val colorIndex: Int,
    val isInactive: Boolean = false
)

const val CHILD_COLOR_COUNT = 8
