package ee.nano.domain.model



import androidx.compose.ui.graphics.Color

data class DependentPerson(
    val id:         String,
    val nickname:   String,
    val avatar:     String,
    val colorIndex: Int
) {
    val color: Color get() = DEPENDENT_PALETTE.getOrElse(colorIndex) { DEPENDENT_PALETTE[0] }
}

val DEPENDENT_PALETTE = listOf(
    Color(0xFFF06292),
    Color(0xFFAB47BC),
    Color(0xFF26C6DA),
    Color(0xFFFF8A65),
    Color(0xFF8D6E63),
    Color(0xFF78909C),
    Color(0xFF9CCC65),
    Color(0xFFFFCA28)
)
