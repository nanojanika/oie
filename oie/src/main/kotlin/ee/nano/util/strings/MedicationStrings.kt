package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val MedicationStrings = mapOf(
    "med.title"               to mapOf(AppLanguage.ET to "Ravimid",             AppLanguage.EN to "Medications"),
    "med.add"                 to mapOf(AppLanguage.ET to "Lisa ravim",          AppLanguage.EN to "Add medication"),
    "med.no_medications"      to mapOf(AppLanguage.ET to "Ravimeid pole lisatud.", AppLanguage.EN to "No medications added."),
    "med.active"              to mapOf(AppLanguage.ET to "Aktiivsed",           AppLanguage.EN to "Active"),
    "med.completed"           to mapOf(AppLanguage.ET to "Lõpetatud",          AppLanguage.EN to "Completed"),
    "med.planned"             to mapOf(AppLanguage.ET to "Planeeritud",         AppLanguage.EN to "Planned"),
    "med.delete_confirm"      to mapOf(AppLanguage.ET to "Kustuta ravim",       AppLanguage.EN to "Delete medication"),
    "med.delete_confirm_body" to mapOf(
        AppLanguage.ET to "Kas oled kindel, et soovid selle ravimi kustutada?",
        AppLanguage.EN to "Are you sure you want to delete this medication?"
    ),
    "med.delete"              to mapOf(AppLanguage.ET to "Kustuta",             AppLanguage.EN to "Delete"),
    "med.cancel"              to mapOf(AppLanguage.ET to "Tühista",             AppLanguage.EN to "Cancel"),
    "med.ongoing"             to mapOf(AppLanguage.ET to "Jätkuv",             AppLanguage.EN to "Ongoing"),
    "med.reminder"            to mapOf(AppLanguage.ET to "Meeldetuletus",       AppLanguage.EN to "Reminder"),
    "med.start_date"          to mapOf(AppLanguage.ET to "Alguskuupäev",        AppLanguage.EN to "Start date"),
    "med.end_date"            to mapOf(AppLanguage.ET to "Lõppkuupäev",         AppLanguage.EN to "End date"),
    "med.reminder_time"       to mapOf(AppLanguage.ET to "Meeldetuletuse aeg",  AppLanguage.EN to "Reminder time"),
    "med.save"                to mapOf(AppLanguage.ET to "Salvesta",            AppLanguage.EN to "Save"),
    "med.cancel_btn"          to mapOf(AppLanguage.ET to "Tühista",             AppLanguage.EN to "Cancel"),
    "med.notification_text"   to mapOf(AppLanguage.ET to "Aeg võtta",           AppLanguage.EN to "Time to take"),
    "med.add_course"             to mapOf(AppLanguage.ET to "+ Lisa ravimikuur",   AppLanguage.EN to "+ Add medication course"),
    "med.unknown"                to mapOf(AppLanguage.ET to "Tundmatu ravim",      AppLanguage.EN to "Unknown medication"),
    "med.unknown_short"          to mapOf(AppLanguage.ET to "Tundmatu",            AppLanguage.EN to "Unknown"),
    "med.reminder_active"        to mapOf(AppLanguage.ET to "Meeldetuletus aktiivne", AppLanguage.EN to "Reminder active"),
    "med.taken_today"            to mapOf(AppLanguage.ET to "✓ Võetud täna",      AppLanguage.EN to "✓ Taken today"),
    "med.taken"                  to mapOf(AppLanguage.ET to "✓ Võetud",           AppLanguage.EN to "✓ Taken"),
    "med.mark_taken"             to mapOf(AppLanguage.ET to "Märgi võetuks",      AppLanguage.EN to "Mark as taken"),
    "med.undo_taken"             to mapOf(AppLanguage.ET to "Tühista",            AppLanguage.EN to "Undo"),
    "med.delete_course_title"    to mapOf(AppLanguage.ET to "Kustuta ravimikuur?",     AppLanguage.EN to "Delete medication course?"),
    "med.delete_course_confirm"  to mapOf(AppLanguage.ET to "Kustuta ravimikuur",      AppLanguage.EN to "Delete medication course"),
    "med.manage_courses"         to mapOf(AppLanguage.ET to "Halda võtmisi ja kuure",  AppLanguage.EN to "Manage doses and courses"),
    "med.manage_doses"           to mapOf(AppLanguage.ET to "Halda võtmisi",           AppLanguage.EN to "Manage doses"),
    "med.no_local_courses"       to mapOf(AppLanguage.ET to "Kohalikke ravimikuure pole.", AppLanguage.EN to "No local medication courses."),
    "med.delete_all_month_doses" to mapOf(AppLanguage.ET to "Kustuta kõik kuu võtmised", AppLanguage.EN to "Delete all doses for the month"),
    "med.unmark_all_month_doses" to mapOf(AppLanguage.ET to "Eemalda kõik kuu võtmised", AppLanguage.EN to "Remove all doses for the month"),
    "med.delete_all"             to mapOf(AppLanguage.ET to "Kustuta kõik",        AppLanguage.EN to "Delete all"),
    "med.delete_course_btn"      to mapOf(AppLanguage.ET to "Kustuta ravimikuur",  AppLanguage.EN to "Delete medication course"),
    "med.add_new_course"         to mapOf(AppLanguage.ET to "+ Lisa ravimikuur",   AppLanguage.EN to "+ Add medication course"),
    "med.picker.edit_title"        to mapOf(AppLanguage.ET to "Muuda ravimikuuri",      AppLanguage.EN to "Edit medication course"),
    "med.picker.add_title"         to mapOf(AppLanguage.ET to "Lisa ravimikuur",        AppLanguage.EN to "Add medication course"),
    "med.picker.medication"        to mapOf(AppLanguage.ET to "Ravim",                  AppLanguage.EN to "Medication"),
    "med.picker.period"            to mapOf(AppLanguage.ET to "Periood",                AppLanguage.EN to "Period"),
    "med.picker.single_day"        to mapOf(AppLanguage.ET to "Ühekordne ravim",        AppLanguage.EN to "Single-day medication"),
    "med.picker.start_label"       to mapOf(AppLanguage.ET to "Algus (pp.kk.aaaa)",     AppLanguage.EN to "Start (dd.mm.yyyy)"),
    "med.picker.end_label"         to mapOf(AppLanguage.ET to "Lõpp (vabatahtlik, pp.kk.aaaa)", AppLanguage.EN to "End (optional, dd.mm.yyyy)"),
    "med.picker.pick_date"         to mapOf(AppLanguage.ET to "Vali kuupäev",           AppLanguage.EN to "Pick date"),
    "med.picker.status"            to mapOf(AppLanguage.ET to "Olek",                   AppLanguage.EN to "Status"),
    "med.picker.schedule"          to mapOf(AppLanguage.ET to "Graafik",                AppLanguage.EN to "Schedule"),
    "med.picker.frequency"         to mapOf(AppLanguage.ET to "Sagedus",                AppLanguage.EN to "Frequency"),
    "med.picker.freq_daily"        to mapOf(AppLanguage.ET to "Iga päev",               AppLanguage.EN to "Daily"),
    "med.picker.freq_every_2nd"    to mapOf(AppLanguage.ET to "Ülepäeviti",             AppLanguage.EN to "Every 2nd day"),
    "med.picker.freq_every_n"      to mapOf(AppLanguage.ET to "Iga {n} päeva järel",    AppLanguage.EN to "Every {n} day"),
    "med.picker.freq_every_n.plural" to mapOf(AppLanguage.ET to "Iga {n} päeva järel",  AppLanguage.EN to "Every {n} days"),
    "med.picker.monthly_day"       to mapOf(AppLanguage.ET to "Päev kuus",              AppLanguage.EN to "Day of month"),
    "med.picker.reminder"          to mapOf(AppLanguage.ET to "Meeldetuletus",          AppLanguage.EN to "Reminder"),
    "med.picker.enable_reminder"   to mapOf(AppLanguage.ET to "Luba meeldetuletus",     AppLanguage.EN to "Enable reminder"),
    "med.picker.notifications_off" to mapOf(
        AppLanguage.ET to "Märguanded on selle rakenduse jaoks selles telefonis välja lülitatud, seega siin meeldetuletust ei näidata.",
        AppLanguage.EN to "Notifications for this app are off on this phone, so the reminder won't show here."
    ),
    "med.picker.allow_notifications" to mapOf(AppLanguage.ET to "Luba märguanded", AppLanguage.EN to "Allow notifications"),
    "med.picker.open_notification_settings" to mapOf(AppLanguage.ET to "Ava märguannete seaded", AppLanguage.EN to "Open notification settings"),
    "med.picker.exact_alarms_off" to mapOf(
        AppLanguage.ET to "Täpsed alarmid pole lubatud, seega võib meeldetuletus hilineda.",
        AppLanguage.EN to "Exact alarms aren't allowed, so the reminder may come late."
    ),
    "med.picker.open_alarm_settings" to mapOf(AppLanguage.ET to "Alarmid ja meeldetuletused", AppLanguage.EN to "Alarms & reminders"),
    "med.picker.notif_rationale_title" to mapOf(AppLanguage.ET to "Luba märguanded", AppLanguage.EN to "Allow notifications"),
    "med.picker.notif_rationale_text" to mapOf(
        AppLanguage.ET to "Ravimi meeldetuletus on märguanne. Kui lubad märguanded, näitab telefon seda valitud kellaajal.",
        AppLanguage.EN to "A medication reminder is a notification. Allow notifications so this phone can show it at the time you pick."
    ),
    "med.picker.notif_rationale_continue" to mapOf(AppLanguage.ET to "Jätka", AppLanguage.EN to "Continue"),
    "med.picker.notif_rationale_not_now"  to mapOf(AppLanguage.ET to "Mitte praegu", AppLanguage.EN to "Not now"),
    "med.picker.time_label"        to mapOf(AppLanguage.ET to "Kellaaeg",               AppLanguage.EN to "Time"),
    "med.picker.pick_time"         to mapOf(AppLanguage.ET to "Vali kellaaeg",          AppLanguage.EN to "Pick a time"),
    "med.picker.time_keyboard"     to mapOf(AppLanguage.ET to "Sisesta kellaaeg klaviatuuriga", AppLanguage.EN to "Enter the time with the keyboard"),
    "med.picker.time_dial"         to mapOf(AppLanguage.ET to "Vali kellaaeg kellalt",  AppLanguage.EN to "Pick the time on the clock"),
    "med.picker.error.medication"  to mapOf(AppLanguage.ET to "Vali ravim",             AppLanguage.EN to "Choose a medication"),
    "med.picker.error.start_date"  to mapOf(AppLanguage.ET to "Sisesta alguskuupäev (pp.kk.aaaa)", AppLanguage.EN to "Enter a start date (dd.mm.yyyy)"),
    "med.picker.error.end_date"    to mapOf(AppLanguage.ET to "Lõppkuupäev on vigane (pp.kk.aaaa)", AppLanguage.EN to "The end date is not valid (dd.mm.yyyy)"),
    "med.picker.error.end_before_start" to mapOf(AppLanguage.ET to "Lõpp on enne algust", AppLanguage.EN to "The end is before the start"),
    "med.picker.error.interval"    to mapOf(AppLanguage.ET to "Vali sagedus",           AppLanguage.EN to "Choose how often"),
    "med.picker.error.weekday"     to mapOf(AppLanguage.ET to "Vali vähemalt üks nädalapäev", AppLanguage.EN to "Pick at least one weekday"),
    "med.picker.error.month_day"   to mapOf(AppLanguage.ET to "Vali päev kuus",         AppLanguage.EN to "Choose the day of the month"),
    "med.picker.interval_label"    to mapOf(AppLanguage.ET to "Iga N päev",             AppLanguage.EN to "Every N days"),
    "med.picker.select_weekdays"   to mapOf(AppLanguage.ET to "Vali nädalapäev(ad)",    AppLanguage.EN to "Select weekday(s)"),
    "med.picker.at_time"           to mapOf(AppLanguage.ET to "kell",                   AppLanguage.EN to "at"),
    "med.picker.notes"             to mapOf(AppLanguage.ET to "Märkmed (valikuline)",   AppLanguage.EN to "Notes (optional)"),
    "med.picker.notes_placeholder" to mapOf(AppLanguage.ET to "nt. 10mg, 1 tablett…",  AppLanguage.EN to "e.g. 10mg, 1 tablet…"),
    "med.picker.add_new"           to mapOf(AppLanguage.ET to "Lisa uus",               AppLanguage.EN to "Add new"),
    "med.custom.title"        to mapOf(AppLanguage.ET to "Lisa uus ravim",        AppLanguage.EN to "Add new medication"),
    "med.custom.name_label"   to mapOf(AppLanguage.ET to "Ravimi nimi",           AppLanguage.EN to "Medication name"),
    "med.custom.dosage_label" to mapOf(AppLanguage.ET to "Annus (vabatahtlik)",   AppLanguage.EN to "Dosage (optional)"),
    "med.custom.category"     to mapOf(AppLanguage.ET to "Kategooria",            AppLanguage.EN to "Category")
)

internal val MedicationNameCorrections = mapOf(
    "Loratadiiin (Claritin)" to "Loratadiin (Claritin)",
    "Feksofenadiiin" to "Feksofenadiin",
    "Flutikasooon (Flixonase)" to "Flutikasoon (Flixonase)"
)

internal val MedicationNameTranslations = mapOf(
    "Tsetirisiin (Zyrtec)" to "Cetirizine (Zyrtec)",
    "Loratadiin (Claritin)" to "Loratadine (Claritin)",
    "Desloratadiin" to "Desloratadine",
    "Feksofenadiin" to "Fexofenadine",
    "Mometasoonfuroaat (Nasonex)" to "Mometasone furoate (Nasonex)",
    "Flutikasoon (Flixonase)" to "Fluticasone (Flixonase)",
    "Olopatadiin (Patanol)" to "Olopatadine (Patanol)",
    "Kromoglitsiinhape" to "Cromoglicic acid"
)
