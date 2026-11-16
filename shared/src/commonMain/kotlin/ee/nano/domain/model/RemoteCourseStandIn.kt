package ee.nano.domain.model

fun List<MedicationEntry>.standInForRemoteCourse(remoteId: Long, remoteCreatedAt: Long): MedicationEntry? =
    filter { row -> row.remoteId == remoteId || row.remoteId == null && row.mayBeSameCourse(remoteCreatedAt) }
        .sortedByDescending { row -> row.remoteId == remoteId || row.id == remoteId }
        .firstOrNull()

private fun MedicationEntry.mayBeSameCourse(remoteCreatedAt: Long): Boolean =
    remoteCreatedAt == UNKNOWN_CREATED_AT || createdAt == UNKNOWN_CREATED_AT || createdAt == remoteCreatedAt

private const val UNKNOWN_CREATED_AT = 0L
