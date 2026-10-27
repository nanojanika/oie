package ee.nano.notification

import org.kotlincrypto.hash.sha2.SHA256

object ReminderAlarmIdentity {

    enum class Purpose {
        ALARM,
        SNOOZE,
        NOTIFICATION,
        TAKEN_ACTION,
        DISMISS_ACTION,
        CONTENT_ACTION
    }

    fun id(targetUid: String?, entryId: Long, purpose: Purpose): Int {
        val scope = targetUid?.takeIf { it.isNotBlank() } ?: SELF_SCOPE
        val digest = SHA256().apply { update("medication-reminder|$scope|$entryId|${purpose.name}".encodeToByteArray()) }.digest()
        return (0 until Int.SIZE_BYTES).fold(0) { acc, i -> (acc shl Byte.SIZE_BITS) or digest[i].toUByte().toInt() }
    }

    private const val SELF_SCOPE = "__self__"
}
