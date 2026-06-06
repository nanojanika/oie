package ee.ohuseire.oie

enum class OieIndicator(val id: Int, val displayNameEt: String, val icon: String) {
    ALDER(44,  "Lepp",        "🍂"),
    GRASS(47,  "Kõrrelised",  "🌿"),
    BIRCH(48,  "Kask",        "🌳"),
    HAZEL(49,  "Sarapuu",     "🌰"),
    MUGWORT(51,"Puju",        "🌱"),
    RAGWEED(57,"Ambroosia",   "🌼"),
    PINE(59,   "Mänd",        "🌲"),
    SPRUCE(62, "Kuusk",       "🎄");

    companion object {
        fun fromId(id: Int): OieIndicator? = values().find { it.id == id }
    }
}
