package ee.nano.sync

import org.kotlincrypto.random.CryptoRand

internal const val PAIRING_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
internal const val PAIRING_CODE_LENGTH = 8

private val pairingCodeRandom = CryptoRand.Default

internal fun securePairingCode(): String =
    (1..PAIRING_CODE_LENGTH).map { PAIRING_CODE_ALPHABET[pairingCodeRandom.nextBoundedInt(PAIRING_CODE_ALPHABET.length)] }
        .joinToString("")

internal fun normalizePairingCodeInput(raw: String): String =
    raw.uppercase().filter { it in PAIRING_CODE_ALPHABET }.take(PAIRING_CODE_LENGTH)

private fun CryptoRand.nextBoundedInt(bound: Int): Int {
    val bytes = ByteArray(Int.SIZE_BYTES)
    while (true) {
        nextBytes(bytes)
        val candidate = bytes.fold(0u) { value, byte -> (value shl 8) or byte.toUByte().toUInt() }
        val limit = UInt.MAX_VALUE - (UInt.MAX_VALUE % bound.toUInt())
        if (candidate < limit) return (candidate % bound.toUInt()).toInt()
    }
}
