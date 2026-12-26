package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val CommonStrings = mapOf(
    "loading"       to mapOf(AppLanguage.ET to "Laen andmeid…",                  AppLanguage.EN to "Loading data…"),
    "error.title"   to mapOf(AppLanguage.ET to "Andmete laadimine ebaõnnestus",  AppLanguage.EN to "Failed to load data"),
    "error.offline" to mapOf(
        AppLanguage.ET to "Ühendus puudub või on liiga aeglane. Kontrolli internetiühendust ja proovi uuesti.",
        AppLanguage.EN to "No connection, or it is too slow. Check your internet connection and try again."
    ),
    "error.server" to mapOf(
        AppLanguage.ET to "Andmeid ei saanud teenusest kätte või rakendus ei suutnud neid lugeda. Proovi hiljem uuesti.",
        AppLanguage.EN to "The data could not be fetched from the service or read by the app. Try again later."
    ),
    "error.retry"   to mapOf(AppLanguage.ET to "Proovi uuesti",                  AppLanguage.EN to "Try again"),
    "error.troubleshoot" to mapOf(
        AppLanguage.ET to "Kontrolli internetiühendust ja proovi uuesti. Prognoosi andmed laaditakse Open-Meteo teenusest.",
        AppLanguage.EN to "Check your internet connection and try again. Forecast data loads from the Open-Meteo service."
    ),
    "season.measured" to mapOf(AppLanguage.ET to "Mõõdetud: ",         AppLanguage.EN to "Measured: "),
    "season.unit"     to mapOf(AppLanguage.ET to "tk/m³",              AppLanguage.EN to "particles/m³"),
    "stats.avg"      to mapOf(AppLanguage.ET to "Keskmine",  AppLanguage.EN to "Avg"),
    "stats.peak"     to mapOf(AppLanguage.ET to "Haripunkt", AppLanguage.EN to "Peak"),
    "chart.symptom_day"   to mapOf(AppLanguage.ET to "Sümptomipäev", AppLanguage.EN to "Symptom day"),
    "chart.feeling_scale" to mapOf(
        AppLanguage.ET to "Sinu sümptomi tunne (1 – kerge, 5 – väga tugev)",
        AppLanguage.EN to "Your symptom feeling (1 – mild, 5 – very strong)"
    ),
    "legend.trend.up"    to mapOf(AppLanguage.ET to "Tõusev", AppLanguage.EN to "Rising"),
    "legend.trend.down"  to mapOf(AppLanguage.ET to "Langev", AppLanguage.EN to "Falling"),
    "legend.trend.stable" to mapOf(AppLanguage.ET to "Stabiilne", AppLanguage.EN to "Stable"),
    "legend.forecast.title" to mapOf(AppLanguage.ET to "Prognoosi legend", AppLanguage.EN to "Forecast legend"),
    "legend.pollen.title" to mapOf(AppLanguage.ET to "Õietolmu legend", AppLanguage.EN to "Pollen legend"),
    "severity.thresholds.title" to mapOf(
        AppLanguage.ET to "Tasemete piirid liigiti",
        AppLanguage.EN to "Level thresholds by species"
    ),
    "severity.thresholds.intro" to mapOf(
        AppLanguage.ET to "Igal liigil on oma skaala, seega sama arv võib ühe liigi puhul olla madal ja teise puhul kõrge.",
        AppLanguage.EN to "Each species has its own scale, so the same number can be low for one species and high for another."
    ),
    "severity.thresholds.unit_note" to mapOf(
        AppLanguage.ET to "Kõik väärtused ühikus {unit} — õietolmuteradena, Alternaria puhul eostena.",
        AppLanguage.EN to "All values in {unit} — pollen grains, or spores for Alternaria."
    ),
    "severity.thresholds.col_species" to mapOf(AppLanguage.ET to "Liik", AppLanguage.EN to "Species"),
    "severity.thresholds.row_total" to mapOf(AppLanguage.ET to "Kokku / muu", AppLanguage.EN to "Total / other"),
    "severity.day_total_cd" to mapOf(AppLanguage.ET to "Kokku {total}, {level}", AppLanguage.EN to "Total {total}, {level}"),
    "severity.species_chip_cd" to mapOf(AppLanguage.ET to "{species} {value}, {level}", AppLanguage.EN to "{species} {value}, {level}"),
    "severity.under_cd" to mapOf(AppLanguage.ET to "alla {value}", AppLanguage.EN to "under {value}"),
    "severity.thresholds.total_note" to mapOf(
        AppLanguage.ET to "Σ on päeva kõigi liikide summa. See ja tundmatu liik värvitakse rea „Kokku / muu” skaala järgi.",
        AppLanguage.EN to "Σ is the day's total of all species. It and any unknown species are coloured on the “Total / other” scale."
    ),
    "severity.thresholds.source" to mapOf(
        AppLanguage.ET to "Allikas: Eesti aerobioloogilise seire aruanne (ohuseire.ee).",
        AppLanguage.EN to "Source: Estonian Aerobiological Monitoring Report (ohuseire.ee)."
    ),
    "severity.thresholds.info_cd" to mapOf(
        AppLanguage.ET to "Vaata liigipõhiseid tasemete piire",
        AppLanguage.EN to "View per-species level thresholds"
    ),
    "reminder.days"     to mapOf(AppLanguage.ET to "Intervalliga",     AppLanguage.EN to "Interval"),
    "reminder.weekly"   to mapOf(AppLanguage.ET to "Iga nädal",        AppLanguage.EN to "Weekly"),
    "reminder.monthly"  to mapOf(AppLanguage.ET to "Iga kuu",          AppLanguage.EN to "Monthly"),
    "reminder.weekdays" to mapOf(AppLanguage.ET to "Valitud päevadel", AppLanguage.EN to "Specific days"),
    "med.status.completed" to mapOf(AppLanguage.ET to "Lõpetatud",   AppLanguage.EN to "Completed"),
    "med.status.active"    to mapOf(AppLanguage.ET to "Aktiivne",    AppLanguage.EN to "Active"),
    "med.status.planned"   to mapOf(AppLanguage.ET to "Planeeritud", AppLanguage.EN to "Planned"),
    "csv.date_header"        to mapOf(AppLanguage.ET to "Kuupäev",    AppLanguage.EN to "Date"),
    "csv.symptom_header"     to mapOf(AppLanguage.ET to "Sümptom",    AppLanguage.EN to "Symptom"),
    "csv.medication_header"  to mapOf(AppLanguage.ET to "Ravim",      AppLanguage.EN to "Medication"),
    "csv.medication_periods_header" to mapOf(AppLanguage.ET to "Ravimiperioodid", AppLanguage.EN to "Medication periods"),
    "csv.medication_taken_header" to mapOf(AppLanguage.ET to "Ravim võetud", AppLanguage.EN to "Medication taken"),
    "csv.marked_day_header"  to mapOf(AppLanguage.ET to "Päevamärge", AppLanguage.EN to "Marked day"),
    "csv.marked_day_note_header" to mapOf(AppLanguage.ET to "Päevamärke märkus", AppLanguage.EN to "Marked-day note"),
    "csv.allergens_header"   to mapOf(AppLanguage.ET to "Allergeenid", AppLanguage.EN to "Allergens"),
    "csv.quick_marks_header" to mapOf(AppLanguage.ET to "Kiirmärgised", AppLanguage.EN to "Quick marks"),
    "csv.symptoms_detail_header" to mapOf(AppLanguage.ET to "Sümptomid", AppLanguage.EN to "Symptoms"),
    "csv.station_header"     to mapOf(AppLanguage.ET to "Jaam",       AppLanguage.EN to "Station"),
    "csv.location_header"    to mapOf(AppLanguage.ET to "Asukoht",    AppLanguage.EN to "Location"),
    "csv.ongoing"            to mapOf(AppLanguage.ET to "kestev",     AppLanguage.EN to "ongoing"),
    "csv.yes"                to mapOf(AppLanguage.ET to "Jah",        AppLanguage.EN to "Yes"),
    "csv.no"                 to mapOf(AppLanguage.ET to "Ei",         AppLanguage.EN to "No"),
    "action.ok"           to mapOf(AppLanguage.ET to "OK",                     AppLanguage.EN to "OK"),
    "action.cancel"       to mapOf(AppLanguage.ET to "Tühista",                AppLanguage.EN to "Cancel"),
    "action.save"         to mapOf(AppLanguage.ET to "Salvesta",               AppLanguage.EN to "Save"),
    "action.delete"       to mapOf(AppLanguage.ET to "Kustuta",                AppLanguage.EN to "Delete"),
    "action.edit"         to mapOf(AppLanguage.ET to "Muuda",                  AppLanguage.EN to "Edit"),
    "action.add"          to mapOf(AppLanguage.ET to "Lisa",                   AppLanguage.EN to "Add"),
    "action.close"        to mapOf(AppLanguage.ET to "Sulge",                  AppLanguage.EN to "Close"),
    "action.remove"       to mapOf(AppLanguage.ET to "Eemalda",                AppLanguage.EN to "Remove"),
    "action.change_language" to mapOf(AppLanguage.ET to "Muuda keelt", AppLanguage.EN to "Change language"),
    "datepicker.cancel"        to mapOf(AppLanguage.ET to "Tühista",          AppLanguage.EN to "Cancel"),
    "datepicker.ok"            to mapOf(AppLanguage.ET to "OK",               AppLanguage.EN to "OK"),
    "datepicker.selected_date" to mapOf(AppLanguage.ET to "Valitud kuupäev",  AppLanguage.EN to "Selected date"),
    "datepicker.enter_date"    to mapOf(AppLanguage.ET to "Sisestatud kuupäev", AppLanguage.EN to "Entered date"),
    "datepicker.no_such_date"  to mapOf(AppLanguage.ET to "Sellist kuupäeva pole", AppLanguage.EN to "No such date"),
    "datepicker.switch_to_input" to mapOf(AppLanguage.ET to "Lülitu tekstisisestusrežiimile", AppLanguage.EN to "Switch to text input mode"),
    "context.person" to mapOf(AppLanguage.ET to "Isik", AppLanguage.EN to "Person"),
    "context.period" to mapOf(AppLanguage.ET to "Periood", AppLanguage.EN to "Period"),
    "context.no_period" to mapOf(AppLanguage.ET to "valimata", AppLanguage.EN to "not selected"),
    "context.place" to mapOf(AppLanguage.ET to "Asukoht", AppLanguage.EN to "Place"),
    "context.place_info" to mapOf(
        AppLanguage.ET to "Valitud asukoht määrab, millise linna õietolmu väärtusi näidatakse ja millise linnaga uued kirjed salvestatakse. Selle muutmine ei peida ühtegi kirjet.",
        AppLanguage.EN to "The selected location sets which city's pollen values are shown and which city new records are saved with. Changing it never hides a record."
    ),
    "context.summary_cd" to mapOf(AppLanguage.ET to "Valitud kontekst", AppLanguage.EN to "Selected context"),
    "context.open_options" to mapOf(AppLanguage.ET to "Ava valikud", AppLanguage.EN to "Open options"),
    "context.close_options" to mapOf(AppLanguage.ET to "Sulge valikud", AppLanguage.EN to "Close options"),
    "context.menu_open" to mapOf(AppLanguage.ET to "menüü, avatud", AppLanguage.EN to "menu, open"),
    "context.menu_closed" to mapOf(AppLanguage.ET to "menüü, suletud", AppLanguage.EN to "menu, closed"),
    "context.person.guest" to mapOf(AppLanguage.ET to "Külaline", AppLanguage.EN to "Guest"),
    "sync.write_rejected" to mapOf(
        AppLanguage.ET to "Muudatust ei salvestatud: server keeldus sellest (puudub õigus).",
        AppLanguage.EN to "The change was not saved: the server rejected it (no permission)."
    ),
    "a11y.expanded"  to mapOf(AppLanguage.ET to "laiendatud", AppLanguage.EN to "expanded"),
    "a11y.collapsed" to mapOf(AppLanguage.ET to "ahendatud",  AppLanguage.EN to "collapsed"),
    "a11y.switch_on"  to mapOf(AppLanguage.ET to "sees",      AppLanguage.EN to "on"),
    "a11y.switch_off" to mapOf(AppLanguage.ET to "väljas",    AppLanguage.EN to "off"),
    "chart.a11y.sparkline" to mapOf(
        AppLanguage.ET to "Õietolmu graafik, {days} päev: vähim {min}, suurim {max}, viimane {last} {unit}",
        AppLanguage.EN to "Pollen chart, {days} day: lowest {min}, highest {max}, latest {last} {unit}"
    ),
    "chart.a11y.sparkline.plural" to mapOf(
        AppLanguage.ET to "Õietolmu graafik, {days} päeva: vähim {min}, suurim {max}, viimane {last} {unit}",
        AppLanguage.EN to "Pollen chart, {days} days: lowest {min}, highest {max}, latest {last} {unit}"
    ),
    "chart.a11y.marked_days" to mapOf(AppLanguage.ET to "märgitud päevi: {count}", AppLanguage.EN to "marked days: {count}"),
    "chart.a11y.analysis"    to mapOf(AppLanguage.ET to "Õietolmu graafik {start} – {end}", AppLanguage.EN to "Pollen chart {start} – {end}"),
    "chart.a11y.y_axis"      to mapOf(
        AppLanguage.ET to "Püsttelg: õietolmu kontsentratsioon, {unit}",
        AppLanguage.EN to "Vertical axis: pollen concentration, {unit}"
    ),
    "chart.a11y.series"      to mapOf(AppLanguage.ET to "{label}: suurim {max} ({date})", AppLanguage.EN to "{label}: highest {max} ({date})"),
    "chart.a11y.feeling_max" to mapOf(AppLanguage.ET to "suurim sümptomi tunne {value}/5", AppLanguage.EN to "highest symptom feeling {value}/5"),
    "chart.a11y.symptom_days" to mapOf(AppLanguage.ET to "sümptomiga päevi: {count}", AppLanguage.EN to "symptom days: {count}"),
    "chart.a11y.medications"  to mapOf(AppLanguage.ET to "ravimid: {names}",          AppLanguage.EN to "medications: {names}"),
    "app.db_opening" to mapOf(AppLanguage.ET to "Päevikut avatakse", AppLanguage.EN to "Opening the diary")
)
