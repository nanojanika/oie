package ee.nano.domain.model

import java.security.SecureRandom

fun newRecordId(): Long = (RECORD_ID_RANDOM.nextLong() and Long.MAX_VALUE).takeIf { it != 0L } ?: 1L

private val RECORD_ID_RANDOM = SecureRandom()
