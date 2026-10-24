package ee.nano.testsupport

import ee.nano.app.DatabaseGateViewModel
import ee.nano.domain.repository.IDiaryDatabaseOpener

internal fun databaseGateViewModel(opener: IDiaryDatabaseOpener) = DatabaseGateViewModel(opener = opener)
