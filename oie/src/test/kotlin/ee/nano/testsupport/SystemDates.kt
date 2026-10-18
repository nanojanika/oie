package ee.nano.testsupport

import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock

internal fun DateUtils.today(): String = today(DefaultClock())

internal fun DateUtils.daysAgo(days: Int): String = daysAgo(DefaultClock(), days)
