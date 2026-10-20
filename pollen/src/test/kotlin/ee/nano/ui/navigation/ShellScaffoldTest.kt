package ee.nano.ui.navigation

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.DefaultTab
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.NavSection
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.common.UndoController
import ee.nano.ui.common.rememberWindowSizeClass
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ShellScaffoldTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `a phone window shows the bottom bar below the section and the undo offer above the bar`() {
        show { ProvideAppWindow { Shell(shellNavigation(rememberWindowSizeClass())) } }

        val items = items()
        assertEquals(NavSection.entries.size, items.size)
        assertTrue("the items share one row", items.all { it.top == items.first().top })
        assertTrue("the section ends above the bar", bounds(SECTION).bottom <= items.first().top)
        assertTrue("the undo offer sits above the bar", undoBounds().bottom <= items.first().top)
    }

    @Test
    @Config(qualifiers = "w900dp-h700dp")
    fun `a wide window shows the rail beside the section and the undo offer right of the rail`() {
        show { ProvideAppWindow { Shell(shellNavigation(rememberWindowSizeClass())) } }

        val items = items()
        val railRight = items.maxOf { it.right }
        assertEquals(NavSection.entries.size, items.size)
        assertTrue("the items share one column", items.all { it.left == items.first().left })
        assertTrue("the section starts right of the rail", bounds(SECTION).left >= railRight)
        assertTrue("the undo offer starts right of the rail", undoBounds().left >= railRight)
    }

    @Test
    @Config(qualifiers = "w800dp-h400dp")
    fun `a short window shows icons only`() {
        show { ProvideAppWindow { Shell(shellNavigation(rememberWindowSizeClass())) } }

        assertEquals(NavSection.entries.size, items().size)
        NavSection.entries.forEach { section ->
            assertTrue(
                "${section.name} must have no text label",
                composeRule.onAllNodes(hasText(section.label(AppLanguage.ET))).fetchSemanticsNodes().isEmpty()
            )
        }
    }

    @Test
    fun `the section keeps its saved state when the bar and the rail swap`() {
        var navigation by mutableStateOf(ShellNavigation.BAR)
        show {
            ShellScaffold(navigation = navigation, activeSection = NavSection.POLLEN, startSection = NavSection.POLLEN, onSelect = {}) {
                var taps by rememberSaveable { mutableIntStateOf(0) }
                Button(onClick = { taps++ }) { Text("taps $taps") }
            }
        }
        composeRule.onNodeWithText("taps 0").performClick()
        composeRule.onNodeWithText("taps 1").assertExists()

        navigation = ShellNavigation.RAIL
        composeRule.waitForIdle()
        composeRule.onNodeWithText("taps 1").assertExists()

        navigation = ShellNavigation.ICON_BAR
        composeRule.waitForIdle()
        composeRule.onNodeWithText("taps 1").assertExists()
    }

    @Test
    fun `each section keeps its scroll and saved state while another section shows`() {
        var active by mutableStateOf(NavSection.SETTINGS)
        val scrolls = mutableMapOf<NavSection, ScrollState>()
        show {
            ShellScaffold(navigation = ShellNavigation.BAR, activeSection = active, startSection = NavSection.POLLEN, onSelect = { active = it }) {
                val section = active
                val scroll = rememberScrollState().also { scrolls[section] = it }
                var subTab by rememberSaveable { mutableIntStateOf(0) }
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Button(onClick = { subTab++ }) { Text("${section.name} sub-tab $subTab") }
                    Box(Modifier.height(5_000.dp))
                }
            }
        }
        composeRule.onNodeWithText("SETTINGS sub-tab 0").performClick()
        composeRule.runOnIdle { runBlocking { scrolls.getValue(NavSection.SETTINGS).scrollTo(SCROLL_PX) } }

        active = NavSection.DIARY
        composeRule.onNodeWithText("DIARY sub-tab 0").assertExists()
        composeRule.runOnIdle { assertEquals(0, scrolls.getValue(NavSection.DIARY).value) }

        active = NavSection.SETTINGS
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(SCROLL_PX, scrolls.getValue(NavSection.SETTINGS).value) }
        composeRule.onNodeWithText("SETTINGS sub-tab 1").assertExists()
    }

    @Test
    fun `a section's saved state outlives the shell leaving composition, as under the profile editor`() {
        var editorOpen by mutableStateOf(false)
        show {
            val sectionStates = rememberSaveableStateHolder()
            if (editorOpen) {
                Text("editor")
            } else {
                ShellScaffold(navigation = ShellNavigation.BAR, activeSection = NavSection.ANALYSIS, startSection = NavSection.POLLEN, onSelect = {}, sectionStates = sectionStates) {
                    var taps by rememberSaveable { mutableIntStateOf(0) }
                    Button(onClick = { taps++ }) { Text("taps $taps") }
                }
            }
        }
        composeRule.onNodeWithText("taps 0").performClick()
        editorOpen = true
        composeRule.onNodeWithText("editor").assertExists()
        editorOpen = false
        composeRule.onNodeWithText("taps 1").assertExists()
    }

    @Test
    fun `a new generation starts the section afresh`() {
        var generations by mutableStateOf(IntArray(NavSection.entries.size))
        show {
            val sectionStates = rememberSaveableStateHolder()
            ShellScaffold(
                navigation = ShellNavigation.BAR, activeSection = NavSection.DIARY, startSection = NavSection.DIARY, onSelect = {},
                sectionKey = sectionStateKey(NavSection.DIARY, generations), sectionStates = sectionStates
            ) {
                var taps by rememberSaveable { mutableIntStateOf(0) }
                Button(onClick = { taps++ }) { Text("taps $taps") }
            }
        }
        composeRule.onNodeWithText("taps 0").performClick()
        composeRule.onNodeWithText("taps 1").assertExists()
        generations = generations.copyOf().also { it[NavSection.DIARY.ordinal]++ }
        composeRule.onNodeWithText("taps 0").assertExists()
        assertEquals("DIARY#1", sectionStateKey(NavSection.DIARY, generations))
    }

    @Test
    fun `back on another section returns to the start section`() {
        var active by mutableStateOf(NavSection.ANALYSIS)
        lateinit var dispatcher: OnBackPressedDispatcher
        show {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            ShellScaffold(navigation = ShellNavigation.BAR, activeSection = active, startSection = NavSection.DIARY, onSelect = { active = it }) {
                Text("section ${active.name}")
            }
        }
        composeRule.runOnIdle { assertTrue(dispatcher.hasEnabledCallbacks()) }
        composeRule.runOnUiThread { dispatcher.onBackPressed() }
        composeRule.onNodeWithText("section DIARY").assertExists()
        composeRule.runOnIdle { assertFalse(dispatcher.hasEnabledCallbacks()) }
    }

    @Test
    fun `a section's own back handler wins over the shell's`() {
        var active by mutableStateOf(NavSection.SETTINGS)
        var sheetOpen by mutableStateOf(true)
        lateinit var dispatcher: OnBackPressedDispatcher
        show {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            ShellScaffold(navigation = ShellNavigation.BAR, activeSection = active, startSection = NavSection.POLLEN, onSelect = { active = it }) {
                if (sheetOpen) BackHandler { sheetOpen = false }
            }
        }
        composeRule.runOnUiThread { dispatcher.onBackPressed() }
        composeRule.runOnIdle {
            assertFalse(sheetOpen)
            assertEquals(NavSection.SETTINGS, active)
        }
        composeRule.runOnUiThread { dispatcher.onBackPressed() }
        composeRule.runOnIdle { assertEquals(NavSection.POLLEN, active) }
    }

    @Test
    fun `the start section is the home view, Oietolm before setup`() {
        assertEquals(NavSection.POLLEN, startSection(setupPending = true, resolvedDefaultTab = DefaultTab.SYMPTOM))
        assertEquals(NavSection.POLLEN, startSection(setupPending = false, resolvedDefaultTab = DefaultTab.POLLEN))
        assertEquals(NavSection.DIARY, startSection(setupPending = false, resolvedDefaultTab = DefaultTab.SYMPTOM))
        assertEquals(NavSection.DIARY, startSection(setupPending = false, resolvedDefaultTab = DefaultTab.ALLERGY))
        assertEquals(DiarySubTab.ALLERGY, homeDiarySubTab(DefaultTab.ALLERGY))
        assertEquals(DiarySubTab.SYMPTOM, homeDiarySubTab(DefaultTab.POLLEN))
        assertEquals(DiarySubTab.SYMPTOM, homeDiarySubTab(null))
    }

    @Composable
    private fun Shell(navigation: ShellNavigation) {
        ShellScaffold(navigation = navigation, activeSection = NavSection.POLLEN, startSection = NavSection.POLLEN, onSelect = {}) {
            Box(Modifier.fillMaxSize().testTag(SECTION))
        }
    }

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            PollenPreviewTheme {
                val scope = rememberCoroutineScope()
                val undo = remember {
                    UndoController(scope, timeoutMillis = { UNDO_TIMEOUT_MILLIS }).apply { notify(UNDO_MESSAGE) }
                }
                CompositionLocalProvider(LocalUndoController provides undo, content = content)
            }
        }
    }

    private fun items(): List<Rect> = composeRule.onAllNodes(isSelectable()).fetchSemanticsNodes().map { it.boundsInRoot }

    private fun bounds(tag: String): Rect = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun undoBounds(): Rect = composeRule.onNodeWithText(UNDO_MESSAGE).fetchSemanticsNode().boundsInRoot

    private companion object {
        const val SECTION = "section"
        const val SCROLL_PX = 700
        const val UNDO_MESSAGE = "Undo offer"
        const val UNDO_TIMEOUT_MILLIS = 3_600_000L
    }
}
