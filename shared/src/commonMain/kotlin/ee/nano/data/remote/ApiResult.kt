package ee.nano.data.remote

import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.RemoteFetchException
import kotlinx.io.IOException
import kotlin.coroutines.cancellation.CancellationException

class HttpStatusException(val code: Int) : RuntimeException("HTTP $code")

sealed interface ApiResult<out T> {
    data class Success<out T>(val value: T) : ApiResult<T>

    data class HttpError(val code: Int, val cause: HttpStatusException) : ApiResult<Nothing>

    data class NetworkError(val cause: IOException) : ApiResult<Nothing>
}

suspend fun <T> apiCall(block: suspend () -> T): ApiResult<T> =
    try {
        ApiResult.Success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpStatusException) {
        ApiResult.HttpError(e.code, e)
    } catch (e: IOException) {
        ApiResult.NetworkError(e)
    }

fun <T> ApiResult<T>.getOrThrow(): T = when (this) {
    is ApiResult.Success -> value
    is ApiResult.HttpError -> throw RemoteFetchException(RemoteErrorKind.SERVER, "HTTP $code", cause, httpStatus = code)
    is ApiResult.NetworkError -> throw RemoteFetchException(RemoteErrorKind.OFFLINE, "Network failure", cause)
}
