package ee.nano.domain.repository

import ee.nano.domain.model.EffectivenessEvidence
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.Result
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface IEffectivenessEvidenceRepository {

    fun observeEvidenceChanges(target: PersonTarget): Flow<Unit> = emptyFlow()
    
    suspend fun getEvidenceInRange(
        startDate: String,
        endDate: String,
        target: PersonTarget
    ): Result<EffectivenessEvidence>
}
