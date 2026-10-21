package ee.nano.domain.sync

import ee.nano.domain.model.OwnDocIdentity

data class OwnCollection(val ids: Set<Long>, val fromServer: Boolean, val identities: Set<OwnDocIdentity> = emptySet())
