package ee.nano.sync

import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData

internal fun writableNamespace(
    targetUid: String?,
    ownUid: String,
    dependentsData: DependentsData,
    linkedChildrenData: LinkedChildrenData
): String? = when {
    targetUid == null -> ownUid
    dependentsData.dependents.value.any { it.id == targetUid } -> targetUid
    linkedChildrenData.linkedChildren.value.any { it.uid == targetUid && !it.isInactive } -> targetUid
    else -> null
}
