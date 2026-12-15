package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val DiaryStrings = mapOf(
    "calendar.title"               to mapOf(AppLanguage.ET to "Päevik",               AppLanguage.EN to "Diary"),
    "calendar.child_inactive_msg" to mapOf(
        AppLanguage.ET to "Kasutaja {name} konto on suletud, seega tema päevikut ei saa muuta.",
        AppLanguage.EN to "The account of {name} is closed, so their diary can't be changed."
    ),
    "calendar.child_loading_msg" to mapOf(
        AppLanguage.ET to "Lapse andmed alles laaditakse. Päevikut saab muuta, kui laadimine on lõppenud.",
        AppLanguage.EN to "The child's details are still loading. The diary can be changed once they have loaded."
    ),
    "calendar.child_not_linked_msg" to mapOf(
        AppLanguage.ET to "See laps ei ole enam sinu kontoga seotud, seega tema päevikut ei saa muuta.",
        AppLanguage.EN to "This child is no longer linked to your account, so their diary can't be changed."
    ),
    "calendar.monitored_symptom_info" to mapOf(
        AppLanguage.ET to "Päevamärkeid ei saa praegu muuta.",
        AppLanguage.EN to "Day marks can't be changed right now."
    ),
    "calendar.prev_month"          to mapOf(AppLanguage.ET to "Eelmine kuu",          AppLanguage.EN to "Previous month"),
    "calendar.next_month"          to mapOf(AppLanguage.ET to "Järgmine kuu",         AppLanguage.EN to "Next month"),
    "calendar.prev_week"           to mapOf(AppLanguage.ET to "Eelmine nädal",        AppLanguage.EN to "Previous week"),
    "calendar.next_week"           to mapOf(AppLanguage.ET to "Järgmine nädal",       AppLanguage.EN to "Next week"),
    "calendar.prev_year"           to mapOf(AppLanguage.ET to "Eelmine aasta",        AppLanguage.EN to "Previous year"),
    "calendar.next_year"           to mapOf(AppLanguage.ET to "Järgmine aasta",       AppLanguage.EN to "Next year"),
    "calendar.symptom_day"         to mapOf(AppLanguage.ET to "Päevamärge",             AppLanguage.EN to "Marked day"),
    "calendar.med_active_legend"   to mapOf(AppLanguage.ET to "Ravim (aktiivne)",     AppLanguage.EN to "Medication (active)"),
    "calendar.med_planned_legend"  to mapOf(AppLanguage.ET to "Ravim (planeeritud)",   AppLanguage.EN to "Medication (planned)"),
    "symmark.wellbeing_hint"       to mapOf(
        AppLanguage.ET to "Puuduta päeva, kui sel päeval esines jälgitav näht. Märge kehtib terve päeva kohta.",
        AppLanguage.EN to "Tap a day if a tracked symptom occurred that day. The mark covers the whole day."
    ),
    "symmark.info_button"          to mapOf(AppLanguage.ET to "Teave päevamärke kohta", AppLanguage.EN to "About the marked day"),
    "symmark.info_title"           to mapOf(AppLanguage.ET to "Mis on päevamärge?",     AppLanguage.EN to "What is a marked day?"),
    "symmark.info_body"            to mapOf(
        AppLanguage.ET to "Päevamärge näitab, et sel päeval esines jälgitav näht. " +
            "Märge kehtib terve päeva kohta, nagu ka õietolmu mõõtetulemus. " +
            "Sümptomid ja nende raskusastme saad sisestada vahekaardil „Sümptom“. " +
            "Puuduta päeva, et märge panna või eemaldada. Kui päeval on märkus, avab puudutus märkuse. " +
            "Pika vajutusega saad lisada märkuse. Kui eemaldad märkusega päeva märke, jääb märkus alles.",
        AppLanguage.EN to "A marked day shows that a tracked symptom occurred that day. " +
            "The mark covers the whole day, like the measured pollen value. " +
            "You can enter symptoms and their severity on the Symptom tab. " +
            "Tap a day to add or remove the mark. If the day has a note, a tap opens the note. " +
            "Press and hold a day to add a note. Removing the mark of a day with a note keeps the note."
    ),
    "symmark.save"                 to mapOf(AppLanguage.ET to "Salvesta",               AppLanguage.EN to "Save"),
    "symmark.note_label"           to mapOf(AppLanguage.ET to "Märkus",                 AppLanguage.EN to "Note"),
    "symmark.delete"               to mapOf(AppLanguage.ET to "Eemalda päevamärge",      AppLanguage.EN to "Remove marked day"),
    "symmark.delete_confirm_title" to mapOf(AppLanguage.ET to "Eemalda päevamärge?",    AppLanguage.EN to "Remove marked day?"),
    "symmark.delete_confirm_body"  to mapOf(
        AppLanguage.ET to "Päevamärge eemaldatakse koos asukohaga.",
        AppLanguage.EN to "The mark for this day is removed with its location."
    ),
    "symmark.cancel"               to mapOf(AppLanguage.ET to "Tühista",                AppLanguage.EN to "Cancel"),
    "symmark.note_only_hint"       to mapOf(
        AppLanguage.ET to "Sellel päeval pole päevamärget. Märkus on alles.",
        AppLanguage.EN to "This day has no mark. The note is kept."
    ),
    "symmark.mark_again"           to mapOf(AppLanguage.ET to "Märgi päev",             AppLanguage.EN to "Mark the day"),
    "symmark.delete_note"          to mapOf(AppLanguage.ET to "Kustuta märkus",         AppLanguage.EN to "Delete note"),
    "symmark.delete_note_confirm_title" to mapOf(AppLanguage.ET to "Kustuta märkus?",   AppLanguage.EN to "Delete the note?"),
    "symmark.delete_note_confirm_body" to mapOf(
        AppLanguage.ET to "Märkus ja selle asukoht kustutatakse.",
        AppLanguage.EN to "The note and its location are deleted."
    ),
    "undo.location_changed"        to mapOf(
        AppLanguage.ET to "Asukoht muudetud: %s",
        AppLanguage.EN to "Location changed to %s"
    ),
    "undo.action"                  to mapOf(AppLanguage.ET to "Võta tagasi",            AppLanguage.EN to "Undo"),
    "undo.restore_mark"            to mapOf(AppLanguage.ET to "Taasta märge",           AppLanguage.EN to "Restore mark"),
    "undo.nothing_restored"        to mapOf(
        AppLanguage.ET to "Asukohta ei saanud tagasi võtta",
        AppLanguage.EN to "The location could not be restored"
    ),
    "undo.mark_removed"            to mapOf(AppLanguage.ET to "Päevamärge eemaldatud",  AppLanguage.EN to "Marked day removed"),
    "undo.mark_restored"           to mapOf(AppLanguage.ET to "Päevamärge taastatud",   AppLanguage.EN to "Marked day restored"),
    "undo.mark_not_restored"       to mapOf(
        AppLanguage.ET to "Päevamärget ei saanud tagasi võtta",
        AppLanguage.EN to "The marked day could not be restored"
    ),
    "calendar.delete_confirm"      to mapOf(AppLanguage.ET to "Kustuta päevikukanne", AppLanguage.EN to "Delete diary entry"),
    "calendar.delete_confirm_body" to mapOf(
        AppLanguage.ET to "Kas oled kindel, et soovid selle päeva päevikukande kustutada?",
        AppLanguage.EN to "Are you sure you want to delete the diary entry for this day?"
    ),
    "calendar.delete"              to mapOf(AppLanguage.ET to "Kustuta",              AppLanguage.EN to "Delete"),
    "calendar.cancel"              to mapOf(AppLanguage.ET to "Tühista",              AppLanguage.EN to "Cancel"),
    "calendar.legend.symptom"      to mapOf(AppLanguage.ET to "Päevamärge",         AppLanguage.EN to "Marked day"),
    "calendar.legend.note_only"    to mapOf(AppLanguage.ET to "Märkus (päevamärketa)", AppLanguage.EN to "Note (no mark)"),
    "calendar.legend.diary_entry"  to mapOf(AppLanguage.ET to "Päevikusissekanne",   AppLanguage.EN to "Diary entry"),
    "calendar.legend.pollen_high"  to mapOf(AppLanguage.ET to "Kõrge õietolm",        AppLanguage.EN to "High pollen"),
    "calendar.legend.pollen_mod"   to mapOf(AppLanguage.ET to "Mõõdukas õietolm",     AppLanguage.EN to "Moderate pollen"),
    "calendar.legend.pollen_low"   to mapOf(AppLanguage.ET to "Madal õietolm",        AppLanguage.EN to "Low pollen"),
    "calendar.legend.medication"   to mapOf(AppLanguage.ET to "Aktiivne ravim",       AppLanguage.EN to "Active medication"),
    "entry.title"            to mapOf(AppLanguage.ET to "Päevikusissekanne",   AppLanguage.EN to "Diary entry"),
    "entry.close"            to mapOf(AppLanguage.ET to "Sulge",               AppLanguage.EN to "Close"),
    "entry.location"         to mapOf(AppLanguage.ET to "Asukoht",             AppLanguage.EN to "Location"),
    "entry.time_period"      to mapOf(AppLanguage.ET to "Ajavahemik",          AppLanguage.EN to "Time period"),
    "entry.hour_label"       to mapOf(AppLanguage.ET to "Tund:",               AppLanguage.EN to "Hour:"),
    "entry.notes"            to mapOf(AppLanguage.ET to "Märkmed",             AppLanguage.EN to "Notes"),
    "entry.notes_placeholder" to mapOf(AppLanguage.ET to "Vabatekst…",        AppLanguage.EN to "Free text…"),
    "entry.save"             to mapOf(AppLanguage.ET to "Salvesta",            AppLanguage.EN to "Save"),
    "entry.delete"           to mapOf(AppLanguage.ET to "Kustuta",             AppLanguage.EN to "Delete"),
    "entry.quick_mark_delete_title" to mapOf(AppLanguage.ET to "Kustuta kiirmärgis?", AppLanguage.EN to "Delete quick mark?"),
    "entry.quick_mark_delete_body" to mapOf(
        AppLanguage.ET to "Kas soovid kiirmärgise {mark} kustutada?",
        AppLanguage.EN to "Do you want to delete the quick mark {mark}?"
    ),
    "entry.no_active_meds"   to mapOf(AppLanguage.ET to "Selle päeva jaoks pole aktiivseid ravimeid.", AppLanguage.EN to "No active medications for this day."),
    "entry.quick_marks"      to mapOf(AppLanguage.ET to "Kiirmärgised",        AppLanguage.EN to "Quick marks"),
    "entry.quick_marks_hint" to mapOf(AppLanguage.ET to "Vali kellaaeg või kogu päev; salvestub kohe.", AppLanguage.EN to "Choose a time of day or the whole day; saves immediately."),
    "entry.no_quick_marks"   to mapOf(AppLanguage.ET to "Selle päeva kiirmärgiseid pole.", AppLanguage.EN to "No quick marks for this day."),
    "entry.add_quick_mark"   to mapOf(AppLanguage.ET to "Lisa kiirmärgis",     AppLanguage.EN to "Add quick mark"),
    "entry.pollen_today"     to mapOf(AppLanguage.ET to "Õietolm sel päeval", AppLanguage.EN to "Pollen today"),
    "entry.medications"      to mapOf(AppLanguage.ET to "Ravimid",             AppLanguage.EN to "Medications"),
    "symptom.title"        to mapOf(AppLanguage.ET to "Sümptomid",           AppLanguage.EN to "Symptoms"),
    "symptom.add_custom"   to mapOf(AppLanguage.ET to "Lisa uus sümptom",     AppLanguage.EN to "Add custom symptom"),
    "symptom.add_dialog"   to mapOf(AppLanguage.ET to "Lisa sümptom",         AppLanguage.EN to "Add symptom"),
    "symptom.edit_dialog"  to mapOf(AppLanguage.ET to "Muuda sümptomit",      AppLanguage.EN to "Edit symptom"),
    "symptom.name_label"   to mapOf(AppLanguage.ET to "Nimi",                 AppLanguage.EN to "Name"),
    "symptom.icon_label"   to mapOf(AppLanguage.ET to "Ikoon",                AppLanguage.EN to "Icon"),
    "symptom.choose_emoji" to mapOf(AppLanguage.ET to "Vali emoji",           AppLanguage.EN to "Choose emoji"),
    "symptom.delete"       to mapOf(AppLanguage.ET to "Kustuta sümptom",      AppLanguage.EN to "Delete symptom"),
    "symptom.save"         to mapOf(AppLanguage.ET to "Salvesta",             AppLanguage.EN to "Save"),
    "symptom.cancel"       to mapOf(AppLanguage.ET to "Tühista",              AppLanguage.EN to "Cancel"),
    "symptom.dialog_title" to mapOf(AppLanguage.ET to "Lisa uus sümptom",   AppLanguage.EN to "Add new symptom"),
    "symptom.icon_input"   to mapOf(AppLanguage.ET to "Ikoon (emoji)",       AppLanguage.EN to "Icon (emoji)"),
    "symptom.not_rated"    to mapOf(AppLanguage.ET to "hindamata",           AppLanguage.EN to "not rated"),
    "allergen.level_info"  to mapOf(
        AppLanguage.ET to "Liuguriga märgi, kui tugevalt sümptomit tundsid: 1 – kerge, 5 – väga tugev.",
        AppLanguage.EN to "Use the slider to mark how strongly you felt the symptom: 1 – mild, 5 – very strong."
    ),
    "allergen.name_label"  to mapOf(AppLanguage.ET to "Allergeen",            AppLanguage.EN to "Allergen"),
    "quickmark.add_title"    to mapOf(AppLanguage.ET to "Lisa kiirmärgis",   AppLanguage.EN to "Add quick mark"),
    "quickmark.time_period"  to mapOf(AppLanguage.ET to "Ajavahemik",        AppLanguage.EN to "Time period"),
    "quickmark.choose_mark"  to mapOf(AppLanguage.ET to "Vali märgis",       AppLanguage.EN to "Choose mark"),
    "quickmark.add_custom"   to mapOf(AppLanguage.ET to "Lisa oma",          AppLanguage.EN to "Add custom"),
    "quickmark.custom_title" to mapOf(AppLanguage.ET to "Lisa oma märgis",   AppLanguage.EN to "Add custom mark"),
    "quickmark.custom_hint"  to mapOf(AppLanguage.ET to "Sisesta emoji (võid selle ka kopeerida ja kleepida):", AppLanguage.EN to "Enter an emoji (copy and paste works too):"),
    "quickmark.hour"         to mapOf(AppLanguage.ET to "Kell",              AppLanguage.EN to "At"),
    "quickmark.pick_hour"    to mapOf(AppLanguage.ET to "Vali tund",         AppLanguage.EN to "Pick the hour"),
    "quickmark.hour_note"    to mapOf(
        AppLanguage.ET to "Salvestub ainult täistund, minutid jäetakse välja.",
        AppLanguage.EN to "Only the whole hour is saved; minutes are dropped."
    ),
    "diary.entry_for"       to mapOf(AppLanguage.ET to "Sisestus:",                               AppLanguage.EN to "Entry:"),
    "entry.author"          to mapOf(AppLanguage.ET to "Sisestas:",                               AppLanguage.EN to "Entered by:"),
    "entry.author.unknown"  to mapOf(AppLanguage.ET to "teadmata",                                AppLanguage.EN to "unknown"),
    "diary.person_chip.self"         to mapOf(AppLanguage.ET to "sinu andmed",   AppLanguage.EN to "your data"),
    "diary.person_chip.linked_child" to mapOf(AppLanguage.ET to "seotud laps",   AppLanguage.EN to "linked child"),
    "diary.person_chip.managed"      to mapOf(AppLanguage.ET to "hallatav isik", AppLanguage.EN to "managed person"),
    "diary.person_chip.selected"     to mapOf(AppLanguage.ET to "valitud",       AppLanguage.EN to "selected"),
    "diary.person_chip.not_selected" to mapOf(AppLanguage.ET to "valimata",      AppLanguage.EN to "not selected"),
    "allergen.level_info_button" to mapOf(AppLanguage.ET to "Teave sümptomi tugevuse kohta", AppLanguage.EN to "About symptom strength"),
    "calendar.choose_month"      to mapOf(AppLanguage.ET to "Vali kuu ja aasta",             AppLanguage.EN to "Choose month and year"),
    "calendar.day.note_action"   to mapOf(AppLanguage.ET to "Lisa või muuda märkust",        AppLanguage.EN to "Add or edit note"),
    "calendar.day.mark_action"   to mapOf(AppLanguage.ET to "Märgi päev",                    AppLanguage.EN to "Mark day"),
    "calendar.day.open_note_action" to mapOf(AppLanguage.ET to "Ava märkus",             AppLanguage.EN to "Open note"),
    "calendar.day.note_only"     to mapOf(AppLanguage.ET to "märkus, päevamärget pole",  AppLanguage.EN to "note, no mark"),
    "calendar.day.unmark_action" to mapOf(AppLanguage.ET to "Eemalda märge",                 AppLanguage.EN to "Remove mark"),
    "symptom.strength_heading"   to mapOf(AppLanguage.ET to "Sümptomi tugevus",              AppLanguage.EN to "Symptom strength"),
    "diary.unified.title"        to mapOf(AppLanguage.ET to "Päeva sisestus",                AppLanguage.EN to "Day entry"),
    "diary.unified.marked_day"   to mapOf(AppLanguage.ET to "Märgi päev kalendrisse",        AppLanguage.EN to "Mark the day in the calendar"),
    "diary.unified.marked_day_hint" to mapOf(
        AppLanguage.ET to "Kalendrisse tuleb märk, et sel päeval oli nähte.",
        AppLanguage.EN to "The calendar shows that you had symptoms that day."
    ),
    "diary.unified.open_day"     to mapOf(AppLanguage.ET to "Ava päeva sisestus",            AppLanguage.EN to "Open day entry"),
    "diary.unified.course_hint"  to mapOf(
        AppLanguage.ET to "Vali ravim ainult siis, kui lisad ravikuuri.",
        AppLanguage.EN to "Pick a medication only to add a course."
    )
)
