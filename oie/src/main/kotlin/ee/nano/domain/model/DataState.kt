package ee.nano.domain.model

sealed class DataState<out T> {
    data object Loading : DataState<Nothing>()
    data class Content<out T>(val data: T) : DataState<T>()
    data class Error(val message: String) : DataState<Nothing>()
}
