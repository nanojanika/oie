package ee.nano.testsupport

import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.ISymptomCatalogRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

internal class FakeSymptomCatalogRepository(
    symptoms: List<SymptomRecord> = emptyList(),
) : ISymptomCatalogRepository {

    private data class Rows<T>(val byId: Map<Long, T> = emptyMap(), val writes: Long = 0) {
        fun write(byId: Map<Long, T>) = Rows(byId, writes + 1)
    }

    private val symptomRows = MutableStateFlow(Rows<SymptomRecord>())
    private var lastSymptomId = 0L
    private val symptomRemovedHooks = mutableListOf<(Long) -> Unit>()

    init {
        symptoms.forEach { insertSymptomRow(it) }
    }

    val symptoms: List<SymptomRecord> get() = sorted(symptomRows.value.byId)

    fun hasSymptom(id: Long): Boolean = id in symptomRows.value.byId

    fun onSymptomRemoved(hook: (Long) -> Unit) {
        symptomRemovedHooks += hook
    }

    override fun getAllSymptoms(): Flow<List<SymptomRecord>> = symptomRows.map { sorted(it.byId) }

    override suspend fun getAllSymptomsOnce(): List<SymptomRecord> = symptoms

    override suspend fun insertSymptom(symptom: SymptomRecord): Long = insertSymptomRow(symptom)

    override suspend fun updateSymptom(record: SymptomRecord) {
        val rows = symptomRows.value
        if (record.id in rows.byId) symptomRows.value = rows.write(rows.byId + (record.id to record))
    }

    override suspend fun deleteSymptomWithJunctions(record: SymptomRecord) {
        val rows = symptomRows.value
        if (record.id !in rows.byId) return
        symptomRemovedHooks.forEach { it(record.id) }
        symptomRows.value = rows.write(rows.byId - record.id)
    }

    private fun insertSymptomRow(symptom: SymptomRecord): Long {
        val id = if (symptom.id == 0L) lastSymptomId + 1 else symptom.id
        val rows = symptomRows.value
        symptomRows.value = rows.write(rows.byId + (id to symptom.copy(id = id)))
        lastSymptomId = maxOf(lastSymptomId, id)
        return id
    }

    private companion object {
        fun sorted(rows: Map<Long, SymptomRecord>): List<SymptomRecord> = rows.values.sortedWith(
            compareBy<SymptomRecord> { it.isCustom }
                .thenComparator { a, b -> compareCodePoints(a.nameEt, b.nameEt) }
                .thenBy { it.id },
        )
    }
}
