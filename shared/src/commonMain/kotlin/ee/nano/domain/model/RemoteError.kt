package ee.nano.domain.model

import kotlinx.io.IOException

enum class RemoteErrorKind {
    OFFLINE,

    SERVER
}

class RemoteFetchException(
    val kind: RemoteErrorKind,
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

fun Throwable.remoteErrorKind(): RemoteErrorKind = when (this) {
    is RemoteFetchException -> kind
    is IOException -> RemoteErrorKind.OFFLINE
    else -> RemoteErrorKind.SERVER
}
