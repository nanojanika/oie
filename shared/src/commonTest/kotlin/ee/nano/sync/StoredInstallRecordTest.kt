package ee.nano.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StoredInstallRecordTest {

    private val files = mutableMapOf<String, String>()
    private var writable = true
    private var minted = 0

    private fun record() = StoredInstallRecord(
        read = { files[it] },
        write = { name, text -> writable.also { if (it) files[name] = text } },
        newId = { "id-${++minted}" },
    )

    @Test
    fun `a stored id is kept`() {
        files[StoredInstallRecord.ID_FILE] = " 1f0c-stored \n"
        assertEquals("1f0c-stored", record().installId)
        assertEquals(0, minted)
    }

    @Test
    fun `a missing or blank id is replaced by a new one that is stored`() {
        val first = record()
        assertEquals("id-1", first.installId)
        assertEquals("id-1", files[StoredInstallRecord.ID_FILE])
        assertEquals("id-1", record().installId, "the next start reads the stored id")

        files[StoredInstallRecord.ID_FILE] = "  "
        assertEquals("id-2", record().installId)
        assertEquals("id-2", files[StoredInstallRecord.ID_FILE])
    }

    @Test
    fun `an id that could not be stored stays the same for the process`() {
        writable = false
        val record = record()
        assertEquals("id-1", record.installId)
        assertEquals("id-1", record.installId)
        assertNull(files[StoredInstallRecord.ID_FILE])
        assertEquals(1, minted)
    }

    @Test
    fun `the registration day is stored and read back trimmed`() {
        val record = record()
        assertNull(record.registeredOn())
        record.markRegistered("2026-10-25")
        assertEquals("2026-10-25", files[StoredInstallRecord.REGISTERED_FILE])
        files[StoredInstallRecord.REGISTERED_FILE] = "2026-10-25\n"
        assertEquals("2026-10-25", record.registeredOn())

        writable = false
        record.markRegistered("2026-10-26")
        assertEquals("2026-10-25\n", files[StoredInstallRecord.REGISTERED_FILE], "a failed write leaves the old day")
    }
}
