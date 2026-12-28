package ee.nano.util

import kotlin.enums.enumEntries

inline fun <reified E : Enum<E>> enumOrNull(name: String?): E? =
    name?.let { wanted -> enumEntries<E>().firstOrNull { it.name == wanted } }
