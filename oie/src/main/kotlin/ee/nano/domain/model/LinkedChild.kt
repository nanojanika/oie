package ee.nano.domain.model



import androidx.compose.ui.graphics.Color

data class LinkedChild(
    val uid: String,
    val nickname: String,
    val avatar: String,
    val colorIndex: Int,
    val isInactive: Boolean = false
) {
    val color: Color get() = CHILD_PALETTE.getOrElse(colorIndex) { CHILD_PALETTE[0] }
}

val CHILD_PALETTE = listOf(
    Color(0xFF4CAF50),
    Color(0xFF2196F3),
    Color(0xFFFF9800),
    Color(0xFF9C27B0),
    Color(0xFFF44336),
    Color(0xFF00BCD4),
    Color(0xFFFF5722),
    Color(0xFF3F51B5)
)
