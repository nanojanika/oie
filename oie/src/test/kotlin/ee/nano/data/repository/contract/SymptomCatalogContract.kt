package ee.nano.data.repository.contract

import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.ISymptomCatalogRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

abstract class SymptomCatalogContract : RepositoryContract<ISymptomCatalogRepository>() {

    protected abstract suspend fun seedDiaryUse(date: String, vararg symptomIds: Long)

    protected abstract suspend fun diaryUses(): List<Long>

    private fun predefined(nameEt: String, id: Long = 0) = SymptomRecord(id = id, nameEt = nameEt, icon = "🤧")
    private fun custom(nameEt: String, id: Long = 0) = SymptomRecord(id = id, nameEt = nameEt, icon = "✨", isCustom = true)

    @Test
    fun `an empty catalog reads empty and its flows start empty`() = runBlocking {
        assertEquals(emptyList<SymptomRecord>(), repository.getAllSymptomsOnce())
        assertEquals(emptyList<SymptomRecord>(), repository.getAllSymptoms().first())
        assertEquals(emptyList<CustomIcon>(), repository.getAllCustomIcons().first())
    }

    @Test
    fun `symptoms read predefined first, then custom, each by name in code point order`() = runBlocking {
        repository.insertSymptom(custom("Peavalu"))
        repository.insertSymptom(predefined("Ärritus"))
        repository.insertSymptom(predefined("Nohu"))
        repository.insertSymptom(custom("Kõhuvalu"))
        repository.insertSymptom(predefined("Aevastamine"))

        val expected = listOf("Aevastamine", "Nohu", "Ärritus", "Kõhuvalu", "Peavalu")
        assertEquals(expected, repository.getAllSymptomsOnce().map { it.nameEt })
        assertEquals(expected, repository.getAllSymptoms().first().map { it.nameEt })
    }

    @Test
    fun `an insert is read back whole under the id it returns, and ids are not reused after a delete`() = runBlocking {
        val first = repository.insertSymptom(custom("Peavalu"))
        repository.deleteSymptomWithJunctions(custom("Peavalu", id = first))
        val second = repository.insertSymptom(custom("Kõhuvalu"))

        assertEquals(1L, first)
        assertEquals(2L, second)
        assertEquals(listOf(custom("Kõhuvalu", id = second)), repository.getAllSymptomsOnce())
    }

    @Test
    fun `inserting an id already stored updates that row in place`() = runBlocking {
        repository.insertSymptom(predefined("Nohu", id = 4))

        val id = repository.insertSymptom(custom("Nohu ja köha", id = 4))

        assertEquals(4L, id)
        assertEquals(listOf(custom("Nohu ja köha", id = 4)), repository.getAllSymptomsOnce())
    }

    @Test
    fun `an update rewrites its row and an update of an absent id changes nothing`() = runBlocking {
        val id = repository.insertSymptom(custom("Peavalu"))

        repository.updateSymptom(custom("Migreen", id = id).copy(icon = "🤕"))
        repository.updateSymptom(custom("Puudub", id = 99))

        assertEquals(listOf(custom("Migreen", id = id).copy(icon = "🤕")), repository.getAllSymptomsOnce())
    }

    @Test
    fun `a delete removes exactly that row and a delete of an absent id changes nothing`() = runBlocking {
        val kept = repository.insertSymptom(predefined("Nohu"))
        val deleted = repository.insertSymptom(custom("Peavalu"))

        repository.deleteSymptomWithJunctions(custom("Peavalu", id = deleted))
        repository.deleteSymptomWithJunctions(custom("Puudub", id = 99))

        assertEquals(listOf(predefined("Nohu", id = kept)), repository.getAllSymptomsOnce())
    }

    @Test
    fun `a delete also drops the diary entries' use of the symptom and keeps the others`() = runBlocking {
        val deleted = repository.insertSymptom(custom("Peavalu"))
        val kept = repository.insertSymptom(predefined("Nohu"))
        seedDiaryUse("2026-09-01", deleted, kept)
        seedDiaryUse("2026-09-02", deleted)

        repository.deleteSymptomWithJunctions(custom("Peavalu", id = deleted))

        assertEquals(listOf(kept), diaryUses())
    }

    @Test
    fun `inserting an id already stored updates it in place and keeps the diary entries' use of it`() = runBlocking {
        val updated = repository.insertSymptom(predefined("Nohu"))
        val other = repository.insertSymptom(custom("Peavalu"))
        seedDiaryUse("2026-09-01", updated, other)
        seedDiaryUse("2026-09-02", updated)

        val id = repository.insertSymptom(predefined("Nohu ja köha", id = updated))

        assertEquals(updated, id)
        assertEquals(listOf(predefined("Nohu ja köha", id = updated), custom("Peavalu", id = other)), repository.getAllSymptomsOnce())
        assertEquals(listOf(updated, updated, other).sorted(), diaryUses())
    }

    @Test
    fun `the symptom flow emits again after an update or an insert of its id that leaves the row equal`() = runBlocking {
        val id = repository.insertSymptom(custom("Peavalu"))

        repository.getAllSymptoms().collectLive {
            awaitValue(listOf(custom("Peavalu", id = id)))

            repository.updateSymptom(custom("Peavalu", id = id))
            awaitValue(listOf(custom("Peavalu", id = id)))

            repository.insertSymptom(custom("Peavalu", id = id))
            awaitValue(listOf(custom("Peavalu", id = id)))
        }
    }

    @Test
    fun `the symptom flow emits again after every insert, update and delete`() = runBlocking {
        repository.getAllSymptoms().collectLive {
            awaitValue(emptyList())

            val id = repository.insertSymptom(custom("Peavalu"))
            awaitValue(listOf(custom("Peavalu", id = id)))

            repository.updateSymptom(custom("Migreen", id = id))
            awaitValue(listOf(custom("Migreen", id = id)))

            repository.deleteSymptomWithJunctions(custom("Migreen", id = id))
            awaitValue(emptyList())
        }
    }

    @Test
    fun `custom icons read oldest first and the flow emits again after an insert`() = runBlocking {
        repository.getAllCustomIcons().collectLive {
            awaitValue(emptyList())

            val sun = repository.insertCustomIcon(CustomIcon(id = 5, icon = "🌞"))
            val flower = repository.insertCustomIcon(CustomIcon(id = 2, icon = "🌼"))
            val tulip = repository.insertCustomIcon(CustomIcon(icon = "🌷"))

            assertEquals(listOf(5L, 2L, 6L), listOf(sun, flower, tulip))
            awaitValue(listOf(CustomIcon(flower, "🌼"), CustomIcon(sun, "🌞"), CustomIcon(tulip, "🌷")))
        }
    }

    @Test
    fun `an icon already stored is skipped with -1 and the stored row is kept`() = runBlocking {
        val id = repository.insertCustomIcon(CustomIcon(icon = "🌼"))

        val again = repository.insertCustomIcon(CustomIcon(icon = "🌼"))
        val sameId = repository.insertCustomIcon(CustomIcon(id = id, icon = "🌞"))

        assertEquals(-1L, again)
        assertEquals(-1L, sameId)
        assertEquals(listOf(CustomIcon(id, "🌼")), repository.getAllCustomIcons().first())
    }
}
