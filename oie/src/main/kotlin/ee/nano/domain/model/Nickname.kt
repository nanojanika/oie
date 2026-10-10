package ee.nano.domain.model

object Nickname {
    const val MAX_LENGTH = 30

    fun limit(input: String): String = input.take(MAX_LENGTH)

    fun normalize(input: String): String? = input.trim().take(MAX_LENGTH).trimEnd().takeIf { it.isNotEmpty() }
}
