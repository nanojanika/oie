package ee.nano.notification

import java.nio.ByteBuffer
import java.security.MessageDigest

object MedicationReminderIdentity {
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
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("medication-reminder|$scope|$entryId|${purpose.name}".toByteArray(Charsets.UTF_8))
        return ByteBuffer.wrap(bytes, 0, Int.SIZE_BYTES).int
    }

    private const val SELF_SCOPE = "__self__"
}

