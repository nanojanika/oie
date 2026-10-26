package ee.nano.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LaunchNavigationHandOffTest {

    private val course = LaunchNavigation.DiaryMedication(targetUid = "kid", entryId = 42, entryIdIsRemote = true)

    @Test
    fun `a tap waits until the shell reports it handled`() {
        val handOff = LaunchNavigationHandOff()
        assertNull(handOff.pending.value)
        handOff.offer(course)
        assertEquals(course, handOff.pending.value)
        handOff.consume(course)
        assertNull(handOff.pending.value)
    }

    @Test
    fun `a later tap replaces one not yet handled, and handling the old one keeps the new`() {
        val handOff = LaunchNavigationHandOff()
        handOff.offer(course)
        handOff.offer(LaunchNavigation.Settings)
        assertEquals(LaunchNavigation.Settings, handOff.pending.value)
        handOff.consume(course)
        assertEquals(LaunchNavigation.Settings, handOff.pending.value)
    }

    @Test
    fun `an equal tap after the consume is pending again`() {
        val handOff = LaunchNavigationHandOff()
        handOff.offer(course)
        handOff.consume(course.copy())
        assertNull(handOff.pending.value)
        handOff.offer(course.copy())
        assertEquals(course, handOff.pending.value)
    }
}
