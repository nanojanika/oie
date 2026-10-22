package ee.nano.sync

internal enum class DrainResult { CLEAR, LEFT, RETRY }

internal fun interface BacklogDrain {
    suspend fun drain(): DrainResult
}
