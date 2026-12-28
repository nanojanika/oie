package ee.nano.util.strings

import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET

internal val MedicationStrings = mapOf(
    "med.title"               to mapOf(ET to "Ravimid",             EN to "Medications"),
    "med.choose_shown_cd"     to mapOf(ET to "Vali näidatavad ravimid: {choice}", EN to "Choose the medications shown: {choice}"),
    "med.no_medications"      to mapOf(ET to "Ravimeid pole lisatud.", EN to "No medications added."),
    "med.add_course"             to mapOf(ET to "+ Lisa ravimikuur",   EN to "+ Add medication course"),
    "med.add_for_day"            to mapOf(ET to "+ Lisa ravim sellele päevale", EN to "+ Add medication for this day"),
    "med.add_for_day.a11y"       to mapOf(ET to "Lisa ravim, {date}", EN to "Add medication, {date}"),
    "med.unknown"                to mapOf(ET to "Tundmatu ravim",      EN to "Unknown medication"),
    "med.unknown_short"          to mapOf(ET to "Tundmatu",            EN to "Unknown"),
    "med.reminder_active"        to mapOf(ET to "Meeldetuletus aktiivne", EN to "Reminder active"),
    "med.taken_today"            to mapOf(ET to "✓ Võetud täna",      EN to "✓ Taken today"),
    "med.taken"                  to mapOf(ET to "✓ Võetud",           EN to "✓ Taken"),
    "med.mark_taken"             to mapOf(ET to "Märgi võetuks",      EN to "Mark as taken"),
    "med.undo_taken"             to mapOf(ET to "Märgi võtmata",      EN to "Mark as not taken"),
    "med.taken_announcement"     to mapOf(ET to "{name}: võetud",     EN to "{name}: taken"),
    "med.untaken_announcement"   to mapOf(ET to "{name}: võtmine tühistatud", EN to "{name}: dose removed"),
    "med.today_dose"             to mapOf(ET to "Tänane annus ({date})", EN to "Today's dose ({date})"),
    "med.today_dose.a11y"        to mapOf(ET to "Tänane annus, {date}", EN to "Today's dose, {date}"),
    "med.today_dose_hint" to mapOf(
        ET to "Märge salvestub kohe, nuppu Salvesta pole vaja vajutada.",
        EN to "The mark is saved at once, without tapping Save."
    ),
    "med.delete_course_title"    to mapOf(ET to "Kustuta ravimikuur?",     EN to "Delete medication course?"),
    "med.undo.course_deleted"    to mapOf(ET to "Ravimikuur kustutatud",   EN to "Medication course deleted"),
    "med.undo.restore"           to mapOf(ET to "Taasta",                  EN to "Restore"),
    "med.undo.course_restored"   to mapOf(ET to "Ravimikuur taastatud",    EN to "Medication course restored"),
    "med.undo.course_not_restored" to mapOf(
        ET to "Ravimikuuri ei saanud taastada",
        EN to "The medication course could not be restored"
    ),
    "med.undo.course_added"      to mapOf(ET to "Ravimikuur lisatud",      EN to "Medication course added"),
    "med.undo.take_back"         to mapOf(ET to "Võta tagasi",             EN to "Undo"),
    "med.taken_days"             to mapOf(ET to "Võetud päevad",           EN to "Taken days"),
    "med.taken_days_hint" to mapOf(
        ET to "Puuduta päeva, et märkida ravim võetuks või märge eemaldada.",
        EN to "Tap a day to mark the medication as taken or to remove the mark."
    ),
    "med.mark_month_taken"       to mapOf(ET to "Märgi kogu kuu võetuks",  EN to "Mark whole month as taken"),
    "med.clear_month"            to mapOf(ET to "Tühjenda kuu",            EN to "Clear month"),
    "med.legend_taken"           to mapOf(ET to "Võetud",                  EN to "Taken"),
    "med.legend_not_taken"       to mapOf(ET to "Võtmata",                 EN to "Not taken"),
    "med.no_local_courses"       to mapOf(ET to "Kohalikke ravimikuure pole.", EN to "No local medication courses."),
    "med.unmark_all_month_doses" to mapOf(ET to "Eemalda kõik kuu võtmised", EN to "Remove all doses for the month"),
    "med.picker.edit_title"        to mapOf(ET to "Muuda ravimikuuri",      EN to "Edit medication course"),
    "med.picker.add_title"         to mapOf(ET to "Lisa ravimikuur",        EN to "Add medication course"),
    "med.picker.medication"        to mapOf(ET to "Ravim",                  EN to "Medication"),
    "med.picker.choose_medication" to mapOf(ET to "Vali ravim",             EN to "Choose a medication"),
    "med.picker.period"            to mapOf(ET to "Periood",                EN to "Period"),
    "med.picker.single_day"        to mapOf(ET to "Ühekordne ravim",        EN to "Single-day medication"),
    "med.picker.start_label"       to mapOf(ET to "Algus (pp.kk.aaaa)",     EN to "Start (dd.mm.yyyy)"),
    "med.picker.end_label"         to mapOf(ET to "Lõpp (vabatahtlik, pp.kk.aaaa)", EN to "End (optional, dd.mm.yyyy)"),
    "med.picker.pick_date"         to mapOf(ET to "Vali kuupäev",           EN to "Pick date"),
    "med.picker.status"            to mapOf(ET to "Olek",                   EN to "Status"),
    "med.picker.status_from_dates" to mapOf(ET to "Tuleneb kuupäevadest",   EN to "Follows from the dates"),
    "med.picker.status_ended_by_dose" to mapOf(ET to "Lõppes, sest annus on võetud", EN to "Ended because the dose was taken"),
    "med.picker.status_ended_by_hand" to mapOf(ET to "Lõpetatud käsitsi",      EN to "Ended by hand"),
    "med.picker.end_today"         to mapOf(ET to "Lõpeta kuur täna",       EN to "End the course today"),
    "med.picker.resume"            to mapOf(ET to "Jätka kuuri",            EN to "Resume the course"),
    "med.picker.schedule"          to mapOf(ET to "Graafik",                EN to "Schedule"),
    "med.picker.frequency"         to mapOf(ET to "Sagedus",                EN to "Frequency"),
    "med.picker.freq_daily"        to mapOf(ET to "Iga päev",               EN to "Daily"),
    "med.picker.freq_every_2nd"    to mapOf(ET to "Ülepäeviti",             EN to "Every 2nd day"),
    "med.picker.freq_every_n"      to mapOf(ET to "Iga {n} päeva järel",    EN to "Every {n} day"),
    "med.picker.freq_every_n.plural" to mapOf(ET to "Iga {n} päeva järel",  EN to "Every {n} days"),
    "med.picker.monthly_day"       to mapOf(ET to "Päev kuus",              EN to "Day of month"),
    "med.picker.reminder"          to mapOf(ET to "Meeldetuletus",          EN to "Reminder"),
    "med.picker.enable_reminder"   to mapOf(ET to "Luba meeldetuletus",     EN to "Enable reminder"),
    "med.picker.notifications_off" to mapOf(
        ET to "Märguanded on selle rakenduse jaoks selles telefonis välja lülitatud, seega siin meeldetuletust ei näidata.",
        EN to "Notifications for this app are off on this phone, so the reminder won't show here."
    ),
    "med.picker.allow_notifications" to mapOf(ET to "Luba märguanded", EN to "Allow notifications"),
    "med.picker.open_notification_settings" to mapOf(ET to "Ava märguannete seaded", EN to "Open notification settings"),
    "med.picker.exact_alarms_off" to mapOf(
        ET to "Täpsed alarmid pole lubatud, seega võib meeldetuletus hilineda.",
        EN to "Exact alarms aren't allowed, so the reminder may come late."
    ),
    "med.picker.open_alarm_settings" to mapOf(ET to "Alarmid ja meeldetuletused", EN to "Alarms & reminders"),
    "med.picker.notif_rationale_title" to mapOf(ET to "Luba märguanded", EN to "Allow notifications"),
    "med.picker.notif_rationale_text" to mapOf(
        ET to "Ravimi meeldetuletus on märguanne. Kui lubad märguanded, näitab telefon seda valitud kellaajal.",
        EN to "A medication reminder is a notification. Allow notifications so this phone can show it at the time you pick."
    ),
    "med.picker.notif_rationale_continue" to mapOf(ET to "Jätka", EN to "Continue"),
    "med.picker.notif_rationale_not_now"  to mapOf(ET to "Mitte praegu", EN to "Not now"),
    "med.picker.time_label"        to mapOf(ET to "Kellaaeg",               EN to "Time"),
    "med.picker.pick_time"         to mapOf(ET to "Vali kellaaeg",          EN to "Pick a time"),
    "med.picker.time_keyboard"     to mapOf(ET to "Sisesta kellaaeg klaviatuuriga", EN to "Enter the time with the keyboard"),
    "med.picker.time_dial"         to mapOf(ET to "Vali kellaaeg kellalt",  EN to "Pick the time on the clock"),
    "med.picker.error.medication"  to mapOf(ET to "Vali ravim",             EN to "Choose a medication"),
    "med.picker.error.start_date"  to mapOf(ET to "Sisesta alguskuupäev (pp.kk.aaaa)", EN to "Enter a start date (dd.mm.yyyy)"),
    "med.picker.error.end_date"    to mapOf(ET to "Lõppkuupäev on vigane (pp.kk.aaaa)", EN to "The end date is not valid (dd.mm.yyyy)"),
    "med.picker.error.end_before_start" to mapOf(ET to "Lõpp on enne algust", EN to "The end is before the start"),
    "med.picker.error.interval"    to mapOf(ET to "Vali sagedus",           EN to "Choose how often"),
    "med.picker.error.weekday"     to mapOf(ET to "Vali vähemalt üks nädalapäev", EN to "Pick at least one weekday"),
    "med.picker.error.month_day"   to mapOf(ET to "Vali päev kuus",         EN to "Choose the day of the month"),
    "med.picker.select_weekdays"   to mapOf(ET to "Vali nädalapäev(ad)",    EN to "Select weekday(s)"),
    "med.picker.at_time"           to mapOf(ET to "kell",                   EN to "at"),
    "med.picker.notes"             to mapOf(ET to "Märkmed (valikuline)",   EN to "Notes (optional)"),
    "med.picker.notes_placeholder" to mapOf(ET to "nt. 10mg, 1 tablett…",  EN to "e.g. 10mg, 1 tablet…"),
    "med.picker.add_new"           to mapOf(ET to "Lisa uus",               EN to "Add new"),
    "med.custom.title"        to mapOf(ET to "Lisa uus ravim",        EN to "Add new medication"),
    "med.custom.name_label"   to mapOf(ET to "Ravimi nimi",           EN to "Medication name"),
    "med.custom.dosage_label" to mapOf(ET to "Annus (vabatahtlik)",   EN to "Dosage (optional)"),
    "med.custom.category"     to mapOf(ET to "Kategooria",            EN to "Category")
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
