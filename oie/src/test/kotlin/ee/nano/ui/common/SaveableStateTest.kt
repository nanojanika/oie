package ee.nano.ui.common

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import ee.nano.domain.enum.TimeSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SaveableStateTest {

    private val scope = SaverScope { true }

    @Test
    fun `an enum is saved by name and an unknown name restores nothing`() {
        val saver = enumStateSaver<TimeSlot>()

        val saved = with(saver) { scope.save(mutableStateOf(TimeSlot.EVENING)) }!!

        assertEquals("EVENING", saved)
        assertEquals(TimeSlot.EVENING, saver.restore(saved)!!.value)
        assertNull(saver.restore("DUSK"))
    }

    @Test
    fun `a set keeps its order`() {
        val saver = setStateSaver<String>()

        val saved = with(saver) { scope.save(mutableStateOf(linkedSetOf("b", "a", "c"))) }!!

        assertEquals(listOf("b", "a", "c"), saver.restore(saved)!!.value.toList())
    }

    @Test
    fun `a recreation keeps the opening and a new opening gets a new number`() {
        val counter = OpeningCounter()
        val first = counter.sessionFor(isOpen = true)
        assertEquals(first, counter.sessionFor(isOpen = true))

        val saved = with(OpeningCounter.StateSaver) { scope.save(counter) }!!
        val recreated = OpeningCounter.StateSaver.restore(saved)!!
        assertEquals(first, recreated.sessionFor(isOpen = true))

        val afterDeath = OpeningCounter.StateSaver.restore(saved)!!
        assertEquals(first, afterDeath.sessionFor(isOpen = false))
        assertEquals(first + 1, afterDeath.sessionFor(isOpen = true))
    }
}
