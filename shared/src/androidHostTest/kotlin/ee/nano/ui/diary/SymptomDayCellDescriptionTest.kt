package ee.nano.ui.diary

import android.app.Application
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import ee.nano.domain.enum.PollenSeverity
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.calendarDayDescription
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SymptomDayCellDescriptionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val day = CalendarDay(dateStr = "2026-05-06", dayNum = 6, pollenMaxSeverity = PollenSeverity.MODERATE, isToday = true)
    private val padding = CalendarDay(dateStr = "2026-05-07", isPadding = true)
    private val lang = mutableStateOf(AppLanguage.ET)
    private val marked = mutableStateOf(false)
    private val readOnly = mutableStateOf(false)

    private fun show() = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides lang.value) {
            MaterialTheme {
                Row {
                    SymptomDayCell(
                        day = day,
                        isMarked = marked.value,
                        isReadOnly = readOnly.value,
                        modifier = Modifier.weight(1f),
                        onClick = {},
                        onLongClick = {}
                    )
                    SymptomDayCell(day = padding, isMarked = false, modifier = Modifier.weight(1f), onClick = {}, onLongClick = {})
                }
            }
        }
    }

    private fun dayNode() = composeRule.onNodeWithTag("symptom-day-${day.dateStr}", useUnmergedTree = true).fetchSemanticsNode()

    private fun descriptionOf(date: String): List<String>? =
        composeRule.onNodeWithTag("symptom-day-$date", useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ContentDescription)

    @Test
    fun `a day reads its calendar sentence and follows mark and language changes`() {
        show()
        assertEquals(listOf(calendarDayDescription(day, AppLanguage.ET, isMarked = false)), descriptionOf(day.dateStr))

        composeRule.runOnIdle { marked.value = true }
        assertEquals(listOf(calendarDayDescription(day, AppLanguage.ET, isMarked = true)), descriptionOf(day.dateStr))

        composeRule.runOnIdle { lang.value = AppLanguage.EN }
        assertEquals(listOf(calendarDayDescription(day, AppLanguage.EN, isMarked = true)), descriptionOf(day.dateStr))
    }

    @Test
    fun `a recomposition that keeps the day, mark and language keeps the built sentence`() {
        show()
        val first = descriptionOf(day.dateStr)!!.single()

        composeRule.runOnIdle { readOnly.value = true }
        assertNull(dayNode().config.getOrNull(SemanticsActions.OnLongClick))
        assertSame("rebuilt on a recomposition", first, descriptionOf(day.dateStr)!!.single())

        composeRule.runOnIdle { marked.value = true }
        assertNotSame("kept after the mark changed", first, descriptionOf(day.dateStr)!!.single())
    }

    @Test
    fun `TalkBack's merged node announces the sentence`() {
        show()
        val merged = composeRule.onNodeWithTag("symptom-day-${day.dateStr}").fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ContentDescription)
        assertEquals(listOf(calendarDayDescription(day, AppLanguage.ET, isMarked = false)), merged)
    }

    @Test
    fun `a padding day has no description`() {
        show()
        assertNull(descriptionOf(padding.dateStr))
    }
}
