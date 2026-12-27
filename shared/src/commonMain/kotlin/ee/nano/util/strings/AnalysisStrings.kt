package ee.nano.util.strings

import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET

internal val AnalysisStrings = mapOf(
    "analysis.title"         to mapOf(ET to "Analüüs",            EN to "Analysis"),
    "analysis.overlaps_location_unavailable" to mapOf(
        ET to "Õietolmuandmeid ei õnnestunud laadida: %1\$s. Sealsed kirjed puuduvad allolevatest arvudest, seega on arvud osalised. Välja jäi kirjeid: %2\$d.",
        EN to "Could not load pollen data for %1\$s. Records made there are missing from the figures below, so they are partial. Records excluded: %2\$d."
    ),
    "analysis.overlaps_location_info" to mapOf(
        ET to "Kattuvused, ravimivõrdlus ja märgitud mustrite ajajoon võrdlevad iga kirjet selle enda asukoha õietolmuga. Päevad, mil kirjeid pole, kasutavad valitud asukohta.",
        EN to "Overlaps, the medication comparison and the recorded patterns timeline compare each record against its own location's pollen. Days without records use the selected location."
    ),
    "analysis.start_date"    to mapOf(ET to "Alguskuupäev",       EN to "Start date"),
    "analysis.end_date"      to mapOf(ET to "Lõppkuupäev",        EN to "End date"),
    "analysis.no_data"       to mapOf(ET to "Andmeid pole",       EN to "No data"),
    "analysis.prognosed_label" to mapOf(ET to "Prognoositud",    EN to "Forecast"),
    "analysis.measured_label"  to mapOf(ET to "Mõõdetud",       EN to "Measured"),
    "analysis.data_type_header" to mapOf(ET to "Andmete tüüp", EN to "Data type"),
    "analysis.allergies_header" to mapOf(ET to "Allergiad", EN to "Allergies"),
    "analysis.indicators_selected_count" to mapOf(ET to "{selected}/{total} indikaator", EN to "{selected}/{total} indicator"),
    "analysis.indicators_selected_count.plural" to mapOf(ET to "{selected}/{total} indikaatorit", EN to "{selected}/{total} indicators"),
    "analysis.all_indicators"       to mapOf(ET to "Kõik indikaatorid",  EN to "All indicators"),
    "analysis.select_all"     to mapOf(ET to "Vali kõik",           EN to "Select all"),
    "analysis.deselect_all"   to mapOf(ET to "Eemalda kõik",        EN to "Deselect all"),
    "analysis.sum_total"      to mapOf(ET to "∑ Kokku",             EN to "∑ Total"),
    "analysis.no_data_period" to mapOf(ET to "Valitud perioodil pole andmeid", EN to "No data for the selected period"),
    "analysis.zoom_out"       to mapOf(ET to "Vähenda",             EN to "Zoom out"),
    "analysis.zoom_in"        to mapOf(ET to "Suurenda",            EN to "Zoom in"),
    "analysis.csv_subject"    to mapOf(ET to "Õietolmu andmed",     EN to "Pollen data"),
    "analysis.csv_export"     to mapOf(ET to "Ekspordi CSV",        EN to "Export CSV"),
    "analysis.csv_chooser"    to mapOf(ET to "Ekspordi CSV",        EN to "Export CSV"),
    "analysis.export_setup_title" to mapOf(ET to "Ekspordi arsti jaoks", EN to "Export for doctor"),
    "analysis.export_privacy"  to mapOf(ET to "Fail sisaldab valitud inimeste tervise- ja ravimiandmeid. Salvesta või jaga seda ainult usaldusväärsesse kohta.", EN to "This file contains selected people's health and medication data. Save or share it only to a trusted place."),
    "analysis.export_preview_cd" to mapOf(ET to "Ekspordi eelvaade", EN to "Export preview"),
    "analysis.export_pollen_station" to mapOf(ET to "Õietolmu jaam", EN to "Pollen station"),
    "analysis.export_still_syncing" to mapOf(ET to "Andmed alles sünkroniseeruvad. Eksport on võimalik, kui kõigi valitud inimeste kirjed on kohal.", EN to "Data is still syncing. You can export once every selected person's records have arrived."),
    "analysis.export_place_note" to mapOf(ET to "Iga kirje enda asukoht on failis omaette veerus.", EN to "Each record's own location is in its own column in the file."),
    "analysis.export_groups"   to mapOf(ET to "Andmerühmad",        EN to "Data groups"),
    "analysis.export_filename" to mapOf(ET to "Failinimi",          EN to "Filename"),
    "analysis.export_save"     to mapOf(ET to "Salvesta / laadi alla", EN to "Save / download"),
    "analysis.export_share"    to mapOf(ET to "Jaga",               EN to "Share"),
    "analysis.export_save_cd"  to mapOf(ET to "Salvesta CSV fail seadmesse", EN to "Save CSV file to device"),
    "analysis.export_share_cd" to mapOf(ET to "Jaga CSV faili teise rakendusse", EN to "Share CSV file to another app"),
    "analysis.export_save_success" to mapOf(ET to "CSV salvestatud", EN to "CSV saved"),
    "analysis.export_save_cancelled" to mapOf(ET to "Salvestamine tühistatud", EN to "Save cancelled"),
    "analysis.export_failed" to mapOf(ET to "CSV eksport ebaõnnestus", EN to "CSV export failed"),
    "analysis.export_save_failed" to mapOf(ET to "CSV salvestamine ebaõnnestus", EN to "CSV save failed"),
    "analysis.export_share_started" to mapOf(ET to "Jaga CSV-d", EN to "Sharing CSV"),
    "analysis.export_share_failed" to mapOf(ET to "CSV jagamine ebaõnnestus", EN to "CSV share failed"),
    "analysis.export_show_advanced" to mapOf(ET to "Vali mitu inimest", EN to "Select multiple people"),
    "analysis.export_hide_advanced" to mapOf(ET to "Peida mitme inimese valik", EN to "Hide multi-person selection"),
    "analysis.export_active_person" to mapOf(ET to "aktiivne", EN to "active"),
    "analysis.export_group_pollen" to mapOf(ET to "õietolm", EN to "pollen"),
    "analysis.export_group_health" to mapOf(ET to "sümptomid ja allergeenid", EN to "symptoms and allergens"),
    "analysis.export_group_symptoms" to mapOf(ET to "sümptomid", EN to "symptoms"),
    "analysis.export_group_med_periods" to mapOf(ET to "ravimiperioodid", EN to "medication periods"),
    "analysis.export_group_med_taken" to mapOf(ET to "ravimi võtmise logid", EN to "medication taken logs"),
    "analysis.trends_tab" to mapOf(ET to "Trendid", EN to "Trends"),
    "analysis.table_tab" to mapOf(ET to "Tabel", EN to "Table"),
    "analysis.table.total_cd" to mapOf(ET to "Kokku {total}", EN to "Total {total}"),
    "analysis.table.total_empty_cd" to mapOf(ET to "Kokku: andmed puuduvad", EN to "Total: no data"),
    "analysis.table.species_empty_cd" to mapOf(ET to "{species}: andmed puuduvad", EN to "{species}: no data"),
    "analysis.table.feeling_cd" to mapOf(ET to "{date}, sümptomi tunne {feeling}/5", EN to "{date}, symptom feeling {feeling}/5"),
    "analysis.overlaps_tab" to mapOf(ET to "Kattuvused", EN to "Overlaps"),
    "analysis.pollen_impact" to mapOf(ET to "Sümptomid õietolmu päevadel", EN to "Symptoms on pollen days"),
    "analysis.marked_day_impact" to mapOf(ET to "Päevamärge õietolmu päevadel", EN to "Marked day on pollen days"),
    "analysis.symptom_pollen.no_positive_values" to mapOf(
        ET to "Mõõdetud õietolmuväärtusi (vähemalt 1) pole",
        EN to "No measured pollen values of 1 or more"
    ),
    "analysis.symptom_pollen.accessibility" to mapOf(
        ET to "{symptom}: {pollen}, keskmine mõõdetud väärtus {value} {unit}",
        EN to "{symptom}: {pollen}, average measured value {value} {unit}"
    ),
    "analysis.strong_allergen_hint" to mapOf(
        ET to "Kui sama sagedusega kattuvuste seas on madalama tasemega õietolm eespool, võib see viidata tugevamale allergeenile — juba väike kogus võib sümptomeid põhjustada. See on tõenäosus, mitte kinnitus.",
        EN to "When pollens overlap equally often, the one listed first at a lower level may be a stronger allergen — even a small amount could trigger symptoms. This is a likelihood, not a confirmation."
    ),
    "analysis.dominant_trigger" to mapOf(ET to "Sagedasem kattuvus", EN to "Frequent overlap"),
    "analysis.several_factors" to mapOf(ET to "Mitmed tegurid", EN to "Several factors"),
    "analysis.day_count" to mapOf(ET to "{count}", EN to "{count}"),
    "analysis.none" to mapOf(ET to "Puudub", EN to "None"),
    "analysis.dominant_trigger_format" to mapOf(
        ET to "{label}: {value}",
        EN to "{label}: {value}"
    ),
    "analysis.count_with_breakdown" to mapOf(
        ET to "{total} kord: {medicated} ravimiga, {nonMedicated} ravimita",
        EN to "{total} time: {medicated} with medication, {nonMedicated} without"
    ),
    "analysis.count_with_breakdown.plural" to mapOf(
        ET to "{total} korda: {medicated} ravimiga, {nonMedicated} ravimita",
        EN to "{total} times: {medicated} with medication, {nonMedicated} without"
    ),
    "analysis.exposure_info" to mapOf(
        ET to "{exposed} kord mõõdetud",
        EN to "{exposed} time measured"
    ),
    "analysis.exposure_info.plural" to mapOf(
        ET to "{exposed} korda mõõdetud",
        EN to "{exposed} times measured"
    ),
    "analysis.no_symptoms_logged" to mapOf(
        ET to "Sümptomeid pole märgitud",
        EN to "No symptoms logged"
    ),
    "analysis.no_medication_scheduled" to mapOf(
        ET to "Sel päeval ravimiannust ette nähtud pole",
        EN to "No dose scheduled this day"
    ),
    "analysis.medication_course_no_dose" to mapOf(
        ET to "Ravimikuur käib ({names}), sel päeval annust ette nähtud pole",
        EN to "Medication course running ({names}), no dose scheduled this day"
    ),
    "analysis.no_entry_note" to mapOf(
        ET to "Päevad ilma päevamärke ja sümptomita on arvestatud nähuta päevadena.",
        EN to "Days without a day mark and without a symptom are counted as days without the symptom."
    ),
    "analysis.disclaimer" to mapOf(
        ET to "Tulemused on personaalseks jälgimiseks",
        EN to "Results are for personal tracking"
    ),
    "analysis.symptoms_and_wellbeing" to mapOf(ET to "Sümptomid ja päevamärge", EN to "Symptoms and marked day"),
    "analysis.color_legend.title" to mapOf(ET to "Värvide tähendus", EN to "Meaning of colors"),
    "analysis.color_legend.desc"  to mapOf(
        ET to "Väärtus näitab keskmist kontsentratsiooni märkimise päevadel, mil päevane mõõtmine oli vähemalt 1:",
        EN to "The value is the average concentration on recorded days with a daily measurement of at least 1:"
    ),
    "analysis.symptom_context" to mapOf(
        ET to "Sümptomitega päevi: {days} / {total}",
        EN to "Days with symptoms: {days} / {total}"
    ),
    "analysis.logic_title" to mapOf(
        ET to "Kuidas seoseid leitakse?",
        EN to "How are potential interactions identified?"
    ),
    "analysis.logic_desc" to mapOf(
        ET to "Märgitud sümptomeid on võrreldud õietolmu tasemetega ning esile on toodud kattuvustega päevad. " +
            "Sümptomite all on näidatud õietolmu esinemiskorrad sümptomi märkimise ajal (kattuvus), õietolmu esinemiste arv kokku " +
            "ning esinemiskorrad päevadel, mil ravimikuur nägi ette annuse (💊) ja mil mitte (🧪). " +
            "Kattuvused võivad viidata võimalikele seostele, kuid ei tõenda põhjuslikkust.",
        EN to "Recorded symptoms have been compared with pollen levels, and days where they overlap are highlighted. " +
            "Under symptoms, you can see pollen occurrences at the time of symptom recording (overlap), total pollen occurrences, " +
            "and occurrences on days a medication course scheduled a dose (💊) and on other days (🧪). " +
            "Overlaps may help to identify possible relationships, but they do not confirm causation."
    ),
    "analysis.measured_missing.table" to mapOf(
        ET to "Mõõdetud õietolmuandmeid ei saanud laadida, seepärast on õietolmu lahtrites „–“. See ei tähenda, et õietolmu polnud.",
        EN to "Measured pollen data could not be loaded, so the pollen cells show “–”. This does not mean there was no pollen."
    ),
    "analysis.measured_missing.chart" to mapOf(
        ET to "Mõõdetud õietolmuandmeid ei saanud laadida, seepärast on graafik tühi. See ei tähenda, et õietolmu polnud.",
        EN to "Measured pollen data could not be loaded, so the chart is empty. This does not mean there was no pollen."
    ),
    "analysis.missing_pollen_data" to mapOf(
        ET to "Valitud perioodil puuduvad mõõdetud õietolmu andmed, mistõttu ei saa leida seoseid sümptomite ja õietolmu vahel.",
        EN to "Measured pollen data is missing for the selected period, so associations between symptoms and pollen cannot be identified."
    ),
    "analysis.overlaps.title" to mapOf(
        ET to "Millega sinu päevamärked kattuvad?",
        EN to "What do your marked days overlap with?"
    ),
    "analysis.overlaps.description" to mapOf(
        ET to "Kattuvuste alt näed, milliseid õietolmu liike mõõdeti päevadel, mil märkisid päevamärke või sümptomi. " +
            "Lisa päevikusse päevamärkeid ja sümptomeid, et näha oma kattuvusi.",
        EN to "Under Overlaps, you can see which types of pollen were measured on your marked days and on the days you added a symptom. " +
            "Add marked days and symptoms in the diary to see your overlaps."
    ),
    "analysis.overlaps.no_data_period.title" to mapOf(
        ET to "Perioodil puuduvad andmed",
        EN to "No data in period"
    ),
    "analysis.overlaps.no_data_period.description" to mapOf(
        ET to "Sellel ajavahemikul ei ole sümptomeid ega päevamärkeid lisatud. Vali teine periood või lisa andmeid päevikusse.",
        EN to "No symptoms or marked days have been added for this time interval. Choose another period or add data to the diary."
    ),
    "analysis.overlaps.button.diary" to mapOf(
        ET to "Ava päevik",
        EN to "Open Diary"
    ),
    "analysis.recorded_patterns_timeline" to mapOf(
        ET to "Salvestatud mustrite ajajoon",
        EN to "Recorded Patterns Timeline"
    ),
    "analysis.effectiveness.title" to mapOf(
        ET to "Sümptomite võrdlus ravimipäevadel",
        EN to "Symptom comparison on medication days"
    ),
    "analysis.effectiveness.medication_day" to mapOf(
        ET to "Ravimiga",
        EN to "With medication"
    ),
    "analysis.effectiveness.non_medication_day" to mapOf(
        ET to "Ravimita",
        EN to "Without medication"
    ),
    "analysis.effectiveness.avg_pollen" to mapOf(
        ET to "Keskmine õietolm: {value} {unit}",
        EN to "Average pollen: {value} {unit}"
    ),
    "analysis.effectiveness.progress_format" to mapOf(
        ET to "{cohort}: {total} kokkupuutepäevast {current} päeval märgiti sümptomid",
        EN to "{cohort}: {current} of {total} exposed day had recorded symptoms"
    ),
    "analysis.effectiveness.progress_format.plural" to mapOf(
        ET to "{cohort}: {total} kokkupuutepäevast {current} päeval märgiti sümptomid",
        EN to "{cohort}: {current} of {total} exposed days had recorded symptoms"
    ),
    "analysis.effectiveness.progress_none" to mapOf(
        ET to "{cohort}: {total} kokkupuutepäevast ühelgi päeval ei märgitud sümptomeid",
        EN to "{cohort}: the {total} exposed day had no recorded symptoms"
    ),
    "analysis.effectiveness.progress_none.plural" to mapOf(
        ET to "{cohort}: {total} kokkupuutepäevast ühelgi päeval ei märgitud sümptomeid",
        EN to "{cohort}: none of {total} exposed days had recorded symptoms"
    ),
    "analysis.effectiveness.diff_less" to mapOf(
        ET to "Ravimipäevadel oli {association} {value} protsendipunkti võrra väiksem; seda {monitoring}.",
        EN to "With medication, {association} was {value} percentage point lower; this {monitoring}."
    ),
    "analysis.effectiveness.diff_less.plural" to mapOf(
        ET to "Ravimipäevadel oli {association} {value} protsendipunkti võrra väiksem; seda {monitoring}.",
        EN to "With medication, {association} was {value} percentage points lower; this {monitoring}."
    ),
    "analysis.effectiveness.diff_more" to mapOf(
        ET to "Ravimipäevadel oli {association} {value} protsendipunkti võrra suurem; seda {monitoring}.",
        EN to "With medication, {association} was {value} percentage point higher; this {monitoring}."
    ),
    "analysis.effectiveness.diff_more.plural" to mapOf(
        ET to "Ravimipäevadel oli {association} {value} protsendipunkti võrra suurem; seda {monitoring}.",
        EN to "With medication, {association} was {value} percentage points higher; this {monitoring}."
    ),
    "analysis.effectiveness.diff_same" to mapOf(
        ET to "Ravimipäevadel ja ravimita päevadel oli {association} sama.",
        EN to "With and without medication, {association} was the same."
    ),
    "analysis.effectiveness.detailed_overview" to mapOf(
        ET to "Detailne ülevaade",
        EN to "Detailed overview"
    ),
    "analysis.effectiveness.interpretation.association" to mapOf(
        ET to "märgitud sümptomite kattuvus kokkupuutepäevadel",
        EN to "recorded symptom overlap on pollen-exposure days"
    ),
    "analysis.effectiveness.interpretation.worth_monitoring" to mapOf(
        ET to "võib olla väärt jälgida",
        EN to "may be worth monitoring"
    ),
    "analysis.effectiveness.interpretation.disclaimer" to mapOf(
        ET to "Salvestatud kattuvus ei tõesta põhjuslikku seost ega anna meditsiinilist nõu.",
        EN to "Recorded overlap does not prove causation or provide medical advice."
    ),
    "analysis.effectiveness.diff_format" to mapOf(
        ET to "{direction}: {sign}{value} pp",
        EN to "{direction}: {sign}{value} pp"
    ),
    "analysis.effectiveness.diff_direction" to mapOf(
        ET to "Ravimiga miinus ravimita",
        EN to "With medication minus without medication"
    ),
    "analysis.effectiveness.diff_accessibility" to mapOf(
        ET to "{direction}: {amount} protsendipunkt",
        EN to "{direction}: {amount} percentage point"
    ),
    "analysis.effectiveness.diff_accessibility.plural" to mapOf(
        ET to "{direction}: {amount} protsendipunkti",
        EN to "{direction}: {amount} percentage points"
    ),
    "analysis.effectiveness.sign.positive" to mapOf(
        ET to "positiivne {value}",
        EN to "positive {value}"
    ),
    "analysis.effectiveness.sign.negative" to mapOf(
        ET to "negatiivne {value}",
        EN to "negative {value}"
    ),
    "analysis.effectiveness.sign.zero" to mapOf(
        ET to "null",
        EN to "zero"
    ),
    "analysis.effectiveness.unknown_recorded_symptom" to mapOf(
        ET to "Märgitud sümptom",
        EN to "Recorded symptom"
    ),
    "analysis.effectiveness.no_exposure" to mapOf(
        ET to "{cohort}: mõõdetud kokkupuutepäevi pole",
        EN to "{cohort}: no measured exposure days"
    ),
    "analysis.effectiveness.not_ready.title" to mapOf(
        ET to "Võrdlus pole valmis",
        EN to "Comparison not ready"
    ),
    "analysis.effectiveness.not_ready.body" to mapOf(
        ET to "Vali pikem ajavahemik või lisa andmeid, et näha seoseid ravimite ja sümptomite vahel.",
        EN to "Select a longer period or add more data to see associations between medication and symptoms."
    ),
    "analysis.effectiveness.action.clear" to mapOf(
        ET to "Tühista valik",
        EN to "Clear selection"
    ),
    "analysis.effectiveness.selection.selected" to mapOf(
        ET to "valitud",
        EN to "selected"
    ),
    "analysis.effectiveness.selection.not_selected" to mapOf(
        ET to "valimata",
        EN to "not selected"
    ),
    "analysis.effectiveness.evidence.symptom_overlap" to mapOf(
        ET to "sümptomitega kokkupuude",
        EN to "symptom overlap"
    ),
    "analysis.effectiveness.evidence.exposure_only" to mapOf(
        ET to "kokkupuude ilma sümptomiteta",
        EN to "exposure without symptoms"
    ),
    "analysis.effectiveness.selected_pollen" to mapOf(
        ET to "Valitud õietolmu tõend",
        EN to "Selected pollen evidence"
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
