package ee.nano.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.UserProfile
import ee.nano.ui.diary.ChildFilterBar
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SharedContextPersonSelectionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun personChipsForwardExactExclusiveTargetToOwner() {
        val selectedTargets = mutableListOf<String?>()

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    ChildFilterBar(
                        linkedChildren = listOf(LinkedChild("child-1", "Child", "🐱", 0)),
                        selectedUids = emptySet(),
                        dependents = listOf(DependentPerson("dependent-1", "Dependent", "🐻", 0)),
                        selectedDepIds = emptySet(),
                        showOwnData = true,
                        profile = UserProfile(nickname = "Me", avatar = "🦊"),
                        onSelectPerson = { selectedTargets += it },
                        showOwnChip = true
                    )
                }
            }
        }

        composeRule.onNodeWithText("🦊 Me").performClick()
        composeRule.onNodeWithText("🐱 Child").performClick()
        composeRule.onNodeWithText("🐻 Dependent").performClick()

        composeRule.runOnIdle {
            assertEquals(listOf(null, "child-1", "dependent-1"), selectedTargets)
        }
    }
}
