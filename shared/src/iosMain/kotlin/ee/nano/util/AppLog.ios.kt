package ee.nano.util

internal actual fun throwableClassName(error: Throwable): String =
    error::class.simpleName ?: error::class.qualifiedName ?: error::class.toString()
