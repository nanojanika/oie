package ee.nano.sync

import ee.nano.util.AppLog
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class AccountDeletionMarker(private val file: File) {

    enum class Phase {
        REMOTE,

        LOCAL,

        AUTH,
    }

    data class State(val phase: Phase, val uid: String?)

    fun read(): State? {
        val text = try {
            if (file.exists()) file.readText().trim() else ""
        } catch (e: IOException) {
            AppLog.w(TAG, "The account deletion marker could not be read", e)
            null
        }
        return when {
            text == null -> State(Phase.REMOTE, null)
            text.isEmpty() -> null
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
        val tmp = File(file.parentFile, file.name + ".tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write("${phase.name} $uid".toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            if (!tmp.renameTo(file)) throw IOException("The account deletion marker could not be renamed into place")
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    fun clear(): Boolean {
        if (!file.exists() || file.deleteRecursively()) return true
        val emptied = try {
            file.writeText("")
            true
        } catch (e: IOException) {
            false
        }
        AppLog.w(TAG, if (emptied) "The account deletion marker could not be removed; emptied" else "The account deletion marker could not be removed")
        return emptied
    }

    private fun unreadable(why: String): State {
        AppLog.w(TAG, "The account deletion marker is $why; handled as an unfinished remote part")
        return State(Phase.REMOTE, null)
    }

    companion object {
        private const val TAG = "AccountDeletionMarker"
        const val FILE_NAME = "account_deletion_running"
    }
}
