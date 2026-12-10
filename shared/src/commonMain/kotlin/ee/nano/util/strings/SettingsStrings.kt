package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val SettingsStrings = mapOf(
    "setup.welcome"         to mapOf(AppLanguage.ET to "Tere tulemast!",            AppLanguage.EN to "Welcome!"),
    "setup.subtitle"        to mapOf(AppLanguage.ET to "Räägi meile natuke enda kohta.", AppLanguage.EN to "Tell us a bit about yourself."),
    "setup.edit_profile"    to mapOf(AppLanguage.ET to "Muuda profiili",             AppLanguage.EN to "Edit profile"),
    "setup.edit_subtitle"   to mapOf(AppLanguage.ET to "Muuda oma nime ja avatari.", AppLanguage.EN to "Edit your name and avatar."),
    "setup.your_name"       to mapOf(AppLanguage.ET to "Sinu nimi",                 AppLanguage.EN to "Your name"),
    "setup.name_placeholder" to mapOf(AppLanguage.ET to "nt. Mari",                 AppLanguage.EN to "e.g. Mari"),
    "setup.choose_avatar"   to mapOf(AppLanguage.ET to "Vali avatar",               AppLanguage.EN to "Choose avatar"),
    "setup.role_question"   to mapOf(AppLanguage.ET to "Kes sa oled?",              AppLanguage.EN to "Who are you?"),
    "setup.role.child"      to mapOf(AppLanguage.ET to "Laps",                      AppLanguage.EN to "Child"),
    "setup.role.parent"     to mapOf(AppLanguage.ET to "Vanem",                     AppLanguage.EN to "Parent"),
    "setup.start_btn"       to mapOf(AppLanguage.ET to "Alusta",                    AppLanguage.EN to "Start"),
    "setup.save_btn"        to mapOf(AppLanguage.ET to "Salvesta",                  AppLanguage.EN to "Save"),
    "setup.cancel_btn"      to mapOf(AppLanguage.ET to "Tühista",                   AppLanguage.EN to "Cancel"),
    "setup.back"            to mapOf(AppLanguage.ET to "Tagasi",                    AppLanguage.EN to "Back"),
    "settings.title"             to mapOf(AppLanguage.ET to "Seaded",                AppLanguage.EN to "Settings"),
    "settings.setup_profile"     to mapOf(AppLanguage.ET to "Seadista profiil",      AppLanguage.EN to "Set up profile"),
    "settings.setup_profile_desc" to mapOf(
        AppLanguage.ET to "Lisa nimi ja avatar, et jälgida sümptomeid ning sünkroonida andmeid.",
        AppLanguage.EN to "Add a name and avatar to track symptoms and sync data."
    ),
    "settings.setup_btn"         to mapOf(AppLanguage.ET to "Seadista",              AppLanguage.EN to "Set up"),
    "settings.role.parent"       to mapOf(AppLanguage.ET to "Vanem",                 AppLanguage.EN to "Parent"),
    "settings.role.child"        to mapOf(AppLanguage.ET to "Laps",                  AppLanguage.EN to "Child"),
    "settings.edit_profile_cd"   to mapOf(AppLanguage.ET to "Muuda profiili",        AppLanguage.EN to "Edit profile"),
    "settings.firebase_warning"  to mapOf(
        AppLanguage.ET to "Firebase pole saadaval. Lisa Firebase projekti seadistus, et sünkroonimine lubada.",
        AppLanguage.EN to "Firebase is not available. Add Firebase project configuration to enable sync."
    ),
    "settings.firebase_warning_debug" to mapOf(
        AppLanguage.ET to "Sünkroonimine on selles arendusversioonis välja lülitatud.",
        AppLanguage.EN to "Sync is off in this debug build."
    ),
    "settings.share_with_parent" to mapOf(AppLanguage.ET to "Jaga vanemaga",         AppLanguage.EN to "Share with parent"),
    "settings.generate_code"     to mapOf(AppLanguage.ET to "Genereeri jagamiskood", AppLanguage.EN to "Generate sharing code"),
    "settings.share_code_btn"    to mapOf(AppLanguage.ET to "Jaga koodi vanemaga",   AppLanguage.EN to "Share code with parent"),
    "settings.anon.share_info"   to mapOf(
        AppLanguage.ET to "Kui seadistad oma profiili lapseks, saad siin genereerida koodi, et jagada oma andmeid vanemaga.",
        AppLanguage.EN to "If you set up your profile as a child, you can generate a code here to share your data with a parent."
    ),
    "settings.default_view"      to mapOf(AppLanguage.ET to "Vali avavaade",       AppLanguage.EN to "Choose home view"),
    "settings.default_symptom"   to mapOf(AppLanguage.ET to "Päevamärge",     AppLanguage.EN to "Marked day"),
    "settings.default_allergy"   to mapOf(AppLanguage.ET to "Sümptom",               AppLanguage.EN to "Symptom"),
    "settings.default_pollen"    to mapOf(AppLanguage.ET to "Õietolm",               AppLanguage.EN to "Pollen"),
    "settings.theme"             to mapOf(AppLanguage.ET to "Teema",                 AppLanguage.EN to "Theme"),
    "settings.theme_system"      to mapOf(AppLanguage.ET to "Süsteem",               AppLanguage.EN to "System"),
    "settings.theme_light"       to mapOf(AppLanguage.ET to "Hele",                  AppLanguage.EN to "Light"),
    "settings.theme_dark"        to mapOf(AppLanguage.ET to "Tume",                  AppLanguage.EN to "Dark"),
    "settings.my_children"       to mapOf(AppLanguage.ET to "Minu lapsed",           AppLanguage.EN to "My children"),
    "settings.add_child"         to mapOf(AppLanguage.ET to "Lisa laps",             AppLanguage.EN to "Add child"),
    "settings.no_children"       to mapOf(AppLanguage.ET to "Ühtegi last pole veel seotud.", AppLanguage.EN to "No children linked yet."),
    "settings.managed_persons"   to mapOf(AppLanguage.ET to "Hallatavad isikud",     AppLanguage.EN to "Managed persons"),
    "settings.managed_persons_desc" to mapOf(
        AppLanguage.ET to "Lisa isikuid, kelle päevikut ja ravimeid pead sina (nt vanem pereliige ilma nutitelefonita). " +
            "Nende andmed sünkroonitakse sinu kontoga, kui oled võrgus; neil ei pea rakendust olema.",
        AppLanguage.EN to "Add persons whose diary and medications you keep (e.g. an older family member without a smartphone). " +
            "Their data syncs with your account when you are online; they don't need the app."
    ),
    "settings.add_person"        to mapOf(AppLanguage.ET to "Lisa isik",             AppLanguage.EN to "Add person"),
    "settings.no_managed"        to mapOf(AppLanguage.ET to "Ühtegi hallatavat isikut pole lisatud.", AppLanguage.EN to "No managed persons added."),
    "settings.linked_parents"    to mapOf(AppLanguage.ET to "Vanemad, kes näevad mu andmeid", AppLanguage.EN to "Parents who see my data"),
    "settings.no_linked_parents" to mapOf(AppLanguage.ET to "Ühtegi vanemat pole veel seotud.", AppLanguage.EN to "No parents linked yet."),
    "settings.linked_parent_label" to mapOf(AppLanguage.ET to "Vanem",                      AppLanguage.EN to "Parent"),
    "settings.language"          to mapOf(AppLanguage.ET to "Vaikimisi keel / Default language", AppLanguage.EN to "Default language / Vaikimisi keel"),
    "settings.lang.et"           to mapOf(AppLanguage.ET to "EE",                   AppLanguage.EN to "EE"),
    "settings.lang.en"           to mapOf(AppLanguage.ET to "EN",                   AppLanguage.EN to "EN"),
    "settings.attribution.title"    to mapOf(AppLanguage.ET to "Allikad",            AppLanguage.EN to "Sources"),
    "settings.attribution.measured" to mapOf(AppLanguage.ET to "Mõõdetud: ohuseire.ee", AppLanguage.EN to "Measured: ohuseire.ee"),
    "settings.attribution.forecast" to mapOf(AppLanguage.ET to "Prognoos: Open-Meteo (CC BY 4.0)", AppLanguage.EN to "Forecast: Open-Meteo (CC BY 4.0)"),
    "settings.attribution.open_meteo_open" to mapOf(AppLanguage.ET to "Ava open-meteo.com", AppLanguage.EN to "Open open-meteo.com"),
    "settings.attribution.cams" to mapOf(
        AppLanguage.ET to "Koostatud Copernicuse atmosfääriseire teenuse (Copernicus Atmosphere Monitoring Service) teabe põhjal {year}",
        AppLanguage.EN to "Generated using Copernicus Atmosphere Monitoring Service information {year}"
    ),
    "sync.error.auth_failed" to mapOf(
        AppLanguage.ET to "Sisselogimine ebaõnnestus. Kontrolli internetiühendust ja proovi uuesti.",
        AppLanguage.EN to "Sign-in failed. Check your internet connection and try again."
    ),
    "sync.error.link_failed" to mapOf(
        AppLanguage.ET to "Sidumine ebaõnnestus. Proovi uuesti.",
        AppLanguage.EN to "Linking failed. Please try again."
    ),
    "sync.error.unlink_failed" to mapOf(
        AppLanguage.ET to "Seose eemaldamine ebaõnnestus. Proovi uuesti.",
        AppLanguage.EN to "Could not remove the link. Please try again."
    ),
    "sync.error.request_failed" to mapOf(
        AppLanguage.ET to "Taotlust ei õnnestunud saata. Kontrolli internetiühendust ja proovi uuesti.",
        AppLanguage.EN to "The request could not be sent. Check your internet connection and try again."
    ),
    "sync.error.decision_failed" to mapOf(
        AppLanguage.ET to "Otsust ei õnnestunud saata. Kontrolli internetiühendust ja proovi uuesti.",
        AppLanguage.EN to "The decision could not be sent. Check your internet connection and try again."
    ),
    "sync.error.already_linked" to mapOf(AppLanguage.ET to "Laps on juba seotud.", AppLanguage.EN to "This child is already linked."),
    "sync.error.code_generate_failed" to mapOf(
        AppLanguage.ET to "Koodi genereerimine ebaõnnestus. Proovi uuesti.",
        AppLanguage.EN to "Could not create a code. Please try again."
    ),
    "sync.error.code_not_found" to mapOf(
        AppLanguage.ET to "Koodi ei leitud. Kontrolli ja proovi uuesti.",
        AppLanguage.EN to "Code not found. Check it and try again."
    ),
    "sync.error.code_expired" to mapOf(
        AppLanguage.ET to "Kood on aegunud. Palu uus kood.",
        AppLanguage.EN to "This code has expired. Ask for a new one."
    ),
    "sync.error.code_invalid" to mapOf(AppLanguage.ET to "Vigane kood. Proovi uuesti.", AppLanguage.EN to "Invalid code. Please try again."),
    "sync.error.code_self" to mapOf(AppLanguage.ET to "Sa ei saa iseennast lisada.", AppLanguage.EN to "You cannot add yourself."),
    "sync.error.code_check_failed" to mapOf(
        AppLanguage.ET to "Koodi kontrollimine ebaõnnestus. Proovi uuesti.",
        AppLanguage.EN to "Could not check the code. Please try again."
    ),
    "sync.error.account_delete_failed" to mapOf(
        AppLanguage.ET to "Konto kustutamine ebaõnnestus. Proovi uuesti.",
        AppLanguage.EN to "Could not delete the account. Please try again."
    ),
    "sync.error.account_deleted_local_data_left" to mapOf(
        AppLanguage.ET to "Konto kustutati, kuid osa andmeid jäi sellesse seadmesse. " +
            "Rakenduse järgmisel käivitamisel kustutatakse need koos kõigega, mis vahepeal lisad; rakenduse andmete tühjendamine kustutab need kohe.",
        AppLanguage.EN to "The account was deleted, but some data was left on this device. " +
            "The app's next start removes it, with anything you add meanwhile; clearing the app's data removes it now."
    ),
    "sync.error.account_deleted_local_data_left_ios" to mapOf(
        AppLanguage.ET to "Konto kustutati, kuid osa andmeid jäi sellesse seadmesse. " +
            "Rakenduse järgmisel käivitamisel kustutatakse need koos kõigega, mis vahepeal lisad; " +
            "rakenduse kustutamine ja uuesti paigaldamine kustutab need kohe.",
        AppLanguage.EN to "The account was deleted, but some data was left on this device. " +
            "The app's next start removes it, with anything you add meanwhile; deleting the app and installing it again removes it now."
    ),
    "sync.error.dependent_create_failed" to mapOf(
        AppLanguage.ET to "Isiku loomine ebaõnnestus. Proovi uuesti.",
        AppLanguage.EN to "Could not add the person. Please try again."
    ),
    "sync.error.dependent_update_failed" to mapOf(
        AppLanguage.ET to "Isiku muutmine ebaõnnestus. Proovi uuesti.",
        AppLanguage.EN to "Could not change the person. Please try again."
    ),
    "sync.error.dependent_delete_failed" to mapOf(
        AppLanguage.ET to "Isiku kustutamine ebaõnnestus. Proovi uuesti.",
        AppLanguage.EN to "Could not delete the person. Please try again."
    ),
    "sync.error.dependent_local_delete_failed" to mapOf(
        AppLanguage.ET to "Isiku kohalike andmete kustutamine ebaõnnestus.",
        AppLanguage.EN to "Could not delete the person's data on this device."
    ),
    "settings.link_child_title"  to mapOf(AppLanguage.ET to "Lisa laps",             AppLanguage.EN to "Add child"),
    "settings.link_child_prompt" to mapOf(AppLanguage.ET to "Sisesta lapse jagamiskood:", AppLanguage.EN to "Enter child's sharing code:"),
    "settings.link_btn"          to mapOf(AppLanguage.ET to "Seo",                   AppLanguage.EN to "Link"),
    "settings.linking"           to mapOf(AppLanguage.ET to "Last seotakse…",        AppLanguage.EN to "Linking the child…"),
    "settings.update_child_link_title" to mapOf(AppLanguage.ET to "Uuenda seost?",   AppLanguage.EN to "Update relation?"),
    "settings.update_child_link_body" to mapOf(
        AppLanguage.ET to "{child} on juba seotud. Kas soovid seose andmeid uuendada?",
        AppLanguage.EN to "{child} is already linked. Do you want to update the relation details?"
    ),
    "settings.update_child_link_confirm" to mapOf(AppLanguage.ET to "Uuenda",        AppLanguage.EN to "Update"),
    "settings.add_managed_title" to mapOf(AppLanguage.ET to "Lisa hallatav isik",    AppLanguage.EN to "Add managed person"),
    "settings.edit_managed_title" to mapOf(AppLanguage.ET to "Muuda hallatavat isikut", AppLanguage.EN to "Edit managed person"),
    "settings.name_label"        to mapOf(AppLanguage.ET to "Nimi",                  AppLanguage.EN to "Name"),
    "settings.name_placeholder"  to mapOf(AppLanguage.ET to "nt. Isa",               AppLanguage.EN to "e.g. Dad"),
    "settings.choose_avatar"     to mapOf(AppLanguage.ET to "Vali avatar",           AppLanguage.EN to "Choose avatar"),
    "settings.sharing_code_label" to mapOf(AppLanguage.ET to "Jagamiskood",          AppLanguage.EN to "Sharing code"),
    "settings.sharing_code_desc" to mapOf(
        AppLanguage.ET to "Anna see kood vanemale. Kood on ühe kasutuse jaoks.",
        AppLanguage.EN to "Give this code to the parent. The code is for one-time use."
    ),
    "settings.copy_code"         to mapOf(AppLanguage.ET to "Kopeeri",               AppLanguage.EN to "Copy"),
    "settings.refresh_code"      to mapOf(AppLanguage.ET to "Uuenda",                AppLanguage.EN to "Refresh"),
    "settings.pairing_success"   to mapOf(AppLanguage.ET to "Vanem lisas sind!",     AppLanguage.EN to "Parent has added you!"),
    "settings.pairing_failed"    to mapOf(AppLanguage.ET to "Ühendamine ebaõnnestus. Kas soovid uut koodi?", AppLanguage.EN to "Connecting failed. Do you want a new code?"),
    "settings.pairing_expired"   to mapOf(AppLanguage.ET to "Kood on aegunud.",      AppLanguage.EN to "Code has expired."),
    "settings.pairing_generate_new" to mapOf(AppLanguage.ET to "Genereeri uus kood", AppLanguage.EN to "Generate new code"),
    "settings.managed_person_label" to mapOf(AppLanguage.ET to "Hallatav isik",      AppLanguage.EN to "Managed person"),
    "settings.remove"            to mapOf(AppLanguage.ET to "Eemalda",               AppLanguage.EN to "Remove"),
    "settings.delete_managed_title" to mapOf(AppLanguage.ET to "Kustuta hallatav isik?", AppLanguage.EN to "Delete managed person?"),
    "settings.delete_managed_body" to mapOf(
        AppLanguage.ET to "Kas soovid isiku {name} kustutada? Kõik tema märked, päevikukanded ja ravimid kustutatakse jäädavalt.",
        AppLanguage.EN to "Do you want to delete {name}? All of their marks, diary entries and medications will be deleted permanently."
    ),
    "settings.role.change_btn"     to mapOf(AppLanguage.ET to "Muuda rolli vanemaks", AppLanguage.EN to "Change role to Parent"),
    "settings.role.pending"        to mapOf(AppLanguage.ET to "Ootab kinnitust",       AppLanguage.EN to "Pending approval"),
    "settings.role.needs_parent"   to mapOf(AppLanguage.ET to "Rolli muutmiseks seo end esmalt vanemaga.", AppLanguage.EN to "Link with a parent first to request a role change."),
    "settings.role.denied_title"   to mapOf(AppLanguage.ET to "Rolli taotlus tagasi lükatud", AppLanguage.EN to "Role request denied"),
    "settings.role.denied_body"    to mapOf(AppLanguage.ET to "Vanem lükkas sinu taotluse vanemaks saada tagasi. Võid hiljem uuesti taotleda.", AppLanguage.EN to "A parent denied your request to become a parent. You can ask again later."),
    "settings.role.request_title"  to mapOf(AppLanguage.ET to "Rolli muutmise taotlus", AppLanguage.EN to "Role change request"),
    "settings.role.request_body"   to mapOf(
        AppLanguage.ET to "{name} soovib muuta oma rolli vanemaks. See eemaldab teievahelise seose.",
        AppLanguage.EN to "{name} wants to change their role to Parent. This will remove the link between you."
    ),
    "settings.role.approve"        to mapOf(AppLanguage.ET to "Kinnita",               AppLanguage.EN to "Approve"),
    "settings.role.deny"           to mapOf(AppLanguage.ET to "Lükka tagasi",           AppLanguage.EN to "Deny"),
    "settings.role.change_title" to mapOf(AppLanguage.ET to "Hakka lapsevanemaks?", AppLanguage.EN to "Become a Parent?"),
    "settings.role.change_body" to mapOf(AppLanguage.ET to "Sinu vanemale saadetakse kinnitamiseks päring. Kui see kinnitatakse, saad hallata oma peregruppi.", AppLanguage.EN to "A request will be sent to your parent for approval. If approved, you will be able to manage your own family group."),
    "settings.role.send_request_btn" to mapOf(AppLanguage.ET to "Saada päring", AppLanguage.EN to "Send Request"),
    "settings.account.delete_btn"  to mapOf(AppLanguage.ET to "Kustuta konto",          AppLanguage.EN to "Delete account"),
    "settings.account.delete_title" to mapOf(AppLanguage.ET to "Kustuta konto?",         AppLanguage.EN to "Delete account?"),
    "settings.account.delete_body" to mapOf(
        AppLanguage.ET to "See kustutab jäädavalt kõik sinu andmed ja logib sind välja. Seda tegevust ei saa tagasi võtta.",
        AppLanguage.EN to "This will permanently delete all your data and sign you out. This action cannot be undone."
    ),
    "settings.account.delete_confirm" to mapOf(AppLanguage.ET to "Kustuta lõplikult",    AppLanguage.EN to "Delete permanently"),
    "settings.account.deleting" to mapOf(AppLanguage.ET to "Kontot kustutatakse…",       AppLanguage.EN to "Deleting the account…"),
    "settings.account.delete_loading" to mapOf(
        AppLanguage.ET to "Konto andmed laaditakse…",
        AppLanguage.EN to "Loading the account's data…"
    ),
    "settings.account.delete_load_failed" to mapOf(
        AppLanguage.ET to "Konto andmeid ei õnnestunud laadida, seega ei saa kontot praegu kustutada.",
        AppLanguage.EN to "The account's data could not be loaded, so the account can't be deleted right now."
    ),
    "settings.account.delete_pending_approval" to mapOf(
        AppLanguage.ET to "Konto kustutamine ootab vanema kinnitust.",
        AppLanguage.EN to "Account deletion pending parent approval."
    ),
    "settings.account.delete_approved_title" to mapOf(
        AppLanguage.ET to "Kustutamine kinnitatud",
        AppLanguage.EN to "Deletion approved"
    ),
    "settings.unlink_child_title" to mapOf(AppLanguage.ET to "Eemalda laps?", AppLanguage.EN to "Remove child?"),
    "settings.unlink_child_body" to mapOf(
        AppLanguage.ET to "Kas soovid eemaldada seose kasutajaga {name}? Sa ei näe enam tema andmeid ja selles seadmes olev koopia neist kustutatakse. " +
            "Tema konto ja tema enda andmed jäävad alles.",
        AppLanguage.EN to "Do you want to remove the link with {name}? You will no longer see their data, and this device's copy of it is deleted. " +
            "Their account and their own data stay."
    ),
    "settings.unlink_child_no_data_body" to mapOf(
        AppLanguage.ET to "Kas soovid eemaldada seose kasutajaga {name}? Selles seadmes pole tema andmeid. Tema konto ja tema enda andmed jäävad alles.",
        AppLanguage.EN to "Do you want to remove the link with {name}? This device holds none of their data. Their account and their own data stay."
    ),
    "settings.unlink_child_confirm" to mapOf(AppLanguage.ET to "Eemalda seos", AppLanguage.EN to "Remove link"),
    "settings.account.delete_approved_body" to mapOf(
        AppLanguage.ET to "Sinu vanem on konto kustutamise kinnitanud. Võid nüüd konto lõplikult kustutada.",
        AppLanguage.EN to "Your parent has approved the account deletion. You can now delete your account permanently."
    ),
    "settings.account.parent_removed_title" to mapOf(AppLanguage.ET to "Seos eemaldatud", AppLanguage.EN to "Link removed"),
    "settings.account.parent_removed_body" to mapOf(
        AppLanguage.ET to "Vanem on sinuga seotud konto eemaldanud.",
        AppLanguage.EN to "A parent has removed the link to your account."
    ),
    "settings.account.inactive_status" to mapOf(AppLanguage.ET to "Konto on deaktiveeritud", AppLanguage.EN to "Account is deactivated"),
    "settings.account.inactive_msg" to mapOf(
        AppLanguage.ET to "See konto on ootel ja andmete muutmine pole lubatud.",
        AppLanguage.EN to "This account is inactive and data modification is not allowed."
    ),
    "settings.account.disconnect_confirm_body" to mapOf(
        AppLanguage.ET to "Konto kustutamiseks pead esmalt seose vanemaga katkestama. Kas saata päring?",
        AppLanguage.EN to "To delete your account, you must first disconnect from your parent. Send request?"
    ),
    "settings.account.disconnect_btn" to mapOf(AppLanguage.ET to "Saada päring", AppLanguage.EN to "Send request"),
    "catalog.medications_section" to mapOf(AppLanguage.ET to "Ravimid",                    AppLanguage.EN to "Medications"),
    "catalog.symptoms_section"    to mapOf(AppLanguage.ET to "Sümptomid",                   AppLanguage.EN to "Symptoms"),
    "catalog.add_medication"      to mapOf(AppLanguage.ET to "+ Lisa ravim",                AppLanguage.EN to "+ Add medication"),
    "catalog.add_symptom"         to mapOf(AppLanguage.ET to "+ Lisa sümptom",              AppLanguage.EN to "+ Add symptom"),
    "catalog.edit_medication"     to mapOf(AppLanguage.ET to "Muuda ravimit",               AppLanguage.EN to "Edit medication"),
    "catalog.edit_symptom"        to mapOf(AppLanguage.ET to "Muuda sümptomit",             AppLanguage.EN to "Edit symptom"),
    "catalog.delete_med_title"    to mapOf(AppLanguage.ET to "Kustuta ravim?",              AppLanguage.EN to "Delete medication?"),
    "catalog.delete_med_body"     to mapOf(
        AppLanguage.ET to "Kustutamine eemaldab ka kõik selle ravimiga seotud ravimikuurid ja meeldetuletused.",
        AppLanguage.EN to "Deleting will also remove all medication courses and reminders linked to this medicine."
    ),
    "catalog.delete_sym_title"    to mapOf(AppLanguage.ET to "Kustuta sümptom?",            AppLanguage.EN to "Delete symptom?"),
    "catalog.delete_sym_body"     to mapOf(
        AppLanguage.ET to "Kustutamine eemaldab selle sümptomi kõigist päevikusissekannetest, ka varasematest. " +
            "Tühjaks jäänud sissekanne jääb alles ja loetakse endiselt sümptomipäevaks.",
        AppLanguage.EN to "Deleting removes this symptom from every diary entry, past ones included. " +
            "An entry left empty stays and still counts as a symptom day."
    ),
    "catalog.predefined"          to mapOf(AppLanguage.ET to "Vaikimisi",                   AppLanguage.EN to "Predefined"),
    "catalog.no_medications"      to mapOf(AppLanguage.ET to "Ravimeid pole lisatud.",       AppLanguage.EN to "No medications added."),
    "catalog.no_symptoms"         to mapOf(AppLanguage.ET to "Sümptomeid pole lisatud.",     AppLanguage.EN to "No symptoms added."),
    "settings.lang.et_name" to mapOf(AppLanguage.ET to "Eesti",   AppLanguage.EN to "Eesti"),
    "settings.lang.en_name" to mapOf(AppLanguage.ET to "English", AppLanguage.EN to "English"),
    "settings.study_variant"      to mapOf(AppLanguage.ET to "Uuringu variant",             AppLanguage.EN to "Study variant"),
    "settings.study_variant.a"    to mapOf(AppLanguage.ET to "A – praegune päevik",         AppLanguage.EN to "A – current diary"),
    "settings.study_variant.b"    to mapOf(AppLanguage.ET to "B – ühtne sisestusvorm",      AppLanguage.EN to "B – unified entry form"),
    "settings.study_variant.hint" to mapOf(
        AppLanguage.ET to "Ainult silumisehitises. Vahetus sulgeb avatud päevikuvormid salvestamata.",
        AppLanguage.EN to "Debug builds only. Switching closes open diary forms without saving."
    )
)
