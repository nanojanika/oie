package ee.nano.domain.model

sealed class LceState<out T> {
    data object Loading : LceState<Nothing>()
    data class Content<out T>(val data: T) : LceState<T>()
    data class Error(val message: String) : LceState<Nothing>()
}
