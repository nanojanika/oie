package ee.nano.domain.repository

import ee.nano.domain.enum.DatabaseOpenFailure

interface IDiaryDatabaseOpener {
    suspend fun open(): DatabaseOpenFailure?
}
