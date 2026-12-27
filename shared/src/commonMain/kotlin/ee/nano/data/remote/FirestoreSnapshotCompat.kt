package ee.nano.data.remote

import dev.gitlive.firebase.firestore.DocumentSnapshot

internal fun DocumentSnapshot.getString(field: String): String? = get<String?>(field)
internal fun DocumentSnapshot.getTextOrNull(field: String): String? = runCatching { getString(field) }.getOrNull()
internal fun DocumentSnapshot.getLong(field: String): Long? =
    runCatching { get<Long?>(field) }.getOrNull()
        ?: runCatching { get<Int?>(field)?.toLong() }.getOrNull()
        ?: runCatching { get<Double?>(field)?.toLong() }.getOrNull()
internal fun DocumentSnapshot.getBoolean(field: String): Boolean? = get<Boolean?>(field)
