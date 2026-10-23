package ee.nano.ui.common

import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PersonTarget
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class ContextPersonLabelTest {

    private val child = LinkedChild(uid = "child-uid", nickname = "Mia", avatar = "🦊", colorIndex = 0)
    private val dependent = DependentPerson(id = "dep-id", nickname = "Isa", avatar = "👴", colorIndex = 0)

    @Test
    fun `a listed child or dependent is named by avatar and nickname`() {
        assertEquals("🦊 Mia", label(PersonTarget.LinkedChild("child-uid"), AppLanguage.EN))
        assertEquals("👴 Isa", label(PersonTarget.ManagedDependent("dep-id"), AppLanguage.EN))
    }

    @Test
    fun `a child or dependent missing from the loaded lists is named by its kind's label in the app language`() {
        assertEquals("👤 Child", label(PersonTarget.LinkedChild("gone-uid"), AppLanguage.EN))
        assertEquals("👤 Laps", label(PersonTarget.LinkedChild("gone-uid"), AppLanguage.ET))
        assertEquals("👤 Person", label(PersonTarget.ManagedDependent("gone-id"), AppLanguage.EN))
        assertEquals("👤 Isik", label(PersonTarget.ManagedDependent("gone-id"), AppLanguage.ET))
    }

    private fun label(target: PersonTarget, lang: AppLanguage) =
        personLabel(target, profile = null, linkedChildren = listOf(child), dependents = listOf(dependent), lang = lang)
}
