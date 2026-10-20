package ee.nano.sync

import java.security.SecureRandom

internal const val PAIRING_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
internal const val PAIRING_CODE_LENGTH = 8

private val pairingCodeRandom = SecureRandom()

internal fun securePairingCode(): String =
    (1..PAIRING_CODE_LENGTH).map { PAIRING_CODE_ALPHABET[pairingCodeRandom.nextInt(PAIRING_CODE_ALPHABET.length)] }
        .joinToString("")
