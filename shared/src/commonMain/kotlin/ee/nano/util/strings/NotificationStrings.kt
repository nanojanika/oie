package ee.nano.util.strings

import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET

internal val NotificationStrings = mapOf(
    "notif.med_channel_name" to mapOf(ET to "Ravimi meeldetuletused",    EN to "Medication reminders"),
    "notif.med_channel_desc" to mapOf(ET to "Meeldetuletused planeeritud ravimite võtmiseks", EN to "Reminders for scheduled medications"),
    "notif.system_channel_name" to mapOf(ET to "Konto ja seoste muudatused", EN to "Account and link changes"),
    "notif.system_channel_desc" to mapOf(
        ET to "Teated rollitaotluste, konto kustutamise ja seoste kohta",
        EN to "Notices about role requests, account deletion and links"
    ),
    "notif.med_default_name" to mapOf(ET to "Ravim",              EN to "Medication"),
    "notif.med_body_default" to mapOf(ET to "Aeg ravimit võtta",  EN to "Time to take medication"),
    "notif.med_taken_btn"    to mapOf(ET to "Võetud",             EN to "Taken"),
    "notif.med_public_title" to mapOf(ET to "Ravimi meeldetuletus", EN to "Medication reminder"),
    "notif.db_update_title"  to mapOf(ET to "Päeviku andmebaas vajab uuendust", EN to "The diary database needs an update"),
    "notif.db_update_body"   to mapOf(
        ET to "Päevikut ei saa avada, sest rakendus vajab uuendust. Uuenda rakendus, et päevik ja meeldetuletused jälle töötaksid.",
        EN to "The diary can't be opened because the app needs an update. Update the app so that the diary and reminders work again."
    ),
    "notif.role_request_title" to mapOf(ET to "Uus rolli taotlus",          EN to "New role request"),
    "notif.role_request_body"  to mapOf(ET to "{name} soovib saada vanemaks.", EN to "{name} wants to become a parent."),
    "notif.delete_request_title" to mapOf(ET to "Konto kustutamise päring", EN to "Account deletion request"),
    "notif.delete_request_body"  to mapOf(ET to "{name} soovib oma konto kustutada.", EN to "{name} wants to delete their account."),
    "notif.delete_approved_title" to mapOf(ET to "Kustutamine kinnitatud", EN to "Deletion approved"),
    "notif.delete_approved_body"  to mapOf(ET to "Sinu konto kustutamise päring on kinnitatud.", EN to "Your account deletion request has been approved."),
    "notif.child_deletion_title" to mapOf(ET to "Lapse konto kustutamine", EN to "Child account deletion"),
    "notif.child_deletion_body"  to mapOf(ET to "{name} konto kustutamine on kinnitatud.", EN to "{name}'s account deletion has been approved."),
    "notif.removal_title" to mapOf(ET to "Seos eemaldatud", EN to "Link removed"),
    "notif.removal_body"  to mapOf(ET to "Vanem eemaldas seose sinu kontoga.", EN to "Parent removed the link to your account."),
    "notif.role_denied_title" to mapOf(ET to "Rolli taotlus tagasi lükatud", EN to "Role request denied"),
    "notif.role_denied_body"  to mapOf(ET to "Vanem lükkas sinu taotluse vanemaks saada tagasi.", EN to "A parent denied your request to become a parent."),
    "notif.db_open_title" to mapOf(ET to "Päevikut ei saa avada", EN to "The diary cannot be opened"),
    "notif.db_open_body"  to mapOf(
        ET to "Päeviku andmebaasi ei õnnestunud avada. Vabasta telefonis ruumi või taaskäivita telefon.",
        EN to "The diary database could not be opened. Free up space on the phone or restart it."
    )
)
