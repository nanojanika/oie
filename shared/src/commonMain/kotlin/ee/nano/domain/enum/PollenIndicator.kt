package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import ee.nano.util.AppLanguage.EN

enum class PollenIndicator(
    val id: Int,
    val displayNameEt: String,
    val displayNameEn: String,
    val icon: String,
    val descriptionEt: String,
    val descriptionEn: String
) {
    ALTERNARIA(
        44, "Alternaria", "Alternaria", "🍄",
        "Alternaria sp. on laialt levinud hallitusseen, mille spooride kontsentratsioonid saavutavad oma kõrgpunkti välisõhus suve lõpu poole. Laialt levinud allergeen, võib tekitada astmat.",
        "Alternaria sp. is a widespread mold fungus whose spore concentrations peak in outdoor air toward the end of summer. A common allergen, it can trigger asthma."
    ),
    JUNIPER(
        47, "Kadakas", "Juniper", "🌲",
        "Kadakas on okaspuude perekond, mille esinemine on Eestis tavaline, Loode-Eestis ja saartel sage. Õitseb maist juunini. Kadakas on nõrk allergeen.",
        "Juniper is a conifer genus that is common in Estonia, especially in northwest Estonia and the islands. It blooms from May to June. Juniper is a weak allergen."
    ),
    BIRCH(
        48, "Kask", "Birch", "🌳",
        "Kask on lehtpuude perekond, mille esinemine Eestis on sage. Kask on laialt levinud ja agressiivne allergeen, õitseb aprillist juunini, ristuv allergia tekib eriti õunte suhtes, kuid ka teiste puu- ja juurviljade suhtes.",
        "Birch is a deciduous tree genus that is common in Estonia. Birch is a widespread and aggressive allergen, blooming from April to June; cross-reactions occur especially with apples and other tree fruits and vegetables."
    ),
    GRASS(
        49, "Kõrrelised", "Grasses", "🌾",
        "Kõrrelised on suur rohttaimede sugukond. Erinevad liigid õitsevad maist kuni septembrini. Kõrrelised on tugevad allergeenid.",
        "Grasses are a large family of herbaceous plants. Different species bloom from May through September. Grasses are strong allergens."
    ),
    ALDER(
        51, "Lepp", "Alder", "🍂",
        "Lepp on heitlehiste lehtpuude perekond, mis esinemine Eestis on tavaline. Lepp õitseb märts-aprill, kuid mõnel aastal võib lepa õietolmu olla õhus juba veebruaris. Lepp on tugev allergeen.",
        "Alder is a genus of deciduous trees that is common in Estonia. Alder blooms in March–April, but in some years alder pollen can be in the air as early as February. Alder is a strong allergen."
    ),
    MUGWORT(
        57, "Puju", "Mugwort", "🌱",
        "Puju on rohttaimede perekond, mille liigid on Eestis kõikjal sagedad. Erinevad liigid õitsevad juulist septembrini. Puju on tugev allergeen.",
        "Mugwort is a genus of herbaceous plants whose species are common everywhere in Estonia. Different species bloom from July to September. Mugwort is a strong allergen."
    ),
    HAZEL(
        59, "Sarapuu", "Hazel", "🌰",
        "Sarapuu on rohkesti harunev heitlehine kõrge põõsas, mis on kogu Eestis tavaline. Õitseb märtsis-aprillis enne lehistumist. Ristuv allergia võib tekkida teiste varajaste õitsejatega (kask, lepp). Inimesed, kes on väga tundlikud kase õietolmu suhtes, on sageli allergilised ka sarapuu õietolmule.",
        "Hazel is a bushy, multi-stemmed deciduous shrub that is common throughout Estonia. It blooms in March–April before leafing out. Cross-reactions may occur with other early bloomers (birch, alder). People highly sensitive to birch pollen are often allergic to hazel pollen as well."
    ),
    GOOSEFOOT(
        62, "Malts", "Goosefoot", "🌿",
        "Maltsalised on rohttaimede sugukond, mis on Eestis väga sage. Õitseb juulist septembrini. Malts on nõrk allergeen.",
        "Goosefoot is a family of herbaceous plants that is very common in Estonia. It blooms from July to September. Goosefoot is a weak allergen."
    );

    fun displayName(lang: AppLanguage): String = if (lang == EN) displayNameEn else displayNameEt
    fun description(lang: AppLanguage): String = if (lang == EN) descriptionEn else descriptionEt

    fun getThresholds(): Thresholds = when (this) {
        JUNIPER, HAZEL -> Thresholds(low = 10f, high = 80f)
        BIRCH, ALDER -> Thresholds(low = 10f, high = 100f)
        GRASS, MUGWORT -> Thresholds(low = 10f, high = 30f)
        GOOSEFOOT -> Thresholds(low = 7f, high = 10f)
        ALTERNARIA -> Thresholds(low = 20f, high = 100f)
    }

    companion object {
        fun fromId(id: Int): PollenIndicator? = entries.find { it.id == id }

        fun fromSpeciesKey(key: String): PollenIndicator? = when (key.uppercase()) {
            "ALDER"      -> ALDER
            "BIRCH"      -> BIRCH
            "GRASS"      -> GRASS
            "MUGWORT"    -> MUGWORT
            "HAZEL"      -> HAZEL
            "JUNIPER"    -> JUNIPER
            "ALTERNARIA" -> ALTERNARIA
            "GOOSEFOOT"  -> GOOSEFOOT
            else         -> null
        }
    }
}
