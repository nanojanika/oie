package ee.nano.domain.model

import kotlinx.io.IOException

enum class RemoteErrorKind {
    OFFLINE,

    SERVER
}

class RemoteFetchException(
    val kind: RemoteErrorKind,
    message: String,
    cause: Throwable? = null,
    val httpStatus: Int? = null
) : IOException(message, cause)

fun Throwable.remoteErrorKind(): RemoteErrorKind = when (this) {
    is RemoteFetchException -> kind
    is IOException -> RemoteErrorKind.OFFLINE
    else -> RemoteErrorKind.SERVER
}

data class MeasuredPollenFailure(val kind: RemoteErrorKind, val sourceServer: Boolean)

fun Throwable.measuredPollenFailure(): MeasuredPollenFailure =
    MeasuredPollenFailure(remoteErrorKind(), isSourceServerFailure())

fun Throwable.isSourceServerFailure(): Boolean =
    generateSequence(this) { it.cause }.take(MAX_CAUSE_DEPTH).any { (it as? RemoteFetchException)?.httpStatus in SERVER_STATUSES }

private const val FIRST_SERVER_STATUS = 500

private const val LAST_SERVER_STATUS = 599

private val SERVER_STATUSES = FIRST_SERVER_STATUS..LAST_SERVER_STATUS

private const val MAX_CAUSE_DEPTH = 8
