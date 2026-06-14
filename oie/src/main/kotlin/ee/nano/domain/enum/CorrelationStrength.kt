package ee.nano.domain.enum

enum class CorrelationStrength(val labelEt: String) {
    NONE("Puudub"),
    LOW("Nõrk"),
    MODERATE("Mõõdukas"),
    HIGH("Tugev")
}
