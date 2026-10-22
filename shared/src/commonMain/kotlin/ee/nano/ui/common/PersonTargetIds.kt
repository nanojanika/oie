package ee.nano.ui.common

import ee.nano.domain.model.PersonTarget

fun PersonTarget.targetUid(): String? = when (this) {
    is PersonTarget.LinkedChild -> uid.ifBlank { null }
    is PersonTarget.ManagedDependent -> id.ifBlank { null }
    PersonTarget.Self -> null
}

fun showsOwnRecords(showOwnData: Boolean, activeTargetUid: String?): Boolean = showOwnData && activeTargetUid == null

fun PersonTarget.showsOwnRecords(): Boolean = showsOwnRecords(showOwnData = this == PersonTarget.Self, activeTargetUid = targetUid())
