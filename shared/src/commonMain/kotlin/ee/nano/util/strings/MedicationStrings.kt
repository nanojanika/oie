package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val MedicationStrings = mapOf(
    "med.title"               to mapOf(AppLanguage.ET to "Ravimid",             AppLanguage.EN to "Medications"),
    "med.choose_shown_cd"     to mapOf(AppLanguage.ET to "Vali näidatavad ravimid: {choice}", AppLanguage.EN to "Choose the medications shown: {choice}"),
    "med.no_medications"      to mapOf(AppLanguage.ET to "Ravimeid pole lisatud.", AppLanguage.EN to "No medications added."),
    "med.add_course"             to mapOf(AppLanguage.ET to "+ Lisa ravimikuur",   AppLanguage.EN to "+ Add medication course"),
    "med.add_for_day"            to mapOf(AppLanguage.ET to "+ Lisa ravim sellele päevale", AppLanguage.EN to "+ Add medication for this day"),
    "med.add_for_day.a11y"       to mapOf(AppLanguage.ET to "Lisa ravim, {date}", AppLanguage.EN to "Add medication, {date}"),
    "med.unknown"                to mapOf(AppLanguage.ET to "Tundmatu ravim",      AppLanguage.EN to "Unknown medication"),
    "med.unknown_short"          to mapOf(AppLanguage.ET to "Tundmatu",            AppLanguage.EN to "Unknown"),
    "med.reminder_active"        to mapOf(AppLanguage.ET to "Meeldetuletus aktiivne", AppLanguage.EN to "Reminder active"),
    "med.taken_today"            to mapOf(AppLanguage.ET to "✓ Võetud täna",      AppLanguage.EN to "✓ Taken today"),
    "med.taken"                  to mapOf(AppLanguage.ET to "✓ Võetud",           AppLanguage.EN to "✓ Taken"),
    "med.mark_taken"             to mapOf(AppLanguage.ET to "Märgi võetuks",      AppLanguage.EN to "Mark as taken"),
    "med.undo_taken"             to mapOf(AppLanguage.ET to "Märgi võtmata",      AppLanguage.EN to "Mark as not taken"),
    "med.taken_announcement"     to mapOf(AppLanguage.ET to "{name}: võetud",     AppLanguage.EN to "{name}: taken"),
    "med.untaken_announcement"   to mapOf(AppLanguage.ET to "{name}: võtmine tühistatud", AppLanguage.EN to "{name}: dose removed"),
    "med.delete_course_title"    to mapOf(AppLanguage.ET to "Kustuta ravimikuur?",     AppLanguage.EN to "Delete medication course?"),
    "med.undo.course_deleted"    to mapOf(AppLanguage.ET to "Ravimikuur kustutatud",   AppLanguage.EN to "Medication course deleted"),
    "med.undo.restore"           to mapOf(AppLanguage.ET to "Taasta",                  AppLanguage.EN to "Restore"),
    "med.undo.course_restored"   to mapOf(AppLanguage.ET to "Ravimikuur taastatud",    AppLanguage.EN to "Medication course restored"),
    "med.undo.course_not_restored" to mapOf(
        AppLanguage.ET to "Ravimikuuri ei saanud taastada",
        AppLanguage.EN to "The medication course could not be restored"
    ),
    "med.undo.course_added"      to mapOf(AppLanguage.ET to "Ravimikuur lisatud",      AppLanguage.EN to "Medication course added"),
    "med.undo.take_back"         to mapOf(AppLanguage.ET to "Võta tagasi",             AppLanguage.EN to "Undo"),
    "med.taken_days"             to mapOf(AppLanguage.ET to "Võetud päevad",           AppLanguage.EN to "Taken days"),
    "med.taken_days_hint" to mapOf(
        AppLanguage.ET to "Puuduta päeva, et märkida ravim võetuks või märge eemaldada.",
        AppLanguage.EN to "Tap a day to mark the medication as taken or to remove the mark."
    ),
    "med.mark_month_taken"       to mapOf(AppLanguage.ET to "Märgi kogu kuu võetuks",  AppLanguage.EN to "Mark whole month as taken"),
    "med.clear_month"            to mapOf(AppLanguage.ET to "Tühjenda kuu",            AppLanguage.EN to "Clear month"),
    "med.legend_taken"           to mapOf(AppLanguage.ET to "Võetud",                  AppLanguage.EN to "Taken"),
    "med.legend_not_taken"       to mapOf(AppLanguage.ET to "Võtmata",                 AppLanguage.EN to "Not taken"),
    "med.no_local_courses"       to mapOf(AppLanguage.ET to "Kohalikke ravimikuure pole.", AppLanguage.EN to "No local medication courses."),
    "med.unmark_all_month_doses" to mapOf(AppLanguage.ET to "Eemalda kõik kuu võtmised", AppLanguage.EN to "Remove all doses for the month"),
    "med.picker.edit_title"        to mapOf(AppLanguage.ET to "Muuda ravimikuuri",      AppLanguage.EN to "Edit medication course"),
    "med.picker.add_title"         to mapOf(AppLanguage.ET to "Lisa ravimikuur",        AppLanguage.EN to "Add medication course"),
    "med.picker.medication"        to mapOf(AppLanguage.ET to "Ravim",                  AppLanguage.EN to "Medication"),
    "med.picker.choose_medication" to mapOf(AppLanguage.ET to "Vali ravim",             AppLanguage.EN to "Choose a medication"),
    "med.picker.period"            to mapOf(AppLanguage.ET to "Periood",                AppLanguage.EN to "Period"),
    "med.picker.single_day"        to mapOf(AppLanguage.ET to "Ühekordne ravim",        AppLanguage.EN to "Single-day medication"),
    "med.picker.start_label"       to mapOf(AppLanguage.ET to "Algus (pp.kk.aaaa)",     AppLanguage.EN to "Start (dd.mm.yyyy)"),
    "med.picker.end_label"         to mapOf(AppLanguage.ET to "Lõpp (vabatahtlik, pp.kk.aaaa)", AppLanguage.EN to "End (optional, dd.mm.yyyy)"),
    "med.picker.pick_date"         to mapOf(AppLanguage.ET to "Vali kuupäev",           AppLanguage.EN to "Pick date"),
    "med.picker.status"            to mapOf(AppLanguage.ET to "Olek",                   AppLanguage.EN to "Status"),
    "med.picker.status_from_dates" to mapOf(AppLanguage.ET to "Tuleneb kuupäevadest",   AppLanguage.EN to "Follows from the dates"),
    "med.picker.status_ended_by_hand" to mapOf(AppLanguage.ET to "Lõpetatud käsitsi",      AppLanguage.EN to "Ended by hand"),
    "med.picker.end_today"         to mapOf(AppLanguage.ET to "Lõpeta kuur täna",       AppLanguage.EN to "End the course today"),
    "med.picker.resume"            to mapOf(AppLanguage.ET to "Jätka kuuri",            AppLanguage.EN to "Resume the course"),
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
