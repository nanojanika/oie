package ee.nano.ui.diary

import android.app.Application
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.StudyVariant
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.CONTEXT_MENU_TAG
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.common.chipWidths
import ee.nano.ui.common.menuHeightLimit
import ee.nano.ui.diary.CalendarWeekViewTest.Companion.ready
import ee.nano.ui.theme.PollenPreviewTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w360dp-h640dp-port-mdpi")
class DiaryHeaderMenusTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val chosenPersons = mutableListOf<String?>()
    private val chosenStations = mutableListOf<PollenStation>()
    private val touchedDays = mutableListOf<String>()

    private val actions = previewCalendarActions.copy(
        onPersonTargetChanged = { chosenPersons += it },
        onSelectedStationChanged = { chosenStations += it },
        onDayTap = { touchedDays += it },
        onSymptomDayTap = { day, _ -> touchedDays += day }
    )

    private val family = CalendarSectionState(
        calendarState = ready(2026, 11),
        activeProfile = UserProfile(nickname = "Mari", avatar = "🦊"),
        activeTargetName = "Mari",
        linkedChildren = listOf(LinkedChild(uid = "child", nickname = "Jüri", avatar = "🐻", colorIndex = 0)),
        dependents = listOf(DependentPerson(id = "dependent", nickname = "Vanaisa", avatar = "👴", colorIndex = 1))
    )

    @Composable
    private fun Diary(state: CalendarSectionState, variant: StudyVariant) {
        PollenPreviewTheme {
            ProvideAppWindow { CalendarSectionView(state = state, actions = actions, studyVariant = variant) }
        }
    }

    private fun show(state: CalendarSectionState = family, variant: StudyVariant = StudyVariant.A) =
        composeRule.setContent { Diary(state, variant) }

    private fun chip(name: String) = composeRule.onNode(
        SemanticsMatcher("starts with $name") { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("$name ") } == true
        }
    )

    private fun row(description: String) = composeRule.onNode(hasContentDescription(description))

    private fun menus() = composeRule.onAllNodes(hasTestTag(CONTEXT_MENU_TAG))

    private fun rowDescriptions(): List<String> = composeRule
        .onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(CONTEXT_MENU_TAG)))
        .fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].single() }

    @Test
    fun `choosing a person applies it once and closes the menu`() {
        show()
        chip("Isik").performClick()
        menus().assertCountEquals(1)

        row("👴 Vanaisa, hallatav isik, valimata").performClick()

        menus().assertCountEquals(0)
        assertEquals(listOf<String?>("dependent"), chosenPersons)
        assertEquals(emptyList<PollenStation>(), chosenStations)
    }

    @Test
    fun `choosing oneself gives no person id`() {
        show(family.copy(selectedContext = SelectedAppContext(activePerson = PersonTarget.LinkedChild("child"))))
        chip("Isik").performClick()
        row("🦊 Mari, sinu andmed, valimata").performClick()
        assertEquals(listOf<String?>(null), chosenPersons)
    }

    @Test
    fun `choosing a station applies it once and closes the menu`() {
        show()
        chip("Asukoht").performClick()
        menus().assertCountEquals(1)

        row("Pärnu, valimata").performClick()

        menus().assertCountEquals(0)
        assertEquals(listOf(PollenStation.PARNU), chosenStations)
        assertEquals(emptyList<String?>(), chosenPersons)
    }

    private fun menuWindow(): View = WindowInspector.getGlobalWindowViews().last()

    private fun pressSystemKey(keyCode: Int) {
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action -> menuWindow().dispatchKeyEvent(KeyEvent(action, keyCode)) }
    }

    private fun tapOutside() {
        val flags = (menuWindow().layoutParams as WindowManager.LayoutParams).flags
        val passesTapsOn = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        assertEquals("the menu window lets no tap through to the calendar", 0, flags and passesTapsOn)
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, OUTSIDE_PX, OUTSIDE_PX, 0)
        menuWindow().dispatchTouchEvent(event)
        event.recycle()
    }

    @Test
    fun `back, escape and a tap outside close either menu without a change`() {
        show()
        val closings = listOf<() -> Unit>(
            { pressSystemKey(KeyEvent.KEYCODE_BACK) },
            { pressSystemKey(KeyEvent.KEYCODE_ESCAPE) },
            { tapOutside() }
        )
        listOf("Isik", "Asukoht").forEach { name ->
            closings.forEachIndexed { index, close ->
                chip(name).performClick()
                menus().assertCountEquals(1)
                composeRule.runOnIdle(close)
                assertEquals("$name, way $index", 0, menus().fetchSemanticsNodes().size)
            }
        }
        assertEquals(emptyList<String?>(), chosenPersons)
        assertEquals(emptyList<PollenStation>(), chosenStations)
        assertEquals(emptyList<String>(), touchedDays)
    }

    @Test
    fun `the keyboard opens the menu, and focus comes back to the chip when it closes`() {
        lateinit var inputModes: InputModeManager
        composeRule.setContent {
            inputModes = LocalInputModeManager.current
            Diary(family, StudyVariant.A)
        }
        composeRule.runOnIdle { inputModes.requestInputMode(InputMode.Keyboard) }
        chip("Isik").requestFocus()
        chip("Isik").performKeyInput { pressKey(Key.Enter) }
        menus().assertCountEquals(1)

        row("🐻 Jüri, seotud laps, valimata").performClick()

        menus().assertCountEquals(0)
        assertEquals(listOf<String?>("child"), chosenPersons)
        chip("Isik").assertIsFocused()
    }

    @Test
    fun `each chip is one button that says its value and that it is a menu`() {
        show()
        listOf("Isik" to "Isik 🦊 Mari", "Asukoht" to "Asukoht Tallinn").forEach { (name, spoken) ->
            composeRule.onAllNodes(hasContentDescription(spoken)).assertCountEquals(1)
            chip(name).assertHasClickAction()
            chip(name).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "menüü, suletud"))
            assertEquals("Ava valikud", chip(name).fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.label)
        }
        chip("Isik").performClick()
        chip("Isik").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "menüü, avatud"))
    }

    @Test
    fun `rows say name, type and choice once, in the order of the panel`() {
        val chosen = family.copy(selectedContext = SelectedAppContext(activePerson = PersonTarget.LinkedChild("child")))
        var panel by mutableStateOf(true)
        composeRule.setContent {
            if (panel) {
                PollenPreviewTheme {
                    ChildFilterBar(
                        linkedChildren = chosen.linkedChildren,
                        selectedUids = setOf("child"),
                        dependents = chosen.dependents,
                        selectedDepIds = emptySet(),
                        showOwnData = false,
                        profile = chosen.activeProfile,
                        onSelectPerson = {},
                        showOwnChip = true
                    )
                }
            } else {
                Diary(chosen, StudyVariant.A)
            }
        }
        val inPanel = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.ContentDescription].single() }
        panel = false
        chip("Isik").performClick()

        assertEquals(listOf("🦊 Mari, sinu andmed, valimata", "🐻 Jüri, seotud laps, valitud", "👴 Vanaisa, hallatav isik, valimata"), rowDescriptions())
        assertEquals(inPanel, rowDescriptions())
    }

    @Test
    fun `the location menu lists every station in order and explains the choice`() {
        show()
        chip("Asukoht").performClick()
        assertEquals(PollenStation.entries.map { "${it.nameEt}, ${if (it == PollenStation.TALLINN) "valitud" else "valimata"}" }, rowDescriptions())
        composeRule.onNode(hasText("Valitud asukoht määrab", substring = true)).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-mdpi")
    fun `the last of ten persons can be reached in landscape at font 2`() {
        RuntimeEnvironment.setFontScale(2f)
        val children = (1..9).map { LinkedChild(uid = "child-$it", nickname = "Laps $it", avatar = "🐻", colorIndex = it % 8) }
        show(family.copy(linkedChildren = children, dependents = emptyList()))
        chip("Isik").performClick()
        assertEquals(10, rowDescriptions().size)

        row("🐻 Laps 9, seotud laps, valimata").performScrollTo().assertIsDisplayed().performClick()

        assertEquals(listOf<String?>("child-9"), chosenPersons)
        menus().assertCountEquals(0)
    }

    @Test
    fun `rows are at least 48 dp high`() {
        show()
        chip("Asukoht").performClick()
        val bounds = row("Tartu, valimata").getUnclippedBoundsInRoot()
        assertTrue("${bounds.bottom - bounds.top}", bounds.bottom - bounds.top >= MIN_TOUCH_TARGET)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `both chips stay on screen and the title gives way when they do not fit`() {
        RuntimeEnvironment.setFontScale(2f)
        show(family.copy(selectedContext = SelectedAppContext(activePerson = PersonTarget.ManagedDependent("dependent"))))
        val width = composeRule.onAllNodes(isRoot())[0].getUnclippedBoundsInRoot().right
        listOf("Isik", "Asukoht").forEach { name ->
            val bounds = chip(name).getUnclippedBoundsInRoot()
            assertTrue("$name $bounds", bounds.left >= 0.dp && bounds.right <= width && bounds.right - bounds.left >= MIN_TOUCH_TARGET)
        }
        assertTrue(chip("Isik").getUnclippedBoundsInRoot().right <= chip("Asukoht").getUnclippedBoundsInRoot().left)
        composeRule.onNode(hasText("Päevik")).assertIsNotDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the title stays when everything fits`() {
        show()
        composeRule.onNode(hasText("Päevik")).assertIsDisplayed()
    }

    @Test
    fun `the chips share the room when their values do not fit`() {
        assertEquals(100 to 80, chipWidths(100, 80, 200))
        assertEquals(120 to 80, chipWidths(170, 80, 200))
        assertEquals(100 to 100, chipWidths(170, 150, 200))
        assertEquals(60 to 140, chipWidths(60, 150, 200))
    }

    @Test
    fun `a menu is no taller than the room between its chip and the system bars`() {
        assertEquals(448.dp, menuHeightLimit(windowHeight = 640.dp, chipBottom = 64.dp, systemBars = 80.dp))
        assertEquals(168.dp, menuHeightLimit(windowHeight = 360.dp, chipBottom = 64.dp, systemBars = 80.dp))
        assertEquals(MIN_TOUCH_TARGET * 3, menuHeightLimit(windowHeight = 200.dp, chipBottom = 64.dp, systemBars = 80.dp))
    }

    @Test
    fun `before the profile is set up a guest has no own row, and no person menu at all without a family`() {
        val guest = mutableStateOf(family.copy(activeProfile = UserProfile(nickname = "")))
        composeRule.setContent { Diary(guest.value, StudyVariant.A) }
        chip("Isik").performClick()
        assertEquals(listOf("🐻 Jüri, seotud laps, valimata", "👴 Vanaisa, hallatav isik, valimata"), rowDescriptions())
        row("🐻 Jüri, seotud laps, valimata").performClick()

        guest.value = guest.value.copy(linkedChildren = emptyList(), dependents = emptyList())
        composeRule.onNode(hasContentDescription("Isik 👤 Külaline")).assertHasNoClickAction()
        chip("Asukoht").assertHasClickAction()
    }

    @Test
    fun `a read-only person can be left through the menu`() {
        show(
            family.copy(
                isInactive = true,
                readOnlyReason = DiaryReadOnlyReason.ChildInactive("Jüri"),
                selectedContext = SelectedAppContext(activePerson = PersonTarget.LinkedChild("child"))
            )
        )
        chip("Isik").performClick()
        row("🦊 Mari, sinu andmed, valimata").performClick()
        assertEquals(listOf<String?>(null), chosenPersons)
    }

    @Test
    fun `study variant B has the same menus`() {
        show(variant = StudyVariant.B)
        composeRule.onNodeWithTag(UNIFIED_CALENDAR_TAG).assertExists()
        chip("Isik").performClick()
        row("🐻 Jüri, seotud laps, valimata").performClick()
        assertEquals(listOf<String?>("child"), chosenPersons)
    }

    @Test
    fun `an open menu stays open when the screen turns`() {
        val portrait = mutableStateOf(true)
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            val window = object : WindowInfo {
                override val isWindowFocused = true
                override val containerSize = if (portrait.value) IntSize(360, 640) else IntSize(640, 360)
            }
            CompositionLocalProvider(LocalWindowInfo provides window) { Diary(family, StudyVariant.A) }
        }
        chip("Asukoht").performClick()

        portrait.value = false
        tester.emulateSavedInstanceStateRestore()

        menus().assertCountEquals(1)
        row("Tartu, valimata").performClick()
        assertEquals(listOf(PollenStation.TARTU), chosenStations)
    }

    private companion object {
        const val OUTSIDE_PX = -20f
    }
}
