package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val OieStrings = mapOf(
    "oie.title"           to mapOf(AppLanguage.ET to "Õietolm",          AppLanguage.EN to "Pollen"),
    "oie.symptoms_selected_count" to mapOf(AppLanguage.ET to "{count} valitud", AppLanguage.EN to "{count} selected"),
    "oie.all_symptoms"    to mapOf(AppLanguage.ET to "Kõik",               AppLanguage.EN to "All"),
    "oie.marked_day_default" to mapOf(AppLanguage.ET to "Päevamärge",      AppLanguage.EN to "Marked day"),
    "oie.refresh"         to mapOf(AppLanguage.ET to "Uuenda andmeid",    AppLanguage.EN to "Refresh data"),
    "oie.collapse_header" to mapOf(AppLanguage.ET to "Ahenda päis",       AppLanguage.EN to "Collapse header"),
    "oie.expand_header"   to mapOf(AppLanguage.ET to "Laienda päis",      AppLanguage.EN to "Expand header"),
    "oie.hide_filters"    to mapOf(AppLanguage.ET to "Peida filtrid",     AppLanguage.EN to "Hide filters"),
    "oie.show_filters"    to mapOf(AppLanguage.ET to "Näita filtreid",    AppLanguage.EN to "Show filters"),
    "oie.start_date"      to mapOf(AppLanguage.ET to "Alguskuupäev",      AppLanguage.EN to "Start date"),
    "oie.end_date"        to mapOf(AppLanguage.ET to "Lõppkuupäev",       AppLanguage.EN to "End date"),
    "oie.symptoms"        to mapOf(AppLanguage.ET to "Sümptomid",         AppLanguage.EN to "Symptoms"),
    "oie.medications"     to mapOf(AppLanguage.ET to "💊 Ravimid",        AppLanguage.EN to "💊 Medications"),
    "oie.source.measured" to mapOf(AppLanguage.ET to "Mõõdetud andmed", AppLanguage.EN to "Measured data"),
    "oie.source.brand"    to mapOf(AppLanguage.ET to "Ohuseire.ee", AppLanguage.EN to "Ohuseire.ee"),
    "oie.data_source"     to mapOf(AppLanguage.ET to "Mõõteandmete allikas: ohuseire.ee", AppLanguage.EN to "Measured data source: ohuseire.ee"),
    "oie.disclaimer"      to mapOf(
        AppLanguage.ET to "Mõõdetud õietolmuandmed pärinevad Keskkonnauuringute Keskuse ohuseire.ee teenusest.",
        AppLanguage.EN to "Measured pollen data is provided through the Environmental Research Centre's ohuseire.ee service."
    ),
    "oie.source.latestMeasured" to mapOf(
        AppLanguage.ET to "Viimased mõõdetud andmed:",
        AppLanguage.EN to "Latest measured data:"
    ),
    "oie.trends.period_info" to mapOf(
        AppLanguage.ET to "Kuvatakse perioodiks {start} - {end}.",
        AppLanguage.EN to "Shown for period {start} - {end}."
    ),
    "oie.trends.single_period_info" to mapOf(
        AppLanguage.ET to "Kuvatakse {date}.",
        AppLanguage.EN to "Shown for {date}."
    ),
    "oie.mine"            to mapOf(AppLanguage.ET to "Minu",               AppLanguage.EN to "Mine"),
    "stats.period_summary"   to mapOf(AppLanguage.ET to "Perioodi kokkuvõte", AppLanguage.EN to "Period summary"),
    "stats.dominant"         to mapOf(AppLanguage.ET to "Domineeriv",         AppLanguage.EN to "Dominant"),
    "stats.peak_value"       to mapOf(AppLanguage.ET to "Tippväärtus",        AppLanguage.EN to "Peak value"),
    "stats.active_count"     to mapOf(AppLanguage.ET to "Aktiivsed",          AppLanguage.EN to "Active"),
    "stats.peak_date"        to mapOf(AppLanguage.ET to "Tipp kuupäev",       AppLanguage.EN to "Peak date"),
    "stats.rising"           to mapOf(AppLanguage.ET to "Tõusutrendis",       AppLanguage.EN to "Rising trend"),
    "stats.species"          to mapOf(AppLanguage.ET to "liik",               AppLanguage.EN to "species"),
    "stats.species.plural"   to mapOf(AppLanguage.ET to "liiki",              AppLanguage.EN to "species"),
    "severity.none"          to mapOf(AppLanguage.ET to "Ei tuvastatud", AppLanguage.EN to "Not detected"),
    "severity.low"           to mapOf(AppLanguage.ET to "Madal",         AppLanguage.EN to "Low"),
    "severity.moderate"      to mapOf(AppLanguage.ET to "Mõõdukas",      AppLanguage.EN to "Moderate"),
    "severity.high"          to mapOf(AppLanguage.ET to "Kõrge",         AppLanguage.EN to "High"),
    "severity.very_high"     to mapOf(AppLanguage.ET to "Väga kõrge",   AppLanguage.EN to "Very high"),
    "indicator.alternaria"   to mapOf(AppLanguage.ET to "Alternaria",  AppLanguage.EN to "Alternaria"),
    "indicator.juniper"      to mapOf(AppLanguage.ET to "Kadakas",     AppLanguage.EN to "Juniper"),
    "indicator.birch"        to mapOf(AppLanguage.ET to "Kask",        AppLanguage.EN to "Birch"),
    "indicator.grass"        to mapOf(AppLanguage.ET to "Kõrrelised",  AppLanguage.EN to "Grasses"),
    "indicator.alder"        to mapOf(AppLanguage.ET to "Lepp",        AppLanguage.EN to "Alder"),
    "indicator.mugwort"      to mapOf(AppLanguage.ET to "Puju",        AppLanguage.EN to "Mugwort"),
    "indicator.hazel"        to mapOf(AppLanguage.ET to "Sarapuu",     AppLanguage.EN to "Hazel"),
    "indicator.goosefoot"    to mapOf(AppLanguage.ET to "Malts",       AppLanguage.EN to "Goosefoot"),
    "indicator.alternaria.desc" to mapOf(
        AppLanguage.ET to "Alternaria sp. on laialt levinud hallitusseen, mille spooride kontsentratsioonid saavutavad oma kõrgpunkti välisõhus suve lõpu poole. Laialt levinud allergeen, võib tekitada astmat.",
        AppLanguage.EN to "Alternaria sp. is a widespread mold fungus whose spore concentrations peak in outdoor air toward the end of summer. A common allergen, it can trigger asthma."
    ),
    "indicator.juniper.desc" to mapOf(
        AppLanguage.ET to "Kadakas on okaspuude perekond, mille esinemine on Eestis tavaline, Loode-Eestis ja saartel sage. Õitseb maist juunini. Kadakas on nõrk allergeen.",
        AppLanguage.EN to "Juniper is a conifer genus that is common in Estonia, especially in northwest Estonia and the islands. It blooms from May to June. Juniper is a weak allergen."
    ),
    "indicator.birch.desc" to mapOf(
        AppLanguage.ET to "Kask on lehtpuude perekond, mille esinemine Eestis on sage. Kask on laialt levinud ja agressiivne allergeen, õitseb aprillist juunini, ristuv allergia tekib eriti õunte suhtes, kuid ka teiste puu- ja juurviljade suhtes.",
        AppLanguage.EN to "Birch is a deciduous tree genus that is common in Estonia. Birch is a widespread and aggressive allergen, blooming from April to June; cross-reactions occur especially with apples and other tree fruits and vegetables."
    ),
    "indicator.grass.desc" to mapOf(
        AppLanguage.ET to "Kõrrelised on suur rohttaimede sugukond. Erinevad liigid õitsevad maist kuni septembrini. Kõrrelised on tugevad allergeenid.",
        AppLanguage.EN to "Grasses are a large family of herbaceous plants. Different species bloom from May through September. Grasses are strong allergens."
    ),
    "indicator.alder.desc" to mapOf(
        AppLanguage.ET to "Lepp on heitlehiste lehtpuude perekond, mis esinemine Eestis on tavaline. Lepp õitseb märts-aprill, kuid mõnel aastal võib lepa õietolmu olla õhus juba veebruaris. Lepp on tugev allergeen.",
        AppLanguage.EN to "Alder is a genus of deciduous trees that is common in Estonia. Alder blooms in March–April, but in some years alder pollen can be in the air as early as February. Alder is a strong allergen."
    ),
    "indicator.mugwort.desc" to mapOf(
        AppLanguage.ET to "Puju on rohttaimede perekond, mille liigid on Eestis kõikjal sagedad. Erinevad liigid õitsevad juulist septembrini. Puju on tugev allergeen.",
        AppLanguage.EN to "Mugwort is a genus of herbaceous plants whose species are common everywhere in Estonia. Different species bloom from July to September. Mugwort is a strong allergen."
    ),
    "indicator.hazel.desc" to mapOf(
        AppLanguage.ET to "Sarapuu on rohkesti harunev heitlehine kõrge põõsas, mis on kogu Eestis tavaline. Õitseb märtsis-aprillis enne lehistumist. Ristuv allergia võib tekkida teiste varajaste õitsejatega (kask, lepp). Inimesed, kes on väga tundlikud kase õietolmu suhtes, on sageli allergilised ka sarapuu õietolmule.",
        AppLanguage.EN to "Hazel is a bushy, multi-stemmed deciduous shrub that is common throughout Estonia. It blooms in March–April before leafing out. Cross-reactions may occur with other early bloomers (birch, alder). People highly sensitive to birch pollen are often allergic to hazel pollen as well."
    ),
    "indicator.goosefoot.desc" to mapOf(
        AppLanguage.ET to "Maltsalised on rohttaimede sugukond, mis on Eestis väga sage. Õitseb juulist septembrini. Malts on nõrk allergeen.",
        AppLanguage.EN to "Goosefoot is a family of herbaceous plants that is very common in Estonia. It blooms from July to September. Goosefoot is a weak allergen."
    ),
    "history.daily_readings" to mapOf(AppLanguage.ET to "Päevased mõõtmised", AppLanguage.EN to "Daily measurements"),
    "oie.info_about"       to mapOf(AppLanguage.ET to "Teave: {name}",   AppLanguage.EN to "About {name}"),
    "oie.source.open_site" to mapOf(AppLanguage.ET to "Ava ohuseire.ee", AppLanguage.EN to "Open ohuseire.ee")
)
