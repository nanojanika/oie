package ee.nano.domain.repository

import ee.nano.domain.enum.StudyVariant
import kotlinx.coroutines.flow.StateFlow

interface IStudyVariantRepository {
    val variant: StateFlow<StudyVariant>

    fun setVariant(variant: StudyVariant)
}
