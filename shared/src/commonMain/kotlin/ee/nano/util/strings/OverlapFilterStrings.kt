package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val OverlapFilterStrings = mapOf(
    "overlaps.filter.active" to mapOf(
        AppLanguage.ET to "Filtreeritud: {choices}",
        AppLanguage.EN to "Filtered: {choices}"
    ),
    "overlaps.filter.clear" to mapOf(
        AppLanguage.ET to "Tühjenda filtrid",
        AppLanguage.EN to "Clear filters"
    ),
    "overlaps.filter.cleared" to mapOf(
        AppLanguage.ET to "Filtrid tühjendatud",
        AppLanguage.EN to "Filters cleared"
    ),
    "overlaps.filter.symptom_count" to mapOf(
        AppLanguage.ET to "{count} sümptomit",
        AppLanguage.EN to "{count} symptoms"
    ),
    "overlaps.filter.indicator_count" to mapOf(
        AppLanguage.ET to "{count} indikaatorit",
        AppLanguage.EN to "{count} indicators"
    ),
    "overlaps.filter.no_indicators" to mapOf(
        AppLanguage.ET to "indikaatoreid pole valitud",
        AppLanguage.EN to "no indicators chosen"
    ),
    "overlaps.filter.chosen_medicines" to mapOf(
        AppLanguage.ET to "Valitud ravimid",
        AppLanguage.EN to "Chosen medications"
    ),
    "overlaps.filter.gap.symptom" to mapOf(
        AppLanguage.ET to "{names}: sel perioodil pole märgitud.",
        AppLanguage.EN to "{names}: not recorded in this period."
    ),
    "overlaps.filter.gap.medicine" to mapOf(
        AppLanguage.ET to "{names}: sel perioodil annuseid pole.",
        AppLanguage.EN to "{names}: no doses scheduled in this period."
    ),
    "overlaps.filter.gap.indicator" to mapOf(
        AppLanguage.ET to "{names}: sel perioodil mõõdetud päevi pole.",
        AppLanguage.EN to "{names}: no measured days in this period."
    ),
    "overlaps.filter.gap.no_indicator_chosen" to mapOf(
        AppLanguage.ET to "Ühtegi indikaatorit pole valitud.",
        AppLanguage.EN to "No indicators are chosen."
    ),
    "overlaps.filter.show_every_symptom" to mapOf(
        AppLanguage.ET to "Näita kõiki sümptomeid",
        AppLanguage.EN to "Show all symptoms"
    ),
    "overlaps.filter.show_every_medicine" to mapOf(
        AppLanguage.ET to "Näita kõiki ravimeid",
        AppLanguage.EN to "Show all medications"
    ),
    "overlaps.filter.show_every_indicator" to mapOf(
        AppLanguage.ET to "Näita kõiki indikaatoreid",
        AppLanguage.EN to "Show all indicators"
    ),
    "analysis.other_medicine_count" to mapOf(
        AppLanguage.ET to "muu ravim {count}",
        AppLanguage.EN to "other medication {count}"
    ),
    "analysis.no_chosen_symptoms_logged" to mapOf(
        AppLanguage.ET to "Valitud sümptomeid pole märgitud",
        AppLanguage.EN to "Chosen symptoms not logged"
    ),
    "analysis.symptom_context_chosen" to mapOf(
        AppLanguage.ET to "Valitud sümptomitega päevi: {days} / {total}",
        AppLanguage.EN to "Days with the chosen symptoms: {days} / {total}"
    ),
    "analysis.effectiveness.medication_day_meaning" to mapOf(
        AppLanguage.ET to "Ravimipäev on päev, mil ravimikuur nägi ette annuse, mitte märgitud võtmine.",
        AppLanguage.EN to "A medication day is a day a course scheduled a dose, not a dose marked as taken."
    ),
    "analysis.effectiveness.progress_format_chosen" to mapOf(
        AppLanguage.ET to "{cohort}: {total} kokkupuutepäevast {current} päeval märgiti valitud sümptom",
        AppLanguage.EN to "{cohort}: {current} of {total} exposed day had a chosen symptom"
    ),
    "analysis.effectiveness.progress_format_chosen.plural" to mapOf(
        AppLanguage.ET to "{cohort}: {total} kokkupuutepäevast {current} päeval märgiti valitud sümptom",
        AppLanguage.EN to "{cohort}: {current} of {total} exposed days had a chosen symptom"
    ),
    "analysis.effectiveness.progress_none_chosen" to mapOf(
        AppLanguage.ET to "{cohort}: {total} kokkupuutepäevast ühelgi päeval ei märgitud valitud sümptomit",
        AppLanguage.EN to "{cohort}: the {total} exposed day had no chosen symptom"
    ),
    "analysis.effectiveness.progress_none_chosen.plural" to mapOf(
        AppLanguage.ET to "{cohort}: {total} kokkupuutepäevast ühelgi päeval ei märgitud valitud sümptomit",
        AppLanguage.EN to "{cohort}: none of {total} exposed days had a chosen symptom"
    ),
    "analysis.effectiveness.left_out" to mapOf(
        AppLanguage.ET to "Välja jäetud: {count} päev, mil oli ette nähtud ainult teine ravim",
        AppLanguage.EN to "Left out: {count} day with only another medication scheduled"
    ),
    "analysis.effectiveness.left_out.plural" to mapOf(
        AppLanguage.ET to "Välja jäetud: {count} päeva, mil oli ette nähtud ainult teine ravim",
        AppLanguage.EN to "Left out: {count} days with only another medication scheduled"
    ),
    "analysis.effectiveness.also_other" to mapOf(
        AppLanguage.ET to "{count} ravimipäeval oli ette nähtud ka teine ravim",
        AppLanguage.EN to "On {count} medication day another medication was scheduled too"
    ),
    "analysis.effectiveness.also_other.plural" to mapOf(
        AppLanguage.ET to "{count} ravimipäeval oli ette nähtud ka teine ravim",
        AppLanguage.EN to "On {count} medication days another medication was scheduled too"
    ),
    "analysis.day_compared.with" to mapOf(
        AppLanguage.ET to "Võrdluses: ravimiga",
        AppLanguage.EN to "In the comparison: with medication"
    ),
    "analysis.day_compared.without" to mapOf(
        AppLanguage.ET to "Võrdluses: ravimita",
        AppLanguage.EN to "In the comparison: without medication"
    ),
    "analysis.day_compared.left_out" to mapOf(
        AppLanguage.ET to "Võrdlusest väljas: teine ravim",
        AppLanguage.EN to "Left out of the comparison: another medication"
    ),
    "timeline.pollen.none_chosen" to mapOf(
        AppLanguage.ET to "valitud õietolmu ei ole",
        AppLanguage.EN to "none of the chosen pollen"
    ),
    "timeline.symptoms.recorded_chosen" to mapOf(
        AppLanguage.ET to "Valitud sümptom märgitud",
        AppLanguage.EN to "Chosen symptom recorded"
    ),
    "timeline.symptoms.none_chosen" to mapOf(
        AppLanguage.ET to "Valitud sümptomit pole",
        AppLanguage.EN to "No chosen symptom recorded"
    ),
    "timeline.medication.other_only" to mapOf(
        AppLanguage.ET to "Ette nähtud ainult teine ravim",
        AppLanguage.EN to "Only another medication scheduled"
    ),
    "timeline.legend.other_medicine" to mapOf(
        AppLanguage.ET to "Ette nähtud ainult teine ravim: päev jääb ravimivõrdlusest välja.",
        AppLanguage.EN to "Only another medication scheduled: the day is left out of the medication comparison."
    )
)
