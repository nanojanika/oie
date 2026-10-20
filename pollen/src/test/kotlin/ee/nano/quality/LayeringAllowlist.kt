package ee.nano.quality

internal data class Allowed(val file: String, val ref: String, val rules: Set<String>, val removedBy: String)

internal val layeringAllowlist: List<Allowed> = emptyList()
