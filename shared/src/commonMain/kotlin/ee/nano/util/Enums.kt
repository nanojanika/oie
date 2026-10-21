package ee.nano.util

inline fun <reified E : Enum<E>> enumOrNull(name: String?): E? =
    name?.let { wanted -> enumValues<E>().firstOrNull { it.name == wanted } }
