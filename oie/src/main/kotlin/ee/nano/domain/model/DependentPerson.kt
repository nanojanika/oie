package ee.nano.domain.model

data class DependentPerson(
    val id:         String,
    val nickname:   String,
    val avatar:     String,
    val colorIndex: Int
)

const val DEPENDENT_COLOR_COUNT = 8
