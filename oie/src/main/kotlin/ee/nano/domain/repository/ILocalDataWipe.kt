package ee.nano.domain.repository

interface ILocalDataWipe {
    suspend fun clearAllUserData()

    suspend fun deleteAllForTarget(targetUid: String)

    suspend fun deleteMedicationForTarget(targetUid: String)
}
