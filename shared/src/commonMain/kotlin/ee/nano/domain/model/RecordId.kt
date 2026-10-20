package ee.nano.domain.model

import org.kotlincrypto.random.CryptoRand

fun newRecordId(): Long = (RECORD_ID_RANDOM.nextLong() and Long.MAX_VALUE).takeIf { it != 0L } ?: 1L

private val RECORD_ID_RANDOM = CryptoRand.Default

private fun CryptoRand.nextLong(): Long {
    val bytes = ByteArray(Long.SIZE_BYTES)
    nextBytes(bytes)
    return bytes.fold(0L) { acc, byte -> (acc shl 8) or (byte.toLong() and 0xFFL) }
}
