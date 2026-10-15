package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val AnalysisStrings = mapOf(
    "analysis.title"         to mapOf(AppLanguage.ET to "Analüüs",            AppLanguage.EN to "Analysis"),
    "analysis.overlaps_location_unavailable" to mapOf(
        AppLanguage.ET to "Õietolmuandmeid ei õnnestunud laadida: %1\$s. Sealsed kirjed puuduvad allolevatest arvudest, seega on arvud osalised. Välja jäi kirjeid: %2\$d.",
        AppLanguage.EN to "Could not load pollen data for %1\$s. Records made there are missing from the figures below, so they are partial. Records excluded: %2\$d."
    ),
    "analysis.overlaps_location_info" to mapOf(
        AppLanguage.ET to "Kattuvused, ravimivõrdlus ja märgitud mustrite ajajoon võrdlevad iga kirjet selle enda asukoha õietolmuga. Päevad, mil kirjeid pole, kasutavad valitud asukohta.",
        AppLanguage.EN to "Overlaps, the medication comparison and the recorded patterns timeline compare each record against its own location's pollen. Days without records use the selected location."
    ),
    "analysis.date_range"    to mapOf(AppLanguage.ET to "Ajavahemik",         AppLanguage.EN to "Time period"),
    "analysis.start_date"    to mapOf(AppLanguage.ET to "Alguskuupäev",       AppLanguage.EN to "Start date"),
    "analysis.end_date"      to mapOf(AppLanguage.ET to "Lõppkuupäev",        AppLanguage.EN to "End date"),
    "analysis.export"        to mapOf(AppLanguage.ET to "Ekspordi",           AppLanguage.EN to "Export"),
    "analysis.no_data"       to mapOf(AppLanguage.ET to "Andmeid pole",       AppLanguage.EN to "No data"),
    "analysis.collapse_header" to mapOf(AppLanguage.ET to "Ahenda päis",      AppLanguage.EN to "Collapse header"),
    "analysis.expand_header"   to mapOf(AppLanguage.ET to "Laienda päis",     AppLanguage.EN to "Expand header"),
    "analysis.hide_filters"    to mapOf(AppLanguage.ET to "Peida filtrid",    AppLanguage.EN to "Hide filters"),
    "analysis.show_filters"    to mapOf(AppLanguage.ET to "Näita filtreid",   AppLanguage.EN to "Show filters"),
    "analysis.prognosed_label" to mapOf(AppLanguage.ET to "Prognoositud",    AppLanguage.EN to "Forecast"),
    "analysis.measured_label"  to mapOf(AppLanguage.ET to "Mõõdetud",       AppLanguage.EN to "Measured"),
    "analysis.data_type_header" to mapOf(AppLanguage.ET to "Andmete tüüp", AppLanguage.EN to "Data type"),
    "analysis.allergies_header" to mapOf(AppLanguage.ET to "Allergiad", AppLanguage.EN to "Allergies"),
    "analysis.indicators_selected_count" to mapOf(AppLanguage.ET to "{selected}/{total} indikaator", AppLanguage.EN to "{selected}/{total} indicator"),
    "analysis.indicators_selected_count.plural" to mapOf(AppLanguage.ET to "{selected}/{total} indikaatorit", AppLanguage.EN to "{selected}/{total} indicators"),
    "analysis.all_indicators"       to mapOf(AppLanguage.ET to "Kõik indikaatorid",  AppLanguage.EN to "All indicators"),
    "analysis.select_all"     to mapOf(AppLanguage.ET to "Vali kõik",           AppLanguage.EN to "Select all"),
    "analysis.deselect_all"   to mapOf(AppLanguage.ET to "Eemalda kõik",        AppLanguage.EN to "Deselect all"),
    "analysis.sum_total"      to mapOf(AppLanguage.ET to "∑ Kokku",             AppLanguage.EN to "∑ Total"),
    "analysis.no_data_period" to mapOf(AppLanguage.ET to "Valitud perioodil pole andmeid", AppLanguage.EN to "No data for the selected period"),
    "analysis.zoom_out"       to mapOf(AppLanguage.ET to "Vähenda",             AppLanguage.EN to "Zoom out"),
    "analysis.zoom_in"        to mapOf(AppLanguage.ET to "Suurenda",            AppLanguage.EN to "Zoom in"),
    "analysis.csv_subject"    to mapOf(AppLanguage.ET to "Õietolmu andmed",     AppLanguage.EN to "Pollen data"),
    "analysis.csv_export"     to mapOf(AppLanguage.ET to "Ekspordi CSV",        AppLanguage.EN to "Export CSV"),
    "analysis.csv_failed"     to mapOf(AppLanguage.ET to "CSV eksport ebaõnnestus", AppLanguage.EN to "CSV export failed"),
    "analysis.csv_chooser"    to mapOf(AppLanguage.ET to "Ekspordi CSV",        AppLanguage.EN to "Export CSV"),
    "analysis.export_setup_title" to mapOf(AppLanguage.ET to "Ekspordi arsti jaoks", AppLanguage.EN to "Export for doctor"),
    "analysis.export_privacy"  to mapOf(AppLanguage.ET to "Fail sisaldab valitud inimeste tervise- ja ravimiandmeid. Salvesta või jaga seda ainult usaldusväärsesse kohta.", AppLanguage.EN to "This file contains selected people's health and medication data. Save or share it only to a trusted place."),
    "analysis.export_preview_cd" to mapOf(AppLanguage.ET to "Ekspordi eelvaade", AppLanguage.EN to "Export preview"),
    "analysis.export_oie_station" to mapOf(AppLanguage.ET to "Õietolmu jaam", AppLanguage.EN to "Pollen station"),
    "analysis.export_still_syncing" to mapOf(AppLanguage.ET to "Andmed alles sünkroniseeruvad. Eksport on võimalik, kui kõigi valitud inimeste kirjed on kohal.", AppLanguage.EN to "Data is still syncing. You can export once every selected person's records have arrived."),
    "analysis.export_place_note" to mapOf(AppLanguage.ET to "Iga kirje enda asukoht on failis omaette veerus.", AppLanguage.EN to "Each record's own location is in its own column in the file."),
    "analysis.export_groups"   to mapOf(AppLanguage.ET to "Andmerühmad",        AppLanguage.EN to "Data groups"),
    "analysis.export_filename" to mapOf(AppLanguage.ET to "Failinimi",          AppLanguage.EN to "Filename"),
    "analysis.export_save"     to mapOf(AppLanguage.ET to "Salvesta / laadi alla", AppLanguage.EN to "Save / download"),
    "analysis.export_share"    to mapOf(AppLanguage.ET to "Jaga",               AppLanguage.EN to "Share"),
    "analysis.export_save_cd"  to mapOf(AppLanguage.ET to "Salvesta CSV fail seadmesse", AppLanguage.EN to "Save CSV file to device"),
    "analysis.export_share_cd" to mapOf(AppLanguage.ET to "Jaga CSV faili teise rakendusse", AppLanguage.EN to "Share CSV file to another app"),
    "analysis.export_save_success" to mapOf(AppLanguage.ET to "CSV salvestatud", AppLanguage.EN to "CSV saved"),
    "analysis.export_save_cancelled" to mapOf(AppLanguage.ET to "Salvestamine tühistatud", AppLanguage.EN to "Save cancelled"),
    "analysis.export_failed" to mapOf(AppLanguage.ET to "CSV eksport ebaõnnestus", AppLanguage.EN to "CSV export failed"),
    "analysis.export_save_failed" to mapOf(AppLanguage.ET to "CSV salvestamine ebaõnnestus", AppLanguage.EN to "CSV save failed"),
    "analysis.export_share_started" to mapOf(AppLanguage.ET to "Jaga CSV-d", AppLanguage.EN to "Sharing CSV"),
    "analysis.export_share_failed" to mapOf(AppLanguage.ET to "CSV jagamine ebaõnnestus", AppLanguage.EN to "CSV share failed"),
    "analysis.export_show_advanced" to mapOf(AppLanguage.ET to "Vali mitu inimest", AppLanguage.EN to "Select multiple people"),
    "analysis.export_hide_advanced" to mapOf(AppLanguage.ET to "Peida mitme inimese valik", AppLanguage.EN to "Hide multi-person selection"),
    "analysis.export_active_person" to mapOf(AppLanguage.ET to "aktiivne", AppLanguage.EN to "active"),
    "analysis.export_group_oie" to mapOf(AppLanguage.ET to "õietolm", AppLanguage.EN to "pollen"),
    "analysis.export_group_health" to mapOf(AppLanguage.ET to "sümptomid ja allergeenid", AppLanguage.EN to "symptoms and allergens"),
    "analysis.export_group_med_periods" to mapOf(AppLanguage.ET to "ravimiperioodid", AppLanguage.EN to "medication periods"),
    "analysis.export_group_med_taken" to mapOf(AppLanguage.ET to "ravimi võtmise logid", AppLanguage.EN to "medication taken logs"),
    "analysis.data_tab" to mapOf(AppLanguage.ET to "Andmed", AppLanguage.EN to "Data"),
    "analysis.correlation_tab" to mapOf(AppLanguage.ET to "Korrelatsioon", AppLanguage.EN to "Correlation"),
    "analysis.trends_tab" to mapOf(AppLanguage.ET to "Trendid", AppLanguage.EN to "Trends"),
    "analysis.table_tab" to mapOf(AppLanguage.ET to "Tabel", AppLanguage.EN to "Table"),
    "analysis.overlaps_tab" to mapOf(AppLanguage.ET to "Kattuvused", AppLanguage.EN to "Overlaps"),
    "analysis.oie_impact" to mapOf(AppLanguage.ET to "Sümptomid õietolmu päevadel", AppLanguage.EN to "Symptoms on pollen days"),
    "analysis.marked_day_impact" to mapOf(AppLanguage.ET to "Päevamärge õietolmu päevadel", AppLanguage.EN to "Marked day on pollen days"),
    "analysis.symptom_oie.no_positive_values" to mapOf(
        AppLanguage.ET to "Mõõdetud õietolmuväärtusi (vähemalt 1) pole",
        AppLanguage.EN to "No measured pollen values of 1 or more"
    ),
    "analysis.symptom_oie.accessibility" to mapOf(
        AppLanguage.ET to "{symptom}: {oie}, keskmine mõõdetud väärtus {value} {unit}",
        AppLanguage.EN to "{symptom}: {oie}, average measured value {value} {unit}"
    ),
    "analysis.strong_allergen_hint" to mapOf(
        AppLanguage.ET to "Kui sama sagedusega kattuvuste seas on madalama tasemega õietolm eespool, võib see viidata tugevamale allergeenile — juba väike kogus võib sümptomeid põhjustada. See on tõenäosus, mitte kinnitus.",
        AppLanguage.EN to "When pollens overlap equally often, the one listed first at a lower level may be a stronger allergen — even a small amount could trigger symptoms. This is a likelihood, not a confirmation."
    ),
    "analysis.dominant_trigger" to mapOf(AppLanguage.ET to "Sagedasem kattuvus", AppLanguage.EN to "Frequent overlap"),
    "analysis.several_factors" to mapOf(AppLanguage.ET to "Mitmed tegurid", AppLanguage.EN to "Several factors"),
    "analysis.day_count" to mapOf(AppLanguage.ET to "{count}", AppLanguage.EN to "{count}"),
    "analysis.strength" to mapOf(AppLanguage.ET to "Kattuvuse määr", AppLanguage.EN to "Overlap level"),
    "analysis.none" to mapOf(AppLanguage.ET to "Puudub", AppLanguage.EN to "None"),
    "analysis.dominant_trigger_format" to mapOf(
        AppLanguage.ET to "{label}: {value}",
        AppLanguage.EN to "{label}: {value}"
    ),
    "analysis.count_with_breakdown" to mapOf(
        AppLanguage.ET to "{total} kord: {medicated} ravimiga, {nonMedicated} ravimita",
        AppLanguage.EN to "{total} time: {medicated} with medication, {nonMedicated} without"
    ),
    "analysis.count_with_breakdown.plural" to mapOf(
        AppLanguage.ET to "{total} korda: {medicated} ravimiga, {nonMedicated} ravimita",
        AppLanguage.EN to "{total} times: {medicated} with medication, {nonMedicated} without"
    ),
    "analysis.exposure_info" to mapOf(
        AppLanguage.ET to "{exposed} kord mõõdetud",
        AppLanguage.EN to "{exposed} time measured"
    ),
    "analysis.exposure_info.plural" to mapOf(
        AppLanguage.ET to "{exposed} korda mõõdetud",
        AppLanguage.EN to "{exposed} times measured"
    ),
    "analysis.no_symptoms_logged" to mapOf(
        AppLanguage.ET to "Sümptomeid pole märgitud",
        AppLanguage.EN to "No symptoms logged"
    ),
    "analysis.no_medication_logged" to mapOf(
        AppLanguage.ET to "Ravimeid pole märgitud",
        AppLanguage.EN to "No medication logged"
    ),
    "analysis.disclaimer" to mapOf(
        AppLanguage.ET to "Tulemused on personaalseks jälgimiseks",
        AppLanguage.EN to "Results are for personal tracking"
    ),
    "analysis.symptoms_and_wellbeing" to mapOf(AppLanguage.ET to "Sümptomid ja päevamärge", AppLanguage.EN to "Symptoms and marked day"),
    "analysis.color_legend.title" to mapOf(AppLanguage.ET to "Värvide tähendus", AppLanguage.EN to "Meaning of colors"),
    "analysis.color_legend.desc"  to mapOf(
        AppLanguage.ET to "Väärtus näitab keskmist kontsentratsiooni märkimise päevadel, mil päevane mõõtmine oli vähemalt 1:",
        AppLanguage.EN to "The value is the average concentration on recorded days with a daily measurement of at least 1:"
    ),
    "analysis.symptom_context" to mapOf(
        AppLanguage.ET to "Sümptomitega päevi: {days} / {total}",
        AppLanguage.EN to "Days with symptoms: {days} / {total}"
    ),
    "analysis.logic_title" to mapOf(
        AppLanguage.ET to "Kuidas seoseid leitakse?",
        AppLanguage.EN to "How are potential interactions identified?"
    ),
    "analysis.logic_desc" to mapOf(
        AppLanguage.ET to "Märgitud sümptomeid on võrreldud õietolmu tasemetega ning esile on toodud kattuvustega päevad. Sümptomite all on näidatud õietolmu esinemiskorrad sümptomi märkimise ajal (kattuvus), õietolmu esinemiste arv kokku ning esinemiskorrad päevadel, mil võeti ravimeid (💊) ja mil mitte (🧪). Kattuvused võivad viidata võimalikele seostele, kuid ei tõenda põhjuslikkust.",
        AppLanguage.EN to "Recorded symptoms have been compared with pollen levels, and days where they overlap are highlighted. Under symptoms, you can see pollen occurrences at the time of symptom recording (overlap), total pollen occurrences, and occurrences on days with medication (💊) and without (🧪). Overlaps may help to identify possible relationships, but they do not confirm causation."
    ),
    "analysis.missing_oie_data" to mapOf(
        AppLanguage.ET to "Valitud perioodil puuduvad mõõdetud õietolmu andmed, mistõttu ei saa leida seoseid sümptomite ja õietolmu vahel.",
        AppLanguage.EN to "Measured pollen data is missing for the selected period, so associations between symptoms and pollen cannot be identified."
    ),
    "analysis.horizontal_scroll_hint" to mapOf(
        AppLanguage.ET to "Libista horisontaalselt",
        AppLanguage.EN to "Slide horizontally"
    ),
    "analysis.overlaps.title" to mapOf(
        AppLanguage.ET to "Millega sinu päevamärked kattuvad?",
        AppLanguage.EN to "What affects your marked days?"
    ),
    "analysis.overlaps.description" to mapOf(
        AppLanguage.ET to "Kattuvuste alt leiad peamised õietolmu liigid ja muud tegurid, mis võivad mõjutada sinu päevamärkeid. Märgi päevikusse oma sümptomeid ja allergeene, et näha personaliseeritud analüüsi.",
        AppLanguage.EN to "Under Overlaps, you'll find the main types of pollen and other factors that may affect your marked days. Mark your symptoms and allergens in the diary to see a personalized analysis."
    ),
    "analysis.overlaps.no_data_period.title" to mapOf(
        AppLanguage.ET to "Perioodil puuduvad andmed",
        AppLanguage.EN to "No data in period"
    ),
    "analysis.overlaps.no_data_period.description" to mapOf(
        AppLanguage.ET to "Sellel ajavahemikul ei ole sümptomeid ega päevamärkeid lisatud. Vali teine periood või lisa andmeid päevikusse.",
        AppLanguage.EN to "No symptoms or marked days have been added for this time interval. Choose another period or add data to the diary."
    ),
    "analysis.overlaps.button.diary" to mapOf(
        AppLanguage.ET to "Ava päevik",
        AppLanguage.EN to "Open Diary"
    ),
    "analysis.recorded_patterns_timeline" to mapOf(
        AppLanguage.ET to "Salvestatud mustrite ajajoon",
        AppLanguage.EN to "Recorded Patterns Timeline"
    ),
    "analysis.effectiveness.title" to mapOf(
        AppLanguage.ET to "Sümptomite võrdlus ravimipäevadel",
        AppLanguage.EN to "Symptom comparison on medication days"
    ),
    "analysis.effectiveness.medication_day" to mapOf(
        AppLanguage.ET to "Ravimiga",
        AppLanguage.EN to "With medication"
    ),
    "analysis.effectiveness.non_medication_day" to mapOf(
        AppLanguage.ET to "Ravimita",
        AppLanguage.EN to "Without medication"
    ),
    "analysis.effectiveness.avg_oie" to mapOf(
        AppLanguage.ET to "Keskmine õietolm: {value} {unit}",
        AppLanguage.EN to "Average pollen: {value} {unit}"
    ),
    "analysis.effectiveness.action.view_details" to mapOf(
        AppLanguage.ET to "Vaata detaile",
        AppLanguage.EN to "View details"
    ),
    "analysis.effectiveness.all_symptoms" to mapOf(
        AppLanguage.ET to "Allergia sümptomid",
        AppLanguage.EN to "Allergy symptoms"
    ),
    "analysis.effectiveness.no_exposure_days" to mapOf(
        AppLanguage.ET to "Mõõdetud kokkupuutepäevi pole",
        AppLanguage.EN to "No measured exposure days"
    ),
    "analysis.effectiveness.progress_format" to mapOf(
        AppLanguage.ET to "{cohort}: {total} kokkupuutepäevast {current} päeval märgiti sümptomid",
        AppLanguage.EN to "{cohort}: {current} of {total} exposed day had recorded symptoms"
    ),
    "analysis.effectiveness.progress_format.plural" to mapOf(
        AppLanguage.ET to "{cohort}: {total} kokkupuutepäevast {current} päeval märgiti sümptomid",
        AppLanguage.EN to "{cohort}: {current} of {total} exposed days had recorded symptoms"
    ),
    "analysis.effectiveness.progress_none" to mapOf(
        AppLanguage.ET to "{cohort}: {total} kokkupuutepäevast ühelgi päeval ei märgitud sümptomeid",
        AppLanguage.EN to "{cohort}: the {total} exposed day had no recorded symptoms"
    ),
    "analysis.effectiveness.progress_none.plural" to mapOf(
        AppLanguage.ET to "{cohort}: {total} kokkupuutepäevast ühelgi päeval ei märgitud sümptomeid",
        AppLanguage.EN to "{cohort}: none of {total} exposed days had recorded symptoms"
    ),
    "analysis.effectiveness.diff_less" to mapOf(
        AppLanguage.ET to "Ravimipäevadel oli {association} {value} protsendipunkti võrra väiksem; seda {monitoring}.",
        AppLanguage.EN to "With medication, {association} was {value} percentage point lower; this {monitoring}."
    ),
    "analysis.effectiveness.diff_less.plural" to mapOf(
        AppLanguage.ET to "Ravimipäevadel oli {association} {value} protsendipunkti võrra väiksem; seda {monitoring}.",
        AppLanguage.EN to "With medication, {association} was {value} percentage points lower; this {monitoring}."
    ),
    "analysis.effectiveness.diff_more" to mapOf(
        AppLanguage.ET to "Ravimipäevadel oli {association} {value} protsendipunkti võrra suurem; seda {monitoring}.",
        AppLanguage.EN to "With medication, {association} was {value} percentage point higher; this {monitoring}."
    ),
    "analysis.effectiveness.diff_more.plural" to mapOf(
        AppLanguage.ET to "Ravimipäevadel oli {association} {value} protsendipunkti võrra suurem; seda {monitoring}.",
        AppLanguage.EN to "With medication, {association} was {value} percentage points higher; this {monitoring}."
    ),
    "analysis.effectiveness.diff_same" to mapOf(
        AppLanguage.ET to "Ravimipäevadel ja ravimita päevadel oli {association} sama.",
        AppLanguage.EN to "With and without medication, {association} was the same."
    ),
    "analysis.effectiveness.detailed_overview" to mapOf(
        AppLanguage.ET to "Detailne ülevaade",
        AppLanguage.EN to "Detailed overview"
    ),
    "analysis.symptoms" to mapOf(
        AppLanguage.ET to "Sümptomid",
        AppLanguage.EN to "Symptoms"
    ),
    "analysis.effectiveness.interpretation.association" to mapOf(
        AppLanguage.ET to "märgitud sümptomite kattuvus kokkupuutepäevadel",
        AppLanguage.EN to "recorded symptom overlap on pollen-exposure days"
    ),
    "analysis.effectiveness.interpretation.worth_monitoring" to mapOf(
        AppLanguage.ET to "võib olla väärt jälgida",
        AppLanguage.EN to "may be worth monitoring"
    ),
    "analysis.effectiveness.interpretation.disclaimer" to mapOf(
        AppLanguage.ET to "Salvestatud kattuvus ei tõesta põhjuslikku seost ega anna meditsiinilist nõu.",
        AppLanguage.EN to "Recorded overlap does not prove causation or provide medical advice."
    ),
    "analysis.effectiveness.diff_format" to mapOf(
        AppLanguage.ET to "{direction}: {sign}{value} pp",
        AppLanguage.EN to "{direction}: {sign}{value} pp"
    ),
    "analysis.effectiveness.diff_direction" to mapOf(
        AppLanguage.ET to "Ravimiga miinus ravimita",
        AppLanguage.EN to "With medication minus without medication"
    ),
    "analysis.effectiveness.diff_accessibility" to mapOf(
        AppLanguage.ET to "{direction}: {amount} protsendipunkt",
        AppLanguage.EN to "{direction}: {amount} percentage point"
    ),
    "analysis.effectiveness.diff_accessibility.plural" to mapOf(
        AppLanguage.ET to "{direction}: {amount} protsendipunkti",
        AppLanguage.EN to "{direction}: {amount} percentage points"
    ),
    "analysis.effectiveness.sign.positive" to mapOf(
        AppLanguage.ET to "positiivne {value}",
        AppLanguage.EN to "positive {value}"
    ),
    "analysis.effectiveness.sign.negative" to mapOf(
        AppLanguage.ET to "negatiivne {value}",
        AppLanguage.EN to "negative {value}"
    ),
    "analysis.effectiveness.sign.zero" to mapOf(
        AppLanguage.ET to "null",
        AppLanguage.EN to "zero"
    ),
    "analysis.effectiveness.unknown_recorded_symptom" to mapOf(
        AppLanguage.ET to "Märgitud sümptom",
        AppLanguage.EN to "Recorded symptom"
    ),
    "analysis.effectiveness.count_format" to mapOf(
        AppLanguage.ET to "{numerator} / {denominator} (päeval sümptomid / kokkupuude)",
        AppLanguage.EN to "{numerator} / {denominator} (days with symptoms / exposure)"
    ),
    "analysis.effectiveness.no_exposure" to mapOf(
        AppLanguage.ET to "{cohort}: mõõdetud kokkupuutepäevi pole",
        AppLanguage.EN to "{cohort}: no measured exposure days"
    ),
    "analysis.effectiveness.not_ready.title" to mapOf(
        AppLanguage.ET to "Võrdlus pole valmis",
        AppLanguage.EN to "Comparison not ready"
    ),
    "analysis.effectiveness.not_ready.body" to mapOf(
        AppLanguage.ET to "Vali pikem ajavahemik või lisa andmeid, et näha seoseid ravimite ja sümptomite vahel.",
        AppLanguage.EN to "Select a longer period or add more data to see associations between medication and symptoms."
    ),
    "analysis.effectiveness.action.clear" to mapOf(
        AppLanguage.ET to "Tühista valik",
        AppLanguage.EN to "Clear selection"
    ),
    "analysis.effectiveness.selection.selected" to mapOf(
        AppLanguage.ET to "valitud",
        AppLanguage.EN to "selected"
    ),
    "analysis.effectiveness.selection.not_selected" to mapOf(
        AppLanguage.ET to "valimata",
        AppLanguage.EN to "not selected"
    ),
    "analysis.effectiveness.evidence.symptom_overlap" to mapOf(
        AppLanguage.ET to "sümptomitega kokkupuude",
        AppLanguage.EN to "symptom overlap"
    ),
    "analysis.effectiveness.evidence.exposure_only" to mapOf(
        AppLanguage.ET to "kokkupuude ilma sümptomiteta",
        AppLanguage.EN to "exposure without symptoms"
    ),
    "analysis.effectiveness.selected_oie" to mapOf(
        AppLanguage.ET to "Valitud õietolmu tõend",
        AppLanguage.EN to "Selected pollen evidence"
    )
)

internal val SymptomNameTranslations = mapOf(
    "Aevastamine"       to "Sneezing",
    "Nohu"              to "Runny nose",
    "Sügelus"           to "Itching",
    "Köha"              to "Cough",
    "Silmade punetus"   to "Eye redness",
    "Lööve"             to "Rash",
    "Hingamisraskused"  to "Breathing difficulties",
    "Peavalu"           to "Headache",
    "Väsimus"           to "Fatigue",
    "Kurgu sügelus"     to "Throat itching",
    "Nina ummistus"     to "Nasal congestion",
    "Pisaravool"        to "Watery eyes",
    "Põletikuline nohu" to "Inflammatory runny nose",
    "Ninaverejooks"     to "Nosebleed",
    "Palavik"           to "Fever",
    "Tundmatu sümptom"  to "Unknown symptom"
)
