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

    private data class Rows<T>(val byId: Map<Long, T> = emptyMap(), val writes: Long = 0) {
        fun write(byId: Map<Long, T>) = Rows(byId, writes + 1)
    }

    private val symptomRows = MutableStateFlow(Rows<SymptomRecord>())
    private val iconRows = MutableStateFlow(Rows<CustomIcon>())
    private var lastSymptomId = 0L
    private var lastIconId = 0L
    private val symptomRemovedHooks = mutableListOf<(Long) -> Unit>()

    init {
        symptoms.forEach { insertSymptomRow(it) }
        icons.forEach { check(insertIconRow(it) != SKIPPED) { "seed icon ${it.icon} is skipped" } }
    }

    val symptoms: List<SymptomRecord> get() = sorted(symptomRows.value.byId)

    val icons: List<CustomIcon> get() = iconRows.value.byId.values.sortedBy { it.id }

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

    override fun getAllCustomIcons(): Flow<List<CustomIcon>> = iconRows.map { rows -> rows.byId.values.sortedBy { it.id } }

    override suspend fun insertCustomIcon(icon: CustomIcon): Long = insertIconRow(icon)

    private fun insertSymptomRow(symptom: SymptomRecord): Long {
        val id = if (symptom.id == 0L) lastSymptomId + 1 else symptom.id
        val rows = symptomRows.value
        if (id in rows.byId) symptomRemovedHooks.forEach { it(id) }
        symptomRows.value = rows.write(rows.byId + (id to symptom.copy(id = id)))
        lastSymptomId = maxOf(lastSymptomId, id)
        return id
    }

    private fun insertIconRow(icon: CustomIcon): Long {
        val rows = iconRows.value
        if (icon.id in rows.byId || rows.byId.values.any { it.icon == icon.icon }) return SKIPPED
        val id = if (icon.id == 0L) lastIconId + 1 else icon.id
        iconRows.value = rows.write(rows.byId + (id to icon.copy(id = id)))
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
