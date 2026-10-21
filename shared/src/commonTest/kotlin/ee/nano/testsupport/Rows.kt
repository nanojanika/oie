package ee.nano.testsupport

import kotlin.test.fail

internal fun <T> assertEachRow(rows: Iterable<T>, name: (T) -> String, check: (T) -> Unit) {
    val failures = mutableListOf<String>()
    var count = 0
    for (row in rows) {
        count++
        try {
            check(row)
        } catch (e: Throwable) {
            failures += "${name(row)}: ${e.message ?: e::class.simpleName}"
        }
    }
    if (failures.isNotEmpty()) {
        fail("${failures.size} of $count rows failed:\n${failures.joinToString("\n")}")
    }
}
