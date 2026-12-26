package ee.nano.util.strings

import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET

internal val DiaryStrings = mapOf(
    "calendar.title"               to mapOf(ET to "Päevik",               EN to "Diary"),
    "calendar.child_inactive_msg" to mapOf(
        ET to "Kasutaja {name} konto on suletud, seega tema päevikut ei saa muuta.",
        EN to "The account of {name} is closed, so their diary can't be changed."
    ),
    "calendar.child_loading_msg" to mapOf(
        ET to "Lapse andmed alles laaditakse. Päevikut saab muuta, kui laadimine on lõppenud.",
        EN to "The child's details are still loading. The diary can be changed once they have loaded."
    ),
    "calendar.child_not_linked_msg" to mapOf(
        ET to "See laps ei ole enam sinu kontoga seotud, seega tema päevikut ei saa muuta.",
        EN to "This child is no longer linked to your account, so their diary can't be changed."
    ),
    "calendar.monitored_symptom_info" to mapOf(
        ET to "Päevamärkeid ei saa praegu muuta.",
        EN to "Day marks can't be changed right now."
    ),
    "calendar.prev_month"          to mapOf(ET to "Eelmine kuu",          EN to "Previous month"),
    "calendar.next_month"          to mapOf(ET to "Järgmine kuu",         EN to "Next month"),
    "calendar.prev_week"           to mapOf(ET to "Eelmine nädal",        EN to "Previous week"),
    "calendar.next_week"           to mapOf(ET to "Järgmine nädal",       EN to "Next week"),
    "calendar.prev_year"           to mapOf(ET to "Eelmine aasta",        EN to "Previous year"),
    "calendar.next_year"           to mapOf(ET to "Järgmine aasta",       EN to "Next year"),
    "calendar.symptom_day"         to mapOf(ET to "Päevamärge",             EN to "Marked day"),
    "calendar.med_active_legend"   to mapOf(ET to "Ravim (aktiivne)",     EN to "Medication (active)"),
    "calendar.med_planned_legend"  to mapOf(ET to "Ravim (planeeritud)",   EN to "Medication (planned)"),
    "symmark.wellbeing_hint"       to mapOf(
        ET to "Puuduta päeva, kui sel päeval esines jälgitav näht. Märge kehtib terve päeva kohta.",
        EN to "Tap a day if a tracked symptom occurred that day. The mark covers the whole day."
    ),
    "symmark.info_button"          to mapOf(ET to "Teave: päevamärge", EN to "About the marked day"),
    "symmark.info_body"            to mapOf(
        ET to "Päevamärge näitab, et sel päeval esines jälgitav näht. " +
            "Märge kehtib terve päeva kohta, nagu ka õietolmu mõõtetulemus. " +
            "Sümptomid ja nende raskusastme saad sisestada vahekaardil „Sümptom“. " +
            "Puuduta päeva, et märge panna või eemaldada. Kui päeval on märkus, avab puudutus märkuse. " +
            "Pika vajutusega saad lisada märkuse. Kui eemaldad märkusega päeva märke, jääb märkus alles.",
        EN to "A marked day shows that a tracked symptom occurred that day. " +
            "The mark covers the whole day, like the measured pollen value. " +
            "You can enter symptoms and their severity on the Symptom tab. " +
            "Tap a day to add or remove the mark. If the day has a note, a tap opens the note. " +
            "Press and hold a day to add a note. Removing the mark of a day with a note keeps the note."
    ),
    "symmark.save"                 to mapOf(ET to "Salvesta",               EN to "Save"),
    "symmark.note_label"           to mapOf(ET to "Märkus",                 EN to "Note"),
    "symmark.delete"               to mapOf(ET to "Eemalda päevamärge",      EN to "Remove marked day"),
    "symmark.delete_confirm_title" to mapOf(ET to "Eemalda päevamärge?",    EN to "Remove marked day?"),
    "symmark.delete_confirm_body"  to mapOf(
        ET to "Päevamärge eemaldatakse koos asukohaga.",
        EN to "The mark for this day is removed with its location."
    ),
    "symmark.cancel"               to mapOf(ET to "Tühista",                EN to "Cancel"),
    "symmark.note_only_hint"       to mapOf(
        ET to "Sellel päeval pole päevamärget. Märkus on alles.",
        EN to "This day has no mark. The note is kept."
    ),
    "symmark.mark_again"           to mapOf(ET to "Märgi päev",             EN to "Mark the day"),
    "symmark.delete_note"          to mapOf(ET to "Kustuta märkus",         EN to "Delete note"),
    "symmark.delete_note_confirm_title" to mapOf(ET to "Kustuta märkus?",   EN to "Delete the note?"),
    "symmark.delete_note_confirm_body" to mapOf(
        ET to "Märkus ja selle asukoht kustutatakse.",
        EN to "The note and its location are deleted."
    ),
    "undo.location_changed"        to mapOf(
        ET to "Asukoht muudetud: %s",
        EN to "Location changed to %s"
    ),
    "undo.action"                  to mapOf(ET to "Võta tagasi",            EN to "Undo"),
    "undo.restore_mark"            to mapOf(ET to "Taasta märge",           EN to "Restore mark"),
    "undo.nothing_restored"        to mapOf(
        ET to "Asukohta ei saanud tagasi võtta",
        EN to "The location could not be restored"
    ),
    "undo.mark_removed"            to mapOf(ET to "Päevamärge eemaldatud",  EN to "Marked day removed"),
    "undo.mark_restored"           to mapOf(ET to "Päevamärge taastatud",   EN to "Marked day restored"),
    "undo.mark_not_restored"       to mapOf(
        ET to "Päevamärget ei saanud tagasi võtta",
        EN to "The marked day could not be restored"
    ),
    "calendar.delete_confirm"      to mapOf(ET to "Kustuta päevikukanne", EN to "Delete diary entry"),
    "calendar.delete_confirm_body" to mapOf(
        ET to "Kas oled kindel, et soovid selle päeva päevikukande kustutada?",
        EN to "Are you sure you want to delete the diary entry for this day?"
    ),
    "calendar.delete"              to mapOf(ET to "Kustuta",              EN to "Delete"),
    "calendar.cancel"              to mapOf(ET to "Tühista",              EN to "Cancel"),
    "calendar.legend.symptom"      to mapOf(ET to "Päevamärge",         EN to "Marked day"),
    "calendar.legend.note_only"    to mapOf(ET to "Märkus (päevamärketa)", EN to "Note (no mark)"),
    "calendar.legend.diary_entry"  to mapOf(ET to "Päevikusissekanne",   EN to "Diary entry"),
    "calendar.legend.pollen_high"  to mapOf(ET to "Kõrge õietolm",        EN to "High pollen"),
    "calendar.legend.pollen_mod"   to mapOf(ET to "Mõõdukas õietolm",     EN to "Moderate pollen"),
    "calendar.legend.pollen_low"   to mapOf(ET to "Madal õietolm",        EN to "Low pollen"),
    "calendar.legend.medication"   to mapOf(ET to "Aktiivne ravim",       EN to "Active medication"),
    "entry.title"            to mapOf(ET to "Päevikusissekanne",   EN to "Diary entry"),
    "entry.close"            to mapOf(ET to "Sulge",               EN to "Close"),
    "entry.location"         to mapOf(ET to "Asukoht",             EN to "Location"),
    "entry.time_period"      to mapOf(ET to "Ajavahemik",          EN to "Time period"),
    "entry.hour_label"       to mapOf(ET to "Tund:",               EN to "Hour:"),
    "entry.notes"            to mapOf(ET to "Märkmed",             EN to "Notes"),
    "entry.notes_placeholder" to mapOf(ET to "Vabatekst…",        EN to "Free text…"),
    "entry.save"             to mapOf(ET to "Salvesta",            EN to "Save"),
    "entry.delete"           to mapOf(ET to "Kustuta",             EN to "Delete"),
    "entry.quick_mark_delete_title" to mapOf(ET to "Kustuta kiirmärgis?", EN to "Delete quick mark?"),
    "entry.quick_mark_delete_body" to mapOf(
        ET to "Kas soovid kiirmärgise {mark} kustutada?",
        EN to "Do you want to delete the quick mark {mark}?"
    ),
    "entry.no_active_meds"   to mapOf(ET to "Selle päeva jaoks pole aktiivseid ravimeid.", EN to "No active medications for this day."),
    "entry.quick_marks"      to mapOf(ET to "Kiirmärgised",        EN to "Quick marks"),
    "entry.quick_marks_hint" to mapOf(ET to "Vali kellaaeg või kogu päev; salvestub kohe.", EN to "Choose a time of day or the whole day; saves immediately."),
    "entry.no_quick_marks"   to mapOf(ET to "Selle päeva kiirmärgiseid pole.", EN to "No quick marks for this day."),
    "entry.add_quick_mark"   to mapOf(ET to "Lisa kiirmärgis",     EN to "Add quick mark"),
    "entry.pollen_today"     to mapOf(ET to "Õietolm sel päeval", EN to "Pollen today"),
    "entry.medications"      to mapOf(ET to "Ravimid",             EN to "Medications"),
    "symptom.title"        to mapOf(ET to "Sümptomid",           EN to "Symptoms"),
    "symptom.add_custom"   to mapOf(ET to "Lisa uus sümptom",     EN to "Add custom symptom"),
    "symptom.add_dialog"   to mapOf(ET to "Lisa sümptom",         EN to "Add symptom"),
    "symptom.edit_dialog"  to mapOf(ET to "Muuda sümptomit",      EN to "Edit symptom"),
    "symptom.name_label"   to mapOf(ET to "Nimi",                 EN to "Name"),
    "symptom.icon_label"   to mapOf(ET to "Ikoon",                EN to "Icon"),
    "symptom.choose_emoji" to mapOf(ET to "Vali emoji",           EN to "Choose emoji"),
    "symptom.delete"       to mapOf(ET to "Kustuta sümptom",      EN to "Delete symptom"),
    "symptom.save"         to mapOf(ET to "Salvesta",             EN to "Save"),
    "symptom.cancel"       to mapOf(ET to "Tühista",              EN to "Cancel"),
    "symptom.dialog_title" to mapOf(ET to "Lisa uus sümptom",   EN to "Add new symptom"),
    "symptom.icon_input"   to mapOf(ET to "Ikoon (emoji)",       EN to "Icon (emoji)"),
    "symptom.not_rated"    to mapOf(ET to "hindamata",           EN to "not rated"),
    "allergen.level_info"  to mapOf(
        ET to "Liuguriga märgi, kui tugevalt sümptomit tundsid: 1 – kerge, 5 – väga tugev.",
        EN to "Use the slider to mark how strongly you felt the symptom: 1 – mild, 5 – very strong."
    ),
    "allergen.name_label"  to mapOf(ET to "Allergeen",            EN to "Allergen"),
    "quickmark.add_title"    to mapOf(ET to "Lisa kiirmärgis",   EN to "Add quick mark"),
    "quickmark.time_period"  to mapOf(ET to "Ajavahemik",        EN to "Time period"),
    "quickmark.choose_mark"  to mapOf(ET to "Vali märgis",       EN to "Choose mark"),
    "quickmark.add_custom"   to mapOf(ET to "Lisa oma",          EN to "Add custom"),
    "quickmark.custom_title" to mapOf(ET to "Lisa oma märgis",   EN to "Add custom mark"),
    "quickmark.custom_hint"  to mapOf(ET to "Sisesta emoji (võid selle ka kopeerida ja kleepida):", EN to "Enter an emoji (copy and paste works too):"),
    "quickmark.hour"         to mapOf(ET to "Kell",              EN to "At"),
    "quickmark.pick_hour"    to mapOf(ET to "Vali tund",         EN to "Pick the hour"),
    "quickmark.hour_note"    to mapOf(
        ET to "Salvestub ainult täistund, minutid jäetakse välja.",
        EN to "Only the whole hour is saved; minutes are dropped."
    ),
    "diary.entry_for"       to mapOf(ET to "Sisestus:",                               EN to "Entry:"),
    "entry.author"          to mapOf(ET to "Sisestas:",                               EN to "Entered by:"),
    "entry.author.unknown"  to mapOf(ET to "teadmata",                                EN to "unknown"),
    "diary.person_chip.self"         to mapOf(ET to "sinu andmed",   EN to "your data"),
    "diary.person_chip.linked_child" to mapOf(ET to "seotud laps",   EN to "linked child"),
    "diary.person_chip.managed"      to mapOf(ET to "hallatav isik", EN to "managed person"),
    "diary.person_chip.selected"     to mapOf(ET to "valitud",       EN to "selected"),
    "diary.person_chip.not_selected" to mapOf(ET to "valimata",      EN to "not selected"),
    "allergen.level_info_button" to mapOf(ET to "Teave: sümptomi tugevus", EN to "About symptom strength"),
    "calendar.choose_month"      to mapOf(ET to "Vali kuu ja aasta",             EN to "Choose month and year"),
    "calendar.day.note_action"   to mapOf(ET to "Lisa või muuda märkust",        EN to "Add or edit note"),
    "calendar.day.mark_action"   to mapOf(ET to "Märgi päev",                    EN to "Mark day"),
    "calendar.day.open_note_action" to mapOf(ET to "Ava märkus",             EN to "Open note"),
    "calendar.day.note_only"     to mapOf(ET to "märkus, päevamärget pole",  EN to "note, no mark"),
    "calendar.day.unmark_action" to mapOf(ET to "Eemalda märge",                 EN to "Remove mark"),
    "symptom.strength_heading"   to mapOf(ET to "Sümptomi tugevus",              EN to "Symptom strength"),
    "diary.unified.title"        to mapOf(ET to "Päeva sisestus",                EN to "Day entry"),
    "diary.unified.marked_day"   to mapOf(ET to "Märgi päev kalendrisse",        EN to "Mark the day in the calendar"),
    "diary.unified.marked_day_hint" to mapOf(
        ET to "Kalendrisse tuleb märk, et sel päeval oli nähte.",
        EN to "The calendar shows that you had symptoms that day."
    ),
    "diary.unified.open_day"     to mapOf(ET to "Ava päeva sisestus",            EN to "Open day entry"),
    "diary.unified.course_hint"  to mapOf(
        ET to "Vali ravim ainult siis, kui lisad ravikuuri.",
        EN to "Pick a medication only to add a course."
    )
)
