package ee.ohuseire.oie

enum class TimeSlot(val labelEt: String) {
    FULL_DAY("Kogu päev"),
    MORNING("Hommik"),
    DAY("Päev"),
    EVENING("Õhtu"),
    NIGHT("Öö"),
    HOURLY("Tund")
}

enum class AllergenCategory(val labelEt: String) {
    FOOD("Toit"),
    ANIMAL("Loom"),
    CHEMICAL("Kemikaal"),
    DUST("Tolm"),
    MOLD("Hallitus"),
    OTHER("Muu")
}
