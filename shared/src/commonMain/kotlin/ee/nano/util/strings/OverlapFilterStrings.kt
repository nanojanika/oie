package ee.nano.util.strings

import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET

internal val OverlapFilterStrings = mapOf(
    "overlaps.filter.active" to mapOf(
        ET to "Filtreeritud: {choices}",
        EN to "Filtered: {choices}"
    ),
    "overlaps.filter.clear" to mapOf(
        ET to "Tühjenda filtrid",
        EN to "Clear filters"
    ),
    "overlaps.filter.cleared" to mapOf(
        ET to "Filtrid tühjendatud",
        EN to "Filters cleared"
    ),
    "overlaps.filter.symptom_count" to mapOf(
        ET to "{count} sümptomit",
        EN to "{count} symptoms"
    ),
    "overlaps.filter.indicator_count" to mapOf(
        ET to "{count} indikaatorit",
        EN to "{count} indicators"
    ),
    "overlaps.filter.no_indicators" to mapOf(
        ET to "indikaatoreid pole valitud",
        EN to "no indicators chosen"
    ),
    "overlaps.filter.chosen_medicines" to mapOf(
        ET to "Valitud ravimid",
        EN to "Chosen medications"
    ),
    "overlaps.filter.gap.symptom" to mapOf(
        ET to "{names}: sel perioodil pole märgitud.",
        EN to "{names}: not recorded in this period."
    ),
    "overlaps.filter.gap.medicine" to mapOf(
        ET to "{names}: sel perioodil annuseid pole.",
        EN to "{names}: no doses scheduled in this period."
    ),
    "overlaps.filter.gap.indicator" to mapOf(
        ET to "{names}: sel perioodil mõõdetud päevi pole.",
        EN to "{names}: no measured days in this period."
    ),
    "overlaps.filter.gap.no_indicator_chosen" to mapOf(
        ET to "Ühtegi indikaatorit pole valitud.",
        EN to "No indicators are chosen."
    ),
    "overlaps.filter.show_every_symptom" to mapOf(
        ET to "Näita kõiki sümptomeid",
        EN to "Show all symptoms"
    ),
    "overlaps.filter.show_every_medicine" to mapOf(
        ET to "Näita kõiki ravimeid",
        EN to "Show all medications"
    ),
    "overlaps.filter.show_every_indicator" to mapOf(
        ET to "Näita kõiki indikaatoreid",
        EN to "Show all indicators"
    ),
    "analysis.other_medicine_count" to mapOf(
        ET to "muu ravim {count}",
        EN to "other medication {count}"
    ),
    "analysis.no_chosen_symptoms_logged" to mapOf(
        ET to "Valitud sümptomeid pole märgitud",
        EN to "Chosen symptoms not logged"
    ),
    "analysis.symptom_context_chosen" to mapOf(
        ET to "Valitud sümptomitega päevi: {days} / {total}",
        EN to "Days with the chosen symptoms: {days} / {total}"
    ),
    "analysis.effectiveness.medication_day_meaning" to mapOf(
        ET to "Ravimipäev on päev, mil ravimikuur nägi ette annuse, mitte märgitud võtmine.",
        EN to "A medication day is a day a course scheduled a dose, not a dose marked as taken."
    ),
    "analysis.effectiveness.progress_format_chosen" to mapOf(
        ET to "{cohort}: {total} kokkupuutepäevast {current} päeval märgiti valitud sümptom",
        EN to "{cohort}: {current} of {total} exposed day had a chosen symptom"
    ),
    "analysis.effectiveness.progress_format_chosen.plural" to mapOf(
        ET to "{cohort}: {total} kokkupuutepäevast {current} päeval märgiti valitud sümptom",
        EN to "{cohort}: {current} of {total} exposed days had a chosen symptom"
    ),
    "analysis.effectiveness.progress_none_chosen" to mapOf(
        ET to "{cohort}: {total} kokkupuutepäevast ühelgi päeval ei märgitud valitud sümptomit",
        EN to "{cohort}: the {total} exposed day had no chosen symptom"
    ),
    "analysis.effectiveness.progress_none_chosen.plural" to mapOf(
        ET to "{cohort}: {total} kokkupuutepäevast ühelgi päeval ei märgitud valitud sümptomit",
        EN to "{cohort}: none of {total} exposed days had a chosen symptom"
    ),
    "analysis.effectiveness.left_out" to mapOf(
        ET to "Välja jäetud: {count} päev, mil oli ette nähtud ainult teine ravim",
        EN to "Left out: {count} day with only another medication scheduled"
    ),
    "analysis.effectiveness.left_out.plural" to mapOf(
        ET to "Välja jäetud: {count} päeva, mil oli ette nähtud ainult teine ravim",
        EN to "Left out: {count} days with only another medication scheduled"
    ),
    "analysis.effectiveness.also_other" to mapOf(
        ET to "{count} ravimipäeval oli ette nähtud ka teine ravim",
        EN to "On {count} medication day another medication was scheduled too"
    ),
    "analysis.effectiveness.also_other.plural" to mapOf(
        ET to "{count} ravimipäeval oli ette nähtud ka teine ravim",
        EN to "On {count} medication days another medication was scheduled too"
    ),
    "analysis.day_compared.with" to mapOf(
        ET to "Võrdluses: ravimiga",
        EN to "In the comparison: with medication"
    ),
    "analysis.day_compared.without" to mapOf(
        ET to "Võrdluses: ravimita",
        EN to "In the comparison: without medication"
    ),
    "analysis.day_compared.left_out" to mapOf(
        ET to "Võrdlusest väljas: teine ravim",
        EN to "Left out of the comparison: another medication"
    ),
    "timeline.pollen.none_chosen" to mapOf(
        ET to "valitud õietolmu ei ole",
        EN to "none of the chosen pollen"
    ),
    "timeline.symptoms.recorded_chosen" to mapOf(
        ET to "Valitud sümptom märgitud",
        EN to "Chosen symptom recorded"
    ),
    "timeline.symptoms.none_chosen" to mapOf(
        ET to "Valitud sümptomit pole",
        EN to "No chosen symptom recorded"
    ),
    "timeline.medication.other_only" to mapOf(
        ET to "Ette nähtud ainult teine ravim",
        EN to "Only another medication scheduled"
    ),
    "timeline.legend.other_medicine" to mapOf(
        ET to "Ette nähtud ainult teine ravim: päev jääb ravimivõrdlusest välja.",
        EN to "Only another medication scheduled: the day is left out of the medication comparison."
    )
)
