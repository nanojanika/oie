package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val NotificationStrings = mapOf(
    "notif.med_channel_name" to mapOf(AppLanguage.ET to "Ravimi meeldetuletused",    AppLanguage.EN to "Medication reminders"),
    "notif.med_channel_desc" to mapOf(AppLanguage.ET to "Meeldetuletused planeeritud ravimite võtmiseks", AppLanguage.EN to "Reminders for scheduled medications"),
    "notif.system_channel_name" to mapOf(AppLanguage.ET to "Konto ja seoste muudatused", AppLanguage.EN to "Account and link changes"),
    "notif.system_channel_desc" to mapOf(AppLanguage.ET to "Teated rollitaotluste, konto kustutamise ja seoste kohta", AppLanguage.EN to "Notices about role requests, account deletion and links"),
    "notif.med_default_name" to mapOf(AppLanguage.ET to "Ravim",              AppLanguage.EN to "Medication"),
    "notif.med_body_default" to mapOf(AppLanguage.ET to "Aeg ravimit võtta",  AppLanguage.EN to "Time to take medication"),
    "notif.med_taken_btn"    to mapOf(AppLanguage.ET to "Võetud",             AppLanguage.EN to "Taken"),
    "notif.med_public_title" to mapOf(AppLanguage.ET to "Ravimi meeldetuletus", AppLanguage.EN to "Medication reminder"),
    "notif.db_update_title"  to mapOf(AppLanguage.ET to "Päeviku andmebaas vajab uuendust", AppLanguage.EN to "The diary database needs an update"),
    "notif.db_update_body"   to mapOf(
        AppLanguage.ET to "Päevikut ei saa avada, sest rakendus vajab uuendust. Uuenda rakendus, et päevik ja meeldetuletused jälle töötaksid.",
        AppLanguage.EN to "The diary can't be opened because the app needs an update. Update the app so that the diary and reminders work again."
    ),
    "notif.role_request_title" to mapOf(AppLanguage.ET to "Uus rolli taotlus",          AppLanguage.EN to "New role request"),
    "notif.role_request_body"  to mapOf(AppLanguage.ET to "{name} soovib saada vanemaks.", AppLanguage.EN to "{name} wants to become a parent."),
    "notif.delete_request_title" to mapOf(AppLanguage.ET to "Konto kustutamise päring", AppLanguage.EN to "Account deletion request"),
    "notif.delete_request_body"  to mapOf(AppLanguage.ET to "{name} soovib oma konto kustutada.", AppLanguage.EN to "{name} wants to delete their account."),
    "notif.delete_approved_title" to mapOf(AppLanguage.ET to "Kustutamine kinnitatud", AppLanguage.EN to "Deletion approved"),
    "notif.delete_approved_body"  to mapOf(AppLanguage.ET to "Sinu konto kustutamise päring on kinnitatud.", AppLanguage.EN to "Your account deletion request has been approved."),
    "notif.child_deletion_title" to mapOf(AppLanguage.ET to "Lapse konto kustutamine", AppLanguage.EN to "Child account deletion"),
    "notif.child_deletion_body"  to mapOf(AppLanguage.ET to "{name} konto kustutamine on kinnitatud.", AppLanguage.EN to "{name}'s account deletion has been approved."),
    "notif.removal_title" to mapOf(AppLanguage.ET to "Seos eemaldatud", AppLanguage.EN to "Link removed"),
    "notif.removal_body"  to mapOf(AppLanguage.ET to "Vanem eemaldas seose sinu kontoga.", AppLanguage.EN to "Parent removed the link to your account."),
    "notif.role_denied_title" to mapOf(AppLanguage.ET to "Rolli taotlus tagasi lükatud", AppLanguage.EN to "Role request denied"),
    "notif.role_denied_body"  to mapOf(AppLanguage.ET to "Vanem lükkas sinu taotluse vanemaks saada tagasi.", AppLanguage.EN to "A parent denied your request to become a parent."),
    "notif.db_open_title" to mapOf(AppLanguage.ET to "Päevikut ei saa avada", AppLanguage.EN to "The diary cannot be opened"),
    "notif.db_open_body"  to mapOf(
        AppLanguage.ET to "Päeviku andmebaasi ei õnnestunud avada. Vabasta telefonis ruumi või taaskäivita telefon.",
        AppLanguage.EN to "The diary database could not be opened. Free up space on the phone or restart it."
    ),
    "notif.db_opening" to mapOf(AppLanguage.ET to "Päevikut avatakse", AppLanguage.EN to "Opening the diary")
)
