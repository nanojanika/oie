package ee.nano.notification

import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReminderPlanningDstTest {

    @Test
    fun `a daily course at eight across the spring switch keeps its Tallinn wall time`() {
        val course = entry(startDate = "2026-03-28", endDate = "2026-03-30", reminderTime = "08:00")
        val first = assertNotNull(ReminderPlanning.nextValidOccurrence(course, MIDNIGHT_03_28))
        assertEquals(1774677600000L, first, "2026-03-28T06:00:00Z = 08:00+02:00")
        val second = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(course, first, first))
        assertEquals(1774760400000L, second, "2026-03-29T05:00:00Z = 08:00+03:00")
        val third = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(course, second, second))
        assertEquals(1774846800000L, third, "2026-03-30T05:00:00Z = 08:00+03:00")
        assertNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(course, third, third), "the course ended on 30 March")
        assertEquals(23 * HOUR, second - first, "the switch day comes an hour early in UTC")
        assertEquals(24 * HOUR, third - second)
        assertEquals(listOf("2026-03-28", "2026-03-29", "2026-03-30"), listOf(first, second, third).map(ReminderPlanning::tallinnDate))
    }

    @Test
    fun `a daily course at half past three across the spring switch moves only the gap day forward`() {
        val course = entry(startDate = "2026-03-28", endDate = "2026-03-30", reminderTime = "03:30")
        val first = assertNotNull(ReminderPlanning.nextValidOccurrence(course, MIDNIGHT_03_28))
        assertEquals(1774661400000L, first, "2026-03-28T01:30:00Z = 03:30+02:00")
        val second = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(course, first, first))
        assertEquals(1774747800000L, second, "2026-03-29T01:30:00Z = 04:30+03:00: 03:30 does not exist, java moves it by the gap")
        val third = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(course, second, second))
        assertEquals(1774830600000L, third, "2026-03-30T00:30:00Z = 03:30+03:00, the wall time back")
        assertNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(course, third, third), "the course ended on 30 March")
        assertEquals(24 * HOUR, second - first, "the moved reminder is exactly a day after the one before")
        assertEquals(23 * HOUR, third - second, "and the day after takes the hour back")
        assertEquals(listOf("2026-03-28", "2026-03-29", "2026-03-30"), listOf(first, second, third).map(ReminderPlanning::tallinnDate))
    }

    @Test
    fun `every wall time of the spring gap maps as java maps it`() {
        val startOfGapDay = MIDNIGHT_03_29
        assertEquals(1774745940000L, occurrenceAt("2026-03-29", "02:59", startOfGapDay), "2026-03-29T00:59:00Z = 02:59+02:00")
        assertEquals(1774746000000L, occurrenceAt("2026-03-29", "03:00", startOfGapDay), "2026-03-29T01:00:00Z = 04:00+03:00")
        assertEquals(1774749540000L, occurrenceAt("2026-03-29", "03:59", startOfGapDay), "2026-03-29T01:59:00Z = 04:59+03:00")
        assertEquals(1774746000000L, occurrenceAt("2026-03-29", "04:00", startOfGapDay), "04:00 is the same instant as 03:00")
        assertEquals(1774748400000L, occurrenceAt("2026-03-29", "03:40", startOfGapDay), "2026-03-29T01:40:00Z = 04:40+03:00")
        assertEquals(1774748400000L, occurrenceAt("2026-03-29", "04:40", startOfGapDay), "04:40 is the same instant as 03:40")
    }

    @Test
    fun `a daily course at eight across the autumn switch keeps its Tallinn wall time`() {
        val course = entry(startDate = "2026-10-24", endDate = "2026-10-26", reminderTime = "08:00")
        val first = assertNotNull(ReminderPlanning.nextValidOccurrence(course, MIDNIGHT_10_24))
        assertEquals(1792818000000L, first, "2026-10-24T05:00:00Z = 08:00+03:00")
        val second = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(course, first, first))
        assertEquals(1792908000000L, second, "2026-10-25T06:00:00Z = 08:00+02:00")
        val third = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(course, second, second))
        assertEquals(1792994400000L, third, "2026-10-26T06:00:00Z = 08:00+02:00")
        assertNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(course, third, third), "the course ended on 26 October")
        assertEquals(25 * HOUR, second - first, "the switch day comes an hour late in UTC")
        assertEquals(24 * HOUR, third - second)
        assertEquals(listOf("2026-10-24", "2026-10-25", "2026-10-26"), listOf(first, second, third).map(ReminderPlanning::tallinnDate))
    }

    @Test
    fun `a daily course at half past three across the autumn switch takes the earlier offset on the ambiguous day`() {
        val course = entry(startDate = "2026-10-24", endDate = "2026-10-26", reminderTime = "03:30")
        val first = assertNotNull(ReminderPlanning.nextValidOccurrence(course, MIDNIGHT_10_24))
        assertEquals(1792801800000L, first, "2026-10-24T00:30:00Z = 03:30+03:00")
        val second = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(course, first, first))
        assertEquals(1792888200000L, second, "2026-10-25T00:30:00Z = 03:30+03:00, the first of the two 03:30s")
        assertNotEquals(1792891800000L, second, "not 2026-10-25T01:30:00Z = 03:30+02:00, the second pass")
        val third = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(course, second, second))
        assertEquals(1792978200000L, third, "2026-10-26T01:30:00Z = 03:30+02:00")
        assertNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(course, third, third), "the course ended on 26 October")
        assertEquals(24 * HOUR, second - first, "the earlier offset keeps the switch day a plain day after the one before")
        assertEquals(25 * HOUR, third - second, "and the day after carries the repeated hour")
        assertEquals(listOf("2026-10-24", "2026-10-25", "2026-10-26"), listOf(first, second, third).map(ReminderPlanning::tallinnDate))
    }

    @Test
    fun `every wall time of the autumn overlap maps as java maps it`() {
        val startOfSwitchDay = MIDNIGHT_10_25
        assertEquals(1792886340000L, occurrenceAt("2026-10-25", "02:59", startOfSwitchDay), "2026-10-24T23:59:00Z = 02:59+03:00")
        assertEquals(1792886400000L, occurrenceAt("2026-10-25", "03:00", startOfSwitchDay), "2026-10-25T00:00:00Z = 03:00+03:00")
        assertEquals(1792889940000L, occurrenceAt("2026-10-25", "03:59", startOfSwitchDay), "2026-10-25T00:59:00Z = 03:59+03:00")
        assertEquals(1792893600000L, occurrenceAt("2026-10-25", "04:00", startOfSwitchDay), "2026-10-25T02:00:00Z = 04:00+02:00")
        assertEquals(
            2 * HOUR,
            occurrenceAt("2026-10-25", "04:00", startOfSwitchDay) - occurrenceAt("2026-10-25", "03:00", startOfSwitchDay),
            "two hours of UTC between 03:00 and 04:00"
        )
    }

    @Test
    fun `the initial occurrence on the gap day is the moved reminder and a replan after it goes to the next day`() {
        val course = entry(startDate = "2026-03-01", reminderTime = "03:30")
        assertEquals(1774747800000L, ReminderPlanning.initialValidOccurrence(course, 1774746000000L))
        assertEquals(1774830600000L, ReminderPlanning.initialValidOccurrence(course, 1774748400000L, lastFiredMillis = 1774747800000L))
        assertEquals(1774747800000L, ReminderPlanning.initialValidOccurrence(course, 1774748400000L))
    }

    @Test
    fun `the initial occurrence on the switch day is planned once for the repeated hour`() {
        val course = entry(startDate = "2026-10-01", reminderTime = "03:30")
        assertEquals(1792888200000L, ReminderPlanning.initialValidOccurrence(course, 1792888800000L))
        assertEquals(1792978200000L, ReminderPlanning.initialValidOccurrence(course, 1792892400000L), "2026-10-26T01:30:00Z = 03:30+02:00")
    }

    @Test
    fun `a weekly course on Sundays crosses both switches on the switch Sundays`() {
        val spring = entry(startDate = "2026-03-22", type = ReminderType.WEEKLY, weekdays = "7", reminderTime = "08:00")
        val s1 = assertNotNull(ReminderPlanning.nextValidOccurrence(spring, 1774130400000L))
        assertEquals(1774159200000L, s1, "2026-03-22T06:00:00Z = 08:00+02:00")
        val s2 = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(spring, s1, s1))
        assertEquals(1774760400000L, s2, "2026-03-29T05:00:00Z = 08:00+03:00, the switch Sunday")
        val s3 = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(spring, s2, s2))
        assertEquals(1775365200000L, s3, "2026-04-05T05:00:00Z = 08:00+03:00")
        assertEquals(7 * DAY - HOUR, s2 - s1)
        assertEquals(7 * DAY, s3 - s2)

        val autumn = entry(startDate = "2026-10-18", type = ReminderType.WEEKLY, reminderTime = "03:30")
        val a1 = assertNotNull(ReminderPlanning.nextValidOccurrence(autumn, 1792270800000L))
        assertEquals(1792283400000L, a1, "2026-10-18T00:30:00Z = 03:30+03:00")
        val a2 = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(autumn, a1, a1))
        assertEquals(1792888200000L, a2, "2026-10-25T00:30:00Z = 03:30+03:00, the first pass on the switch Sunday")
        val a3 = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(autumn, a2, a2))
        assertEquals(1793496600000L, a3, "2026-11-01T01:30:00Z = 03:30+02:00")
        assertEquals(7 * DAY, a2 - a1)
        assertEquals(7 * DAY + HOUR, a3 - a2)
    }

    @Test
    fun `a monthly course at half past three lands in the gap and in the overlap`() {
        val spring = entry(startDate = "2026-01-29", type = ReminderType.MONTHLY, interval = 29, reminderTime = "03:30")
        val m1 = assertNotNull(ReminderPlanning.nextValidOccurrence(spring, 1769896800000L))
        assertEquals(1772242200000L, m1, "2026-02-28T01:30:00Z = 03:30+02:00, day 29 clamped to 28 February")
        val m2 = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(spring, m1, m1))
        assertEquals(1774747800000L, m2, "2026-03-29T01:30:00Z = 04:30+03:00, the gap moves it")
        val m3 = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(spring, m2, m2))
        assertEquals(1777422600000L, m3, "2026-04-29T00:30:00Z = 03:30+03:00")

        val autumn = entry(startDate = "2026-09-25", type = ReminderType.MONTHLY, interval = 25, reminderTime = "03:30")
        val n1 = assertNotNull(ReminderPlanning.nextValidOccurrence(autumn, 1790802000000L))
        assertEquals(1792888200000L, n1, "2026-10-25T00:30:00Z = 03:30+03:00")
        val n2 = assertNotNull(ReminderPlanning.nextValidOccurrenceAfterTrigger(autumn, n1, n1))
        assertEquals(1795570200000L, n2, "2026-11-25T01:30:00Z = 03:30+02:00")
        assertEquals(1790296200000L, ReminderPlanning.nextValidOccurrence(autumn, 1788210000000L), "2026-09-25T00:30:00Z = 03:30+03:00")
    }

    @Test
    fun `a snooze across the gap stays on its dose day and one across midnight does not`() {
        assertEquals(1774746600000L, ReminderPlanning.snoozeTrigger(1774745400000L, "2026-03-29", snoozesSoFar = 0))
        assertEquals(1774746600000L, ReminderPlanning.snoozeTrigger(1774745400000L, "2026-03-29", snoozesSoFar = 2))
        assertNull(ReminderPlanning.snoozeTrigger(1774745400000L, "2026-03-29", snoozesSoFar = 3), "the fourth snooze")
        assertNull(ReminderPlanning.snoozeTrigger(1774734600000L, "2026-03-28", snoozesSoFar = 0))
        assertEquals(1774817940000L, ReminderPlanning.snoozeTrigger(1774816740000L, "2026-03-29", snoozesSoFar = 0), "2026-03-29T20:59:00Z = 23:59+03:00")
        assertNull(ReminderPlanning.snoozeTrigger(1774816800000L, "2026-03-29", snoozesSoFar = 0), "2026-03-29T21:00:00Z = 00:00+03:00 on 30 March")
    }

    @Test
    fun `a snooze across the overlap stays on its dose day and one across midnight does not`() {
        assertEquals(1792890600000L, ReminderPlanning.snoozeTrigger(1792889400000L, "2026-10-25", snoozesSoFar = 0))
        assertNull(ReminderPlanning.snoozeTrigger(1792875000000L, "2026-10-24", snoozesSoFar = 0))
        assertEquals(1792965540000L, ReminderPlanning.snoozeTrigger(1792964340000L, "2026-10-25", snoozesSoFar = 0), "2026-10-25T21:59:00Z = 23:59+02:00")
        assertNull(ReminderPlanning.snoozeTrigger(1792964400000L, "2026-10-25", snoozesSoFar = 0), "2026-10-25T22:00:00Z = 00:00+02:00 on 26 October")
    }

    @Test
    fun `a course ends with the last millisecond of its last Tallinn day on either side of a switch`() {
        val endsOnGapDay = entry(startDate = "2026-03-01", endDate = "2026-03-29")
        assertFalse(ReminderPlanning.isPastCourseEnd(endsOnGapDay, 1774817940000L), "23:59+03:00 on 29 March")
        assertFalse(ReminderPlanning.isPastCourseEnd(endsOnGapDay, 1774817999999L), "23:59:59.999+03:00, the last millisecond")
        assertTrue(ReminderPlanning.isPastCourseEnd(endsOnGapDay, 1774818000000L), "00:00+03:00 on 30 March")
        val endsBeforeGap = entry(startDate = "2026-03-01", endDate = "2026-03-28")
        assertFalse(ReminderPlanning.isPastCourseEnd(endsBeforeGap, 1774735199999L), "23:59:59.999+02:00 on 28 March")
        assertTrue(ReminderPlanning.isPastCourseEnd(endsBeforeGap, 1774735200000L), "00:00+02:00 on 29 March")
        val endsOnSwitchDay = entry(startDate = "2026-10-01", endDate = "2026-10-25")
        assertFalse(ReminderPlanning.isPastCourseEnd(endsOnSwitchDay, 1792965540000L), "23:59+02:00 on 25 October")
        assertFalse(ReminderPlanning.isPastCourseEnd(endsOnSwitchDay, 1792965599999L), "23:59:59.999+02:00, the last millisecond")
        assertTrue(ReminderPlanning.isPastCourseEnd(endsOnSwitchDay, 1792965600000L), "00:00+02:00 on 26 October")
        val endsBeforeOverlap = entry(startDate = "2026-10-01", endDate = "2026-10-24")
        assertFalse(ReminderPlanning.isPastCourseEnd(endsBeforeOverlap, 1792875599999L), "23:59:59.999+03:00 on 24 October")
        assertTrue(ReminderPlanning.isPastCourseEnd(endsBeforeOverlap, 1792875600000L), "00:00+03:00 on 25 October")
        assertFalse(ReminderPlanning.isPastCourseEnd(entry(startDate = "2026-03-01"), Long.MAX_VALUE))
        assertFalse(ReminderPlanning.isPastCourseEnd(entry(startDate = "2026-03-01", endDate = "bad"), Long.MAX_VALUE))
        assertFalse(
            ReminderPlanning.isPastCourseEnd(entry(startDate = "2026-03-01", endDate = "2026-02-30"), Long.MAX_VALUE),
            "java's strict ISO parse rejected 30 February too"
        )
    }

    @Test
    fun `the Tallinn date turns at the local midnight on either side of a switch`() {
        assertEquals("2026-03-28", ReminderPlanning.tallinnDate(1774735199999L), "2026-03-28T21:59:59.999Z")
        assertEquals("2026-03-29", ReminderPlanning.tallinnDate(1774735200000L), "2026-03-28T22:00:00Z = 00:00+02:00")
        assertEquals("2026-03-29", ReminderPlanning.tallinnDate(1774817999999L), "2026-03-29T20:59:59.999Z")
        assertEquals("2026-03-30", ReminderPlanning.tallinnDate(1774818000000L), "2026-03-29T21:00:00Z = 00:00+03:00")
        assertEquals("2026-10-24", ReminderPlanning.tallinnDate(1792875599999L), "2026-10-24T20:59:59.999Z")
        assertEquals("2026-10-25", ReminderPlanning.tallinnDate(1792875600000L), "2026-10-24T21:00:00Z = 00:00+03:00")
        assertEquals("2026-10-25", ReminderPlanning.tallinnDate(1792965599999L), "2026-10-25T21:59:59.999Z")
        assertEquals("2026-10-26", ReminderPlanning.tallinnDate(1792965600000L), "2026-10-25T22:00:00Z = 00:00+02:00")
        assertEquals("2026-03-28", ReminderPlanning.tallinnDate(MIDNIGHT_03_28))
        assertEquals("2026-03-29", ReminderPlanning.tallinnDate(MIDNIGHT_03_29))
        assertEquals("2026-10-24", ReminderPlanning.tallinnDate(MIDNIGHT_10_24))
        assertEquals("2026-10-25", ReminderPlanning.tallinnDate(MIDNIGHT_10_25))
    }

    private fun occurrenceAt(date: String, reminderTime: String, notBefore: Long): Long =
        assertNotNull(
            ReminderPlanning.nextValidOccurrence(entry(startDate = date, endDate = date, reminderTime = reminderTime), notBefore),
            "$date $reminderTime"
        )

    private fun entry(
        startDate: String,
        endDate: String? = null,
        type: ReminderType = ReminderType.DAYS,
        interval: Int = 1,
        weekdays: String = "",
        reminderTime: String = "08:00"
    ) = MedicationEntry(
        id = 42L,
        medicationId = 7L,
        startDate = startDate,
        endDate = endDate,
        reminderEnabled = true,
        reminderType = type,
        reminderIntervalDays = interval,
        reminderWeekdays = weekdays,
        reminderTime = reminderTime
    )

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR

        const val MIDNIGHT_03_28 = 1774648800000L
        const val MIDNIGHT_03_29 = 1774735200000L
        const val MIDNIGHT_10_24 = 1792789200000L
        const val MIDNIGHT_10_25 = 1792875600000L
    }
}
