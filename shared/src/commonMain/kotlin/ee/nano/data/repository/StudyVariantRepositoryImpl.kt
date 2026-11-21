package ee.nano.data.repository

import ee.nano.data.local.KeyValueStore
import ee.nano.domain.enum.StudyVariant
import ee.nano.domain.repository.IStudyVariantRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class StudyVariantRepositoryImpl(
    private val store: KeyValueStore,
    private val switchable: Boolean,
) : IStudyVariantRepository {

    private val _variant = MutableStateFlow(
        if (switchable) StudyVariant.fromStored(store.getString(KEY_STUDY_VARIANT, null)) else StudyVariant.A
    )

    override val variant: StateFlow<StudyVariant> = _variant.asStateFlow()

    override fun setVariant(variant: StudyVariant) {
        if (!switchable) return
        store.edit { putString(KEY_STUDY_VARIANT, variant.name) }
        _variant.value = variant
    }

    companion object {
        const val KEY_STUDY_VARIANT = "study_variant"
    }
}
