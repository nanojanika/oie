package ee.nano.sync

import ee.nano.data.local.NoBackupDirectory
import ee.nano.data.local.writeFileAtomically
import ee.nano.util.AppLog
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString

class AccountDeletionMarker(private val path: String) {

    constructor(directory: NoBackupDirectory) : this(directory.file(FILE_NAME))

    private val file = Path(path)

    enum class Phase {
        REMOTE,

        LOCAL,

        AUTH,
    }

    data class State(val phase: Phase, val uid: String?, val readable: Boolean = true)

    fun read(): State? {
        val text = when {
            !SystemFileSystem.exists(file) -> ""
            SystemFileSystem.metadataOrNull(file)?.isDirectory == true -> DIRECTORY
            else -> try {
                SystemFileSystem.source(file).buffered().use { it.readString() }.trim()
            } catch (e: IOException) {
                AppLog.w(TAG, "The account deletion marker could not be read; kept for a later start", e)
                null
            }
        }
        return when {
            text == null -> State(Phase.REMOTE, null, readable = false)
            text.isEmpty() -> null
            text == DIRECTORY -> unreadable("a directory")
            else -> parse(text)
        }
    }

    private fun parse(text: String): State {
        val parts = text.split(' ')
        val phase = Phase.entries.firstOrNull { it.name == parts.getOrNull(0) }
        val uid = parts.getOrNull(1)?.takeIf { it.isNotBlank() }
        return if (phase != null && uid != null && parts.size == 2) State(phase, uid) else unreadable("unparsable")
    }

    fun write(phase: Phase, uid: String) {
        require(uid.isNotBlank() && ' ' !in uid) { "Not a uid: '$uid'" }
        writeFileAtomically(path, "${phase.name} $uid".encodeToByteArray())
    }

    fun clear(): Boolean {
        if (!SystemFileSystem.exists(file) || deleteRecursively(file)) return true
        val emptied = try {
            SystemFileSystem.sink(file).buffered().use { }
            true
        } catch (e: IOException) {
            false
        }
        AppLog.w(TAG, if (emptied) "The account deletion marker could not be removed; emptied" else "The account deletion marker could not be removed")
        return emptied
    }

    private fun deleteRecursively(target: Path): Boolean = try {
        if (SystemFileSystem.metadataOrNull(target)?.isDirectory == true) SystemFileSystem.list(target).forEach(::deleteRecursively)
        SystemFileSystem.delete(target, mustExist = false)
        true
    } catch (e: IOException) {
        false
    }

    private fun unreadable(why: String): State {
        AppLog.w(TAG, "The account deletion marker is $why; handled as an unfinished remote part")
        return State(Phase.REMOTE, null)
    }

    companion object {
        private const val TAG = "AccountDeletionMarker"
        const val FILE_NAME = "account_deletion_running"

        private const val DIRECTORY = "\u0000directory"
    }
}
