package ee.nano.domain.model

fun isSameRecord(local: DiaryEntry, synced: DiaryEntry): Boolean =
    local.id == synced.id && local.createdAt == synced.createdAt
