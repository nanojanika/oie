package ee.nano.data.remote

private const val MAX_SHARED_TEXT = 100

internal fun sharedText(text: String): String =
    text.take(MAX_SHARED_TEXT).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }
