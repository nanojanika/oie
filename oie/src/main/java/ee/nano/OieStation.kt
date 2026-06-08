package ee.nano

enum class OieStation(val id: Int, val nameEt: String) {
    TALLINN(23, "Tallinn"),
    TARTU(25, "Tartu"),
    PARNU(27, "Pärnu"),
    JOHVI(29, "Jõhvi"),
    KURESSAARE(31, "Kuressaare");

    val stationId: String get() = id.toString()

    companion object {
        val DEFAULT = TALLINN

        fun fromId(id: Int): OieStation? = entries.find { it.id == id }

        fun fromIdOrDefault(id: Int): OieStation = fromId(id) ?: DEFAULT
    }
}
