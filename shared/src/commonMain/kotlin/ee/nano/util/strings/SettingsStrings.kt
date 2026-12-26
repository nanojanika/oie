package ee.nano.util.strings

import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET

internal val SettingsStrings = mapOf(
    "setup.welcome"         to mapOf(ET to "Tere tulemast!",            EN to "Welcome!"),
    "setup.subtitle"        to mapOf(ET to "Räägi meile natuke enda kohta.", EN to "Tell us a bit about yourself."),
    "setup.edit_profile"    to mapOf(ET to "Muuda profiili",             EN to "Edit profile"),
    "setup.edit_subtitle"   to mapOf(ET to "Muuda oma nime ja avatari.", EN to "Edit your name and avatar."),
    "setup.your_name"       to mapOf(ET to "Sinu nimi",                 EN to "Your name"),
    "setup.name_placeholder" to mapOf(ET to "nt. Mari",                 EN to "e.g. Mari"),
    "setup.choose_avatar"   to mapOf(ET to "Vali avatar",               EN to "Choose avatar"),
    "setup.role_question"   to mapOf(ET to "Kes sa oled?",              EN to "Who are you?"),
    "setup.role.child"      to mapOf(ET to "Laps",                      EN to "Child"),
    "setup.role.parent"     to mapOf(ET to "Vanem",                     EN to "Parent"),
    "setup.start_btn"       to mapOf(ET to "Alusta",                    EN to "Start"),
    "setup.save_btn"        to mapOf(ET to "Salvesta",                  EN to "Save"),
    "setup.cancel_btn"      to mapOf(ET to "Tühista",                   EN to "Cancel"),
    "setup.back"            to mapOf(ET to "Tagasi",                    EN to "Back"),
    "settings.title"             to mapOf(ET to "Seaded",                EN to "Settings"),
    "settings.setup_profile"     to mapOf(ET to "Seadista profiil",      EN to "Set up profile"),
    "settings.setup_profile_desc" to mapOf(
        ET to "Lisa nimi ja avatar, et jälgida sümptomeid ning sünkroonida andmeid.",
        EN to "Add a name and avatar to track symptoms and sync data."
    ),
    "settings.setup_btn"         to mapOf(ET to "Seadista",              EN to "Set up"),
    "settings.role.parent"       to mapOf(ET to "Vanem",                 EN to "Parent"),
    "settings.role.child"        to mapOf(ET to "Laps",                  EN to "Child"),
    "settings.edit_profile_cd"   to mapOf(ET to "Muuda profiili",        EN to "Edit profile"),
    "settings.firebase_warning"  to mapOf(
        ET to "Firebase pole saadaval. Lisa Firebase projekti seadistus, et sünkroonimine lubada.",
        EN to "Firebase is not available. Add Firebase project configuration to enable sync."
    ),
    "settings.firebase_warning_debug" to mapOf(
        ET to "Sünkroonimine on selles arendusversioonis välja lülitatud.",
        EN to "Sync is off in this debug build."
    ),
    "settings.share_with_parent" to mapOf(ET to "Jaga vanemaga",         EN to "Share with parent"),
    "settings.generate_code"     to mapOf(ET to "Genereeri jagamiskood", EN to "Generate sharing code"),
    "settings.share_code_btn"    to mapOf(ET to "Jaga koodi vanemaga",   EN to "Share code with parent"),
    "settings.anon.share_info"   to mapOf(
        ET to "Kui seadistad oma profiili lapseks, saad siin genereerida koodi, et jagada oma andmeid vanemaga.",
        EN to "If you set up your profile as a child, you can generate a code here to share your data with a parent."
    ),
    "settings.start_view"        to mapOf(ET to "Rakendus avaneb vaates", EN to "App opens in"),
    "settings.diary_tab"         to mapOf(ET to "Päevik avaneb vahekaardil", EN to "Diary opens on tab"),
    "settings.theme"             to mapOf(ET to "Teema",                 EN to "Theme"),
    "settings.theme_system"      to mapOf(ET to "Süsteem",               EN to "System"),
    "settings.theme_light"       to mapOf(ET to "Hele",                  EN to "Light"),
    "settings.theme_dark"        to mapOf(ET to "Tume",                  EN to "Dark"),
    "settings.my_children"       to mapOf(ET to "Minu lapsed",           EN to "My children"),
    "settings.add_child"         to mapOf(ET to "Lisa laps",             EN to "Add child"),
    "settings.no_children"       to mapOf(ET to "Ühtegi last pole veel seotud.", EN to "No children linked yet."),
    "settings.managed_persons"   to mapOf(ET to "Hallatavad isikud",     EN to "Managed persons"),
    "settings.managed_persons_desc" to mapOf(
        ET to "Lisa isikuid, kelle päevikut ja ravimeid pead sina (nt vanem pereliige ilma nutitelefonita). " +
            "Nende andmed sünkroonitakse sinu kontoga, kui oled võrgus; neil ei pea rakendust olema.",
        EN to "Add persons whose diary and medications you keep (e.g. an older family member without a smartphone). " +
            "Their data syncs with your account when you are online; they don't need the app."
    ),
    "settings.add_person"        to mapOf(ET to "Lisa isik",             EN to "Add person"),
    "settings.no_managed"        to mapOf(ET to "Ühtegi hallatavat isikut pole lisatud.", EN to "No managed persons added."),
    "settings.linked_parents"    to mapOf(ET to "Vanemad, kes näevad mu andmeid", EN to "Parents who see my data"),
    "settings.no_linked_parents" to mapOf(ET to "Ühtegi vanemat pole veel seotud.", EN to "No parents linked yet."),
    "settings.linked_parent_label" to mapOf(ET to "Vanem",                      EN to "Parent"),
    "settings.language"          to mapOf(ET to "Vaikimisi keel / Default language", EN to "Default language / Vaikimisi keel"),
    "settings.lang.et"           to mapOf(ET to "EE",                   EN to "EE"),
    "settings.lang.en"           to mapOf(ET to "EN",                   EN to "EN"),
    "settings.attribution.title"    to mapOf(ET to "Allikad",            EN to "Sources"),
    "settings.attribution.measured" to mapOf(ET to "Mõõdetud: ohuseire.ee", EN to "Measured: ohuseire.ee"),
    "settings.attribution.forecast" to mapOf(ET to "Prognoos: Open-Meteo (CC BY 4.0)", EN to "Forecast: Open-Meteo (CC BY 4.0)"),
    "settings.attribution.open_meteo_open" to mapOf(ET to "Ava open-meteo.com", EN to "Open open-meteo.com"),
    "settings.attribution.cams" to mapOf(
        ET to "Koostatud Copernicuse atmosfääriseire teenuse (Copernicus Atmosphere Monitoring Service) teabe põhjal {year}",
        EN to "Generated using Copernicus Atmosphere Monitoring Service information {year}"
    ),
    "sync.error.auth_failed" to mapOf(
        ET to "Sisselogimine ebaõnnestus. Kontrolli internetiühendust ja proovi uuesti.",
        EN to "Sign-in failed. Check your internet connection and try again."
    ),
    "sync.error.link_failed" to mapOf(
        ET to "Sidumine ebaõnnestus. Proovi uuesti.",
        EN to "Linking failed. Please try again."
    ),
    "sync.error.unlink_failed" to mapOf(
        ET to "Seose eemaldamine ebaõnnestus. Proovi uuesti.",
        EN to "Could not remove the link. Please try again."
    ),
    "sync.error.request_failed" to mapOf(
        ET to "Taotlust ei õnnestunud saata. Kontrolli internetiühendust ja proovi uuesti.",
        EN to "The request could not be sent. Check your internet connection and try again."
    ),
    "sync.error.decision_failed" to mapOf(
        ET to "Otsust ei õnnestunud saata. Kontrolli internetiühendust ja proovi uuesti.",
        EN to "The decision could not be sent. Check your internet connection and try again."
    ),
    "sync.error.already_linked" to mapOf(ET to "Laps on juba seotud.", EN to "This child is already linked."),
    "sync.error.code_generate_failed" to mapOf(
        ET to "Koodi genereerimine ebaõnnestus. Proovi uuesti.",
        EN to "Could not create a code. Please try again."
    ),
    "sync.error.code_not_found" to mapOf(
        ET to "Koodi ei leitud. Kontrolli ja proovi uuesti.",
        EN to "Code not found. Check it and try again."
    ),
    "sync.error.code_expired" to mapOf(
        ET to "Kood on aegunud. Palu uus kood.",
        EN to "This code has expired. Ask for a new one."
    ),
    "sync.error.code_invalid" to mapOf(ET to "Vigane kood. Proovi uuesti.", EN to "Invalid code. Please try again."),
    "sync.error.code_self" to mapOf(ET to "Sa ei saa iseennast lisada.", EN to "You cannot add yourself."),
    "sync.error.code_check_failed" to mapOf(
        ET to "Koodi kontrollimine ebaõnnestus. Proovi uuesti.",
        EN to "Could not check the code. Please try again."
    ),
    "sync.error.account_delete_failed" to mapOf(
        ET to "Konto kustutamine ebaõnnestus. Proovi uuesti.",
        EN to "Could not delete the account. Please try again."
    ),
    "sync.error.account_deleted_local_data_left" to mapOf(
        ET to "Konto kustutati, kuid osa andmeid jäi sellesse seadmesse. " +
            "Rakenduse järgmisel käivitamisel kustutatakse need koos kõigega, mis vahepeal lisad; rakenduse andmete tühjendamine kustutab need kohe.",
        EN to "The account was deleted, but some data was left on this device. " +
            "The app's next start removes it, with anything you add meanwhile; clearing the app's data removes it now."
    ),
    "sync.error.account_deleted_local_data_left_ios" to mapOf(
        ET to "Konto kustutati, kuid osa andmeid jäi sellesse seadmesse. " +
            "Rakenduse järgmisel käivitamisel kustutatakse need koos kõigega, mis vahepeal lisad; " +
            "rakenduse kustutamine ja uuesti paigaldamine kustutab need kohe.",
        EN to "The account was deleted, but some data was left on this device. " +
            "The app's next start removes it, with anything you add meanwhile; deleting the app and installing it again removes it now."
    ),
    "sync.error.dependent_create_failed" to mapOf(
        ET to "Isiku loomine ebaõnnestus. Proovi uuesti.",
        EN to "Could not add the person. Please try again."
    ),
    "sync.error.dependent_update_failed" to mapOf(
        ET to "Isiku muutmine ebaõnnestus. Proovi uuesti.",
        EN to "Could not change the person. Please try again."
    ),
    "sync.error.dependent_delete_failed" to mapOf(
        ET to "Isiku kustutamine ebaõnnestus. Proovi uuesti.",
        EN to "Could not delete the person. Please try again."
    ),
    "sync.error.dependent_local_delete_failed" to mapOf(
        ET to "Isiku kohalike andmete kustutamine ebaõnnestus.",
        EN to "Could not delete the person's data on this device."
    ),
    "settings.link_child_title"  to mapOf(ET to "Lisa laps",             EN to "Add child"),
    "settings.link_child_prompt" to mapOf(ET to "Sisesta lapse jagamiskood:", EN to "Enter child's sharing code:"),
    "settings.link_btn"          to mapOf(ET to "Seo",                   EN to "Link"),
    "settings.linking"           to mapOf(ET to "Last seotakse…",        EN to "Linking the child…"),
    "settings.update_child_link_title" to mapOf(ET to "Uuenda seost?",   EN to "Update relation?"),
    "settings.update_child_link_body" to mapOf(
        ET to "{child} on juba seotud. Kas soovid seose andmeid uuendada?",
        EN to "{child} is already linked. Do you want to update the relation details?"
    ),
    "settings.update_child_link_confirm" to mapOf(ET to "Uuenda",        EN to "Update"),
    "settings.add_managed_title" to mapOf(ET to "Lisa hallatav isik",    EN to "Add managed person"),
    "settings.edit_managed_title" to mapOf(ET to "Muuda hallatavat isikut", EN to "Edit managed person"),
    "settings.name_label"        to mapOf(ET to "Nimi",                  EN to "Name"),
    "settings.name_placeholder"  to mapOf(ET to "nt. Isa",               EN to "e.g. Dad"),
    "settings.choose_avatar"     to mapOf(ET to "Vali avatar",           EN to "Choose avatar"),
    "settings.sharing_code_label" to mapOf(ET to "Jagamiskood",          EN to "Sharing code"),
    "settings.sharing_code_desc" to mapOf(
        ET to "Anna see kood vanemale. Kood on ühe kasutuse jaoks.",
        EN to "Give this code to the parent. The code is for one-time use."
    ),
    "settings.copy_code"         to mapOf(ET to "Kopeeri",               EN to "Copy"),
    "settings.refresh_code"      to mapOf(ET to "Uuenda",                EN to "Refresh"),
    "settings.pairing_success"   to mapOf(ET to "Vanem lisas sind!",     EN to "Parent has added you!"),
    "settings.pairing_failed"    to mapOf(ET to "Ühendamine ebaõnnestus. Kas soovid uut koodi?", EN to "Connecting failed. Do you want a new code?"),
    "settings.pairing_expired"   to mapOf(ET to "Kood on aegunud.",      EN to "Code has expired."),
    "settings.pairing_generate_new" to mapOf(ET to "Genereeri uus kood", EN to "Generate new code"),
    "settings.managed_person_label" to mapOf(ET to "Hallatav isik",      EN to "Managed person"),
    "settings.remove"            to mapOf(ET to "Eemalda",               EN to "Remove"),
    "settings.delete_managed_title" to mapOf(ET to "Kustuta hallatav isik?", EN to "Delete managed person?"),
    "settings.delete_managed_body" to mapOf(
        ET to "Kas soovid isiku {name} kustutada? Kõik tema märked, päevikukanded ja ravimid kustutatakse jäädavalt.",
        EN to "Do you want to delete {name}? All of their marks, diary entries and medications will be deleted permanently."
    ),
    "settings.role.change_btn"     to mapOf(ET to "Muuda rolli vanemaks", EN to "Change role to Parent"),
    "settings.role.pending"        to mapOf(ET to "Ootab kinnitust",       EN to "Pending approval"),
    "settings.role.needs_parent"   to mapOf(ET to "Rolli muutmiseks seo end esmalt vanemaga.", EN to "Link with a parent first to request a role change."),
    "settings.role.denied_title"   to mapOf(ET to "Rolli taotlus tagasi lükatud", EN to "Role request denied"),
    "settings.role.denied_body"    to mapOf(
        ET to "Vanem lükkas sinu taotluse vanemaks saada tagasi. Võid hiljem uuesti taotleda.",
        EN to "A parent denied your request to become a parent. You can ask again later."
    ),
    "settings.role.request_title"  to mapOf(ET to "Rolli muutmise taotlus", EN to "Role change request"),
    "settings.role.request_body"   to mapOf(
        ET to "{name} soovib muuta oma rolli vanemaks. See eemaldab teievahelise seose.",
        EN to "{name} wants to change their role to Parent. This will remove the link between you."
    ),
    "settings.role.approve"        to mapOf(ET to "Kinnita",               EN to "Approve"),
    "settings.role.deny"           to mapOf(ET to "Lükka tagasi",           EN to "Deny"),
    "settings.role.change_title" to mapOf(ET to "Hakka lapsevanemaks?", EN to "Become a Parent?"),
    "settings.role.change_body" to mapOf(
        ET to "Sinu vanemale saadetakse kinnitamiseks päring. Kui see kinnitatakse, saad hallata oma peregruppi.",
        EN to "A request will be sent to your parent for approval. If approved, you will be able to manage your own family group."
    ),
    "settings.role.send_request_btn" to mapOf(ET to "Saada päring", EN to "Send Request"),
    "settings.account.delete_btn"  to mapOf(ET to "Kustuta konto",          EN to "Delete account"),
    "settings.account.delete_title" to mapOf(ET to "Kustuta konto?",         EN to "Delete account?"),
    "settings.account.delete_body" to mapOf(
        ET to "See kustutab jäädavalt kõik sinu andmed ja logib sind välja. Seda tegevust ei saa tagasi võtta.",
        EN to "This will permanently delete all your data and sign you out. This action cannot be undone."
    ),
    "settings.account.delete_confirm" to mapOf(ET to "Kustuta lõplikult",    EN to "Delete permanently"),
    "settings.account.deleting" to mapOf(ET to "Kontot kustutatakse…",       EN to "Deleting the account…"),
    "settings.account.delete_loading" to mapOf(
        ET to "Konto andmed laaditakse…",
        EN to "Loading the account's data…"
    ),
    "settings.account.delete_load_failed" to mapOf(
        ET to "Konto andmeid ei õnnestunud laadida, seega ei saa kontot praegu kustutada.",
        EN to "The account's data could not be loaded, so the account can't be deleted right now."
    ),
    "settings.account.delete_pending_approval" to mapOf(
        ET to "Konto kustutamine ootab vanema kinnitust.",
        EN to "Account deletion pending parent approval."
    ),
    "settings.account.delete_approved_title" to mapOf(
        ET to "Kustutamine kinnitatud",
        EN to "Deletion approved"
    ),
    "settings.unlink_child_title" to mapOf(ET to "Eemalda laps?", EN to "Remove child?"),
    "settings.unlink_child_body" to mapOf(
        ET to "Kas soovid eemaldada seose kasutajaga {name}? Sa ei näe enam tema andmeid ja selles seadmes olev koopia neist kustutatakse. " +
            "Tema konto ja tema enda andmed jäävad alles.",
        EN to "Do you want to remove the link with {name}? You will no longer see their data, and this device's copy of it is deleted. " +
            "Their account and their own data stay."
    ),
    "settings.unlink_child_no_data_body" to mapOf(
        ET to "Kas soovid eemaldada seose kasutajaga {name}? Selles seadmes pole tema andmeid. Tema konto ja tema enda andmed jäävad alles.",
        EN to "Do you want to remove the link with {name}? This device holds none of their data. Their account and their own data stay."
    ),
    "settings.unlink_child_confirm" to mapOf(ET to "Eemalda seos", EN to "Remove link"),
    "settings.account.delete_approved_body" to mapOf(
        ET to "Sinu vanem on konto kustutamise kinnitanud. Võid nüüd konto lõplikult kustutada.",
        EN to "Your parent has approved the account deletion. You can now delete your account permanently."
    ),
    "settings.account.parent_removed_title" to mapOf(ET to "Seos eemaldatud", EN to "Link removed"),
    "settings.account.parent_removed_body" to mapOf(
        ET to "Vanem on sinuga seotud konto eemaldanud.",
        EN to "A parent has removed the link to your account."
    ),
    "settings.account.inactive_status" to mapOf(ET to "Konto on deaktiveeritud", EN to "Account is deactivated"),
    "settings.account.inactive_msg" to mapOf(
        ET to "See konto on ootel ja andmete muutmine pole lubatud.",
        EN to "This account is inactive and data modification is not allowed."
    ),
    "settings.account.disconnect_confirm_body" to mapOf(
        ET to "Konto kustutamiseks pead esmalt seose vanemaga katkestama. Kas saata päring?",
        EN to "To delete your account, you must first disconnect from your parent. Send request?"
    ),
    "settings.account.disconnect_btn" to mapOf(ET to "Saada päring", EN to "Send request"),
    "catalog.medications_section" to mapOf(ET to "Ravimid",                    EN to "Medications"),
    "catalog.symptoms_section"    to mapOf(ET to "Sümptomid",                   EN to "Symptoms"),
    "catalog.add_medication"      to mapOf(ET to "+ Lisa ravim",                EN to "+ Add medication"),
    "catalog.add_symptom"         to mapOf(ET to "+ Lisa sümptom",              EN to "+ Add symptom"),
    "catalog.edit_medication"     to mapOf(ET to "Muuda ravimit",               EN to "Edit medication"),
    "catalog.edit_symptom"        to mapOf(ET to "Muuda sümptomit",             EN to "Edit symptom"),
    "catalog.delete_med_title"    to mapOf(ET to "Kustuta ravim?",              EN to "Delete medication?"),
    "catalog.delete_med_body"     to mapOf(
        ET to "Kustutamine eemaldab ka kõik selle ravimiga seotud ravimikuurid ja meeldetuletused.",
        EN to "Deleting will also remove all medication courses and reminders linked to this medicine."
    ),
    "catalog.delete_sym_title"    to mapOf(ET to "Kustuta sümptom?",            EN to "Delete symptom?"),
    "catalog.delete_sym_body"     to mapOf(
        ET to "Kustutamine eemaldab selle sümptomi kõigist päevikusissekannetest, ka varasematest. " +
            "Tühjaks jäänud sissekanne jääb alles ja loetakse endiselt sümptomipäevaks.",
        EN to "Deleting removes this symptom from every diary entry, past ones included. " +
            "An entry left empty stays and still counts as a symptom day."
    ),
    "catalog.predefined"          to mapOf(ET to "Vaikimisi",                   EN to "Predefined"),
    "catalog.no_medications"      to mapOf(ET to "Ravimeid pole lisatud.",       EN to "No medications added."),
    "catalog.no_symptoms"         to mapOf(ET to "Sümptomeid pole lisatud.",     EN to "No symptoms added."),
    "settings.lang.et_name" to mapOf(ET to "Eesti",   EN to "Eesti"),
    "settings.lang.en_name" to mapOf(ET to "English", EN to "English"),
    "settings.study_variant"      to mapOf(ET to "Uuringu variant",             EN to "Study variant"),
    "settings.study_variant.a"    to mapOf(ET to "A – praegune päevik",         EN to "A – current diary"),
    "settings.study_variant.b"    to mapOf(ET to "B – ühtne sisestusvorm",      EN to "B – unified entry form"),
    "settings.study_variant.hint" to mapOf(
        ET to "Ainult silumisehitises. Vahetus sulgeb avatud päevikuvormid salvestamata.",
        EN to "Debug builds only. Switching closes open diary forms without saving."
    )
)
