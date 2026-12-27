package ee.nano.domain.model

fun editStampAfter(now: Long, seen: Long): Long = if (seen <= now) now else if (seen == Long.MAX_VALUE) seen else seen + 1
