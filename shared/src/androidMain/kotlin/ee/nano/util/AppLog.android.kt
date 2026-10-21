package ee.nano.util

internal actual fun throwableClassName(error: Throwable): String =
    error.javaClass.simpleName.ifEmpty { error.javaClass.name }
