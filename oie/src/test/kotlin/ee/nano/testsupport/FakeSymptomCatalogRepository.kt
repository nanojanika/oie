package ee.nano.testsupport

import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.ISymptomCatalogRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.util.Arrays

internal class FakeSymptomCatalogRepository(
    symptoms: List<SymptomRecord> = emptyList(),
    icons: List<CustomIcon> = emptyList(),
) : ISymptomCatalogRepository {

    private val symptomRows = MutableStateFlow(symptoms.associateBy { it.id })
    private val iconRows = MutableStateFlow(icons.associateBy { it.id })
    private var lastSymptomId = symptoms.maxOfOrNull { it.id } ?: 0L
    private var lastIconId = icons.maxOfOrNull { it.id } ?: 0L

    val symptoms: List<SymptomRecord> get() = sorted(symptomRows.value)

    val icons: List<CustomIcon> get() = iconRows.value.values.sortedBy { it.id }

    override fun getAllSymptoms(): Flow<List<SymptomRecord>> = symptomRows.map(::sorted)

    override suspend fun getAllSymptomsOnce(): List<SymptomRecord> = symptoms

    override suspend fun insertSymptom(symptom: SymptomRecord): Long {
        val id = if (symptom.id == 0L) lastSymptomId + 1 else symptom.id
        symptomRows.value += id to symptom.copy(id = id)
        lastSymptomId = maxOf(lastSymptomId, id)
        return id
    }

    override suspend fun updateSymptom(record: SymptomRecord) {
        if (record.id in symptomRows.value) symptomRows.value += record.id to record
    }

    override suspend fun deleteSymptomWithJunctions(record: SymptomRecord) {
        symptomRows.value -= record.id
    }

    override fun getAllCustomIcons(): Flow<List<CustomIcon>> = iconRows.map { rows -> rows.values.sortedBy { it.id } }

    override suspend fun insertCustomIcon(icon: CustomIcon): Long {
        val rows = iconRows.value
        if (icon.id in rows || rows.values.any { it.icon == icon.icon }) return SKIPPED
        val id = if (icon.id == 0L) lastIconId + 1 else icon.id
        iconRows.value = rows + (id to icon.copy(id = id))
        lastIconId = maxOf(lastIconId, id)
        return id
    }

    private companion object {
        const val SKIPPED = -1L

        fun sorted(rows: Map<Long, SymptomRecord>): List<SymptomRecord> = rows.values.sortedWith(
            compareBy<SymptomRecord> { it.isCustom }
                .thenComparator { a, b -> Arrays.compare(a.nameEt.codePoints().toArray(), b.nameEt.codePoints().toArray()) }
                .thenBy { it.id },
        )
    }
}
