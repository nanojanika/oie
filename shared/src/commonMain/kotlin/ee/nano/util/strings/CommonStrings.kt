package ee.nano.util.strings

import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET

internal val CommonStrings = mapOf(
    "loading"       to mapOf(ET to "Laen andmeid…",                  EN to "Loading data…"),
    "error.title"   to mapOf(ET to "Andmete laadimine ebaõnnestus",  EN to "Failed to load data"),
    "error.offline" to mapOf(
        ET to "Ühendus puudub või on liiga aeglane. Kontrolli internetiühendust ja proovi uuesti.",
        EN to "No connection, or it is too slow. Check your internet connection and try again."
    ),
    "error.server" to mapOf(
        ET to "Andmeid ei saanud teenusest kätte või rakendus ei suutnud neid lugeda. Proovi hiljem uuesti.",
        EN to "The data could not be fetched from the service or read by the app. Try again later."
    ),
    "error.retry"   to mapOf(ET to "Proovi uuesti",                  EN to "Try again"),
    "error.troubleshoot" to mapOf(
        ET to "Kontrolli internetiühendust ja proovi uuesti. Prognoosi andmed laaditakse Open-Meteo teenusest.",
        EN to "Check your internet connection and try again. Forecast data loads from the Open-Meteo service."
    ),
    "season.measured" to mapOf(ET to "Mõõdetud: ",         EN to "Measured: "),
    "season.unit"     to mapOf(ET to "tk/m³",              EN to "particles/m³"),
    "stats.avg"      to mapOf(ET to "Keskmine",  EN to "Avg"),
    "stats.peak"     to mapOf(ET to "Haripunkt", EN to "Peak"),
    "chart.symptom_day"   to mapOf(ET to "Sümptomipäev", EN to "Symptom day"),
    "chart.feeling_scale" to mapOf(
        ET to "Sinu sümptomi tunne (1 – kerge, 5 – väga tugev)",
        EN to "Your symptom feeling (1 – mild, 5 – very strong)"
    ),
    "legend.trend.up"    to mapOf(ET to "Tõusev", EN to "Rising"),
    "legend.trend.down"  to mapOf(ET to "Langev", EN to "Falling"),
    "legend.trend.stable" to mapOf(ET to "Stabiilne", EN to "Stable"),
    "legend.forecast.title" to mapOf(ET to "Prognoosi legend", EN to "Forecast legend"),
    "legend.pollen.title" to mapOf(ET to "Õietolmu legend", EN to "Pollen legend"),
    "severity.thresholds.title" to mapOf(
        ET to "Tasemete piirid liigiti",
        EN to "Level thresholds by species"
    ),
    "severity.thresholds.intro" to mapOf(
        ET to "Igal liigil on oma skaala, seega sama arv võib ühe liigi puhul olla madal ja teise puhul kõrge.",
        EN to "Each species has its own scale, so the same number can be low for one species and high for another."
    ),
    "severity.thresholds.unit_note" to mapOf(
        ET to "Kõik väärtused ühikus {unit} — õietolmuteradena, Alternaria puhul eostena.",
        EN to "All values in {unit} — pollen grains, or spores for Alternaria."
    ),
    "severity.thresholds.col_species" to mapOf(ET to "Liik", EN to "Species"),
    "severity.thresholds.row_total" to mapOf(ET to "Kokku / muu", EN to "Total / other"),
    "severity.day_total_cd" to mapOf(ET to "Kokku {total}, {level}", EN to "Total {total}, {level}"),
    "severity.species_chip_cd" to mapOf(ET to "{species} {value}, {level}", EN to "{species} {value}, {level}"),
    "severity.under_cd" to mapOf(ET to "alla {value}", EN to "under {value}"),
    "severity.thresholds.total_note" to mapOf(
        ET to "Σ on päeva kõigi liikide summa. See ja tundmatu liik värvitakse rea „Kokku / muu” skaala järgi.",
        EN to "Σ is the day's total of all species. It and any unknown species are coloured on the “Total / other” scale."
    ),
    "severity.thresholds.source" to mapOf(
        ET to "Allikas: Eesti aerobioloogilise seire aruanne (ohuseire.ee).",
        EN to "Source: Estonian Aerobiological Monitoring Report (ohuseire.ee)."
    ),
    "severity.thresholds.info_cd" to mapOf(
        ET to "Vaata liigipõhiseid tasemete piire",
        EN to "View per-species level thresholds"
    ),
    "reminder.days"     to mapOf(ET to "Intervalliga",     EN to "Interval"),
    "reminder.weekly"   to mapOf(ET to "Iga nädal",        EN to "Weekly"),
    "reminder.monthly"  to mapOf(ET to "Iga kuu",          EN to "Monthly"),
    "reminder.weekdays" to mapOf(ET to "Valitud päevadel", EN to "Specific days"),
    "med.status.completed" to mapOf(ET to "Lõpetatud",   EN to "Completed"),
    "med.status.active"    to mapOf(ET to "Aktiivne",    EN to "Active"),
    "med.status.planned"   to mapOf(ET to "Planeeritud", EN to "Planned"),
    "csv.date_header"        to mapOf(ET to "Kuupäev",    EN to "Date"),
    "csv.symptom_header"     to mapOf(ET to "Sümptom",    EN to "Symptom"),
    "csv.medication_header"  to mapOf(ET to "Ravim",      EN to "Medication"),
    "csv.medication_periods_header" to mapOf(ET to "Ravimiperioodid", EN to "Medication periods"),
    "csv.medication_taken_header" to mapOf(ET to "Ravim võetud", EN to "Medication taken"),
    "csv.marked_day_header"  to mapOf(ET to "Päevamärge", EN to "Marked day"),
    "csv.marked_day_note_header" to mapOf(ET to "Päevamärke märkus", EN to "Marked-day note"),
    "csv.allergens_header"   to mapOf(ET to "Allergeenid", EN to "Allergens"),
    "csv.quick_marks_header" to mapOf(ET to "Kiirmärgised", EN to "Quick marks"),
    "csv.symptoms_detail_header" to mapOf(ET to "Sümptomid", EN to "Symptoms"),
    "csv.station_header"     to mapOf(ET to "Jaam",       EN to "Station"),
    "csv.location_header"    to mapOf(ET to "Asukoht",    EN to "Location"),
    "csv.ongoing"            to mapOf(ET to "kestev",     EN to "ongoing"),
    "csv.yes"                to mapOf(ET to "Jah",        EN to "Yes"),
    "csv.no"                 to mapOf(ET to "Ei",         EN to "No"),
    "action.ok"           to mapOf(ET to "OK",                     EN to "OK"),
    "action.cancel"       to mapOf(ET to "Tühista",                EN to "Cancel"),
    "action.save"         to mapOf(ET to "Salvesta",               EN to "Save"),
    "action.delete"       to mapOf(ET to "Kustuta",                EN to "Delete"),
    "action.edit"         to mapOf(ET to "Muuda",                  EN to "Edit"),
    "action.add"          to mapOf(ET to "Lisa",                   EN to "Add"),
    "action.close"        to mapOf(ET to "Sulge",                  EN to "Close"),
    "action.remove"       to mapOf(ET to "Eemalda",                EN to "Remove"),
    "action.change_language" to mapOf(ET to "Muuda keelt", EN to "Change language"),
    "datepicker.cancel"        to mapOf(ET to "Tühista",          EN to "Cancel"),
    "datepicker.ok"            to mapOf(ET to "OK",               EN to "OK"),
    "datepicker.selected_date" to mapOf(ET to "Valitud kuupäev",  EN to "Selected date"),
    "datepicker.enter_date"    to mapOf(ET to "Sisestatud kuupäev", EN to "Entered date"),
    "datepicker.no_such_date"  to mapOf(ET to "Sellist kuupäeva pole", EN to "No such date"),
    "datepicker.switch_to_input" to mapOf(ET to "Lülitu tekstisisestusrežiimile", EN to "Switch to text input mode"),
    "context.person" to mapOf(ET to "Isik", EN to "Person"),
    "context.period" to mapOf(ET to "Periood", EN to "Period"),
    "context.no_period" to mapOf(ET to "valimata", EN to "not selected"),
    "context.place" to mapOf(ET to "Asukoht", EN to "Place"),
    "context.place_info" to mapOf(
        ET to "Valitud asukoht määrab, millise linna õietolmu väärtusi näidatakse ja millise linnaga uued kirjed salvestatakse. " +
            "Selle muutmine ei peida ühtegi kirjet.",
        EN to "The selected location sets which city's pollen values are shown and which city new records are saved with. Changing it never hides a record."
    ),
    "context.summary_cd" to mapOf(ET to "Valitud kontekst", EN to "Selected context"),
    "context.open_options" to mapOf(ET to "Ava valikud", EN to "Open options"),
    "context.close_options" to mapOf(ET to "Sulge valikud", EN to "Close options"),
    "context.menu_open" to mapOf(ET to "menüü, avatud", EN to "menu, open"),
    "context.menu_closed" to mapOf(ET to "menüü, suletud", EN to "menu, closed"),
    "context.person.guest" to mapOf(ET to "Külaline", EN to "Guest"),
    "sync.write_rejected" to mapOf(
        ET to "Muudatust ei salvestatud: server keeldus sellest (puudub õigus).",
        EN to "The change was not saved: the server rejected it (no permission)."
    ),
    "a11y.expanded"  to mapOf(ET to "laiendatud", EN to "expanded"),
    "a11y.collapsed" to mapOf(ET to "ahendatud",  EN to "collapsed"),
    "a11y.switch_on"  to mapOf(ET to "sees",      EN to "on"),
    "a11y.switch_off" to mapOf(ET to "väljas",    EN to "off"),
    "chart.a11y.sparkline" to mapOf(
        ET to "Õietolmu graafik, {days} päev: vähim {min}, suurim {max}, viimane {last} {unit}",
        EN to "Pollen chart, {days} day: lowest {min}, highest {max}, latest {last} {unit}"
    ),
    "chart.a11y.sparkline.plural" to mapOf(
        ET to "Õietolmu graafik, {days} päeva: vähim {min}, suurim {max}, viimane {last} {unit}",
        EN to "Pollen chart, {days} days: lowest {min}, highest {max}, latest {last} {unit}"
    ),
    "chart.a11y.marked_days" to mapOf(ET to "märgitud päevi: {count}", EN to "marked days: {count}"),
    "chart.a11y.analysis"    to mapOf(ET to "Õietolmu graafik {start} – {end}", EN to "Pollen chart {start} – {end}"),
    "chart.a11y.y_axis"      to mapOf(
        ET to "Püsttelg: õietolmu kontsentratsioon, {unit}",
        EN to "Vertical axis: pollen concentration, {unit}"
    ),
    "chart.a11y.series"      to mapOf(ET to "{label}: suurim {max} ({date})", EN to "{label}: highest {max} ({date})"),
    "chart.a11y.feeling_max" to mapOf(ET to "suurim sümptomi tunne {value}/5", EN to "highest symptom feeling {value}/5"),
    "chart.a11y.symptom_days" to mapOf(ET to "sümptomiga päevi: {count}", EN to "symptom days: {count}"),
    "chart.a11y.medications"  to mapOf(ET to "ravimid: {names}",          EN to "medications: {names}"),
    "app.db_opening" to mapOf(ET to "Päevikut avatakse", EN to "Opening the diary")
)
