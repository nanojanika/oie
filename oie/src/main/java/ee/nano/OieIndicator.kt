package ee.nano

enum class OieIndicator(
    val id: Int,
    val displayNameEt: String,
    val icon: String,
    val descriptionEt: String
) {
    ALTERNARIA(44, "Alternaria", "🍄", "Alternaria sp. on laialt levinud hallitusseen, mille spooride kontsentratsioonid saavutavad oma kõrgpunkti välisõhus suve lõpu poole. Laialt levinud allergeen, võib tekitada astmat."),
    JUNIPER(47, "Kadakas", "🌲", "Kadakas on okaspuude perekond, mille esinemine on Eestis tavaline, Loode-Eestis ja saartel sage. Õitseb maist juunini. Kadakas on nõrk allergeen."),
    BIRCH(48, "Kask", "🌳", "Kask on lehtpuude perekond, mille esinemine Eestis on sage. Kask on laialt levinud ja agressiivne allergeen, õitseb aprillist juunini, ristuv allergia tekib eriti õunte suhtes, kuid ka teiste puu- ja juurviljade suhtes."),
    GRASS(49, "Kõrrelised", "🌿", "Kõrrelised on suur rohttaimede sugukond. Erinevad liigid õitsevad maist kuni septembrini. Kõrrelised on tugevad allergeenid."),
    ALDER(51, "Lepp", "🍂", "Lepp on heitlehiste lehtpuude perekond, mis esinemine Eestis on tavaline. Lepp õitseb märts-aprill, kuid mõnel aastal võib lepa õietolmu olla õhus juba veebruaris. Lepp on tugev allergeen."),
    MUGWORT(57, "Puju", "🌱", "Puju on rohttaimede perekond, mille liigid on Eestis kõikjal sagedad. Erinevad liigid õitsevad juulist septembrini. Puju on tugev allergeen."),
    HAZEL(59, "Sarapuu", "🌰", "Sarapuu on rohkesti harunev heitlehine kõrge põõsas, mis on kogu Eestis tavaline. Õitseb märtsis-aprillis enne lehistumist. Ristuv allergia võib tekkida teiste varajaste õitsejatega (kask, lepp). Inimesed, kes on väga tundlikud kase õietolmu suhtes, on sageli allergilised ka sarapuu õietolmule."),
    GOOSEFOOT(62, "Malts", "🌾", "Maltsalised on rohttaimede sugukond, mis on Eestis väga sage. Õitseb juulist septembrini. Malts on nõrk allergeen.");

    companion object {
        fun fromId(id: Int): OieIndicator? = entries.find { it.id == id }
    }
}
