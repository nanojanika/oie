package ee.nano.ui.common

import ee.nano.domain.model.PersonTarget

fun PersonTarget.targetUid(): String? = when (this) {
    is PersonTarget.LinkedChild -> uid
    is PersonTarget.ManagedDependent -> id
    PersonTarget.Self -> null
}
