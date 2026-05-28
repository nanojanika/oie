package ee.ohuseire.oie

enum class OieIndicator(val id: Int, val displayNameEt: String) {
    BIRCH(48, "Kask"),
    GRASS(47, "Kõrrelised"),
    ALDER(44, "Lepp"),
    HAZEL(49, "Sarapuu"),
    MUGWORT(51, "Puju"),
    RAGWEED(57, "Ambroosia"),
    PINE(59, "Mänd"),
    SPRUCE(62, "Kuusk");

    companion object {
        fun fromId(id: Int): OieIndicator? = values().find { it.id == id }
    }
}
