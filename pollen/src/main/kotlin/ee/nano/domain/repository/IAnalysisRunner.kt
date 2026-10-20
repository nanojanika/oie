package ee.nano.domain.repository

interface IAnalysisRunner {
    suspend fun <T> compute(block: suspend () -> T): T
}
