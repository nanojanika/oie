package ee.nano.domain.enum

enum class DatabaseOpenFailure(val titleKey: String, val bodyKey: String) {
    NEEDS_UPDATE("notif.db_update_title", "notif.db_update_body"),
    CANNOT_OPEN("notif.db_open_title", "notif.db_open_body")
}
