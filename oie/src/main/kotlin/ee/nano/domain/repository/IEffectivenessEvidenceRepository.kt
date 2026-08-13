package ee.nano.domain.repository

import ee.nano.domain.model.EffectivenessEvidence
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.Result

interface IEffectivenessEvidenceRepository {
    
    suspend fun getEvidenceInRange(
        startDate: String,
        endDate: String,
        target: PersonTarget
    ): Result<EffectivenessEvidence>
}
