package ee.nano.domain.sync

import ee.nano.domain.model.LinkedParent
import kotlinx.coroutines.flow.StateFlow

interface LinkedParentsData {
    val hasLinkedParents: StateFlow<Boolean>
    val linkedParentsLoaded: StateFlow<Boolean>
    val linkedParentsList: StateFlow<List<LinkedParent>>
    val linkedParentsSettled: StateFlow<Boolean>
}
