package ee.nano.sync

import ee.nano.domain.model.LinkedParent
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CoParentListenersTest {

    @get:Rule
    val appLog = AppLogRule()

    private val fake = FakeFirestore()
    private val coParents = CoParentListeners()

    @Before
    fun setUp() {
        stubAndroidLog()
        fake.seed("users/kid/linkedParents/pa", mapOf("nickname" to "Ema", "avatar" to "👩", "pairingCode" to "OLDCODE"))
        fake.seed("users/kid/linkedParents/pb", mapOf("nickname" to "Isa"))
    }

    @After
    fun tearDown() = unstubAndroidLog()

    private fun namesOf(childUid: String) = coParents.parentsOfChildren.value[childUid]?.sortedBy { it.uid }

    @Test
    fun `a linked child's parents are read from the child's own list with their names`() {
        coParents.listen(fake.db, "kid")
        fake.emit("users/kid/linkedParents")

        assertEquals(listOf(LinkedParent("pa", "Ema", "👩"), LinkedParent("pb", "Isa", "👤")), namesOf("kid"))
        assertEquals(listOf("users/kid/linkedParents"), fake.activeListenerPaths)
    }

    @Test
    fun `a parent who is unlinked from the child drops out of the names`() {
        coParents.listen(fake.db, "kid")
        fake.emit("users/kid/linkedParents")

        fake.remove("users/kid/linkedParents/pb")
        fake.emit("users/kid/linkedParents")

        assertEquals(listOf(LinkedParent("pa", "Ema", "👩")), namesOf("kid"))
    }

    @Test
    fun `listening twice keeps one listener and forgetting a child removes it and its names`() {
        coParents.listen(fake.db, "kid")
        coParents.listen(fake.db, "kid")
        fake.emit("users/kid/linkedParents")
        assertEquals(1, fake.activeListenerPaths.size)

        coParents.forget("kid")

        assertEquals(null, namesOf("kid"))
        assertEquals(emptyList<String>(), fake.activeListenerPaths)
    }

    @Test
    fun `a refused read leaves no names and the next listen tries again`() {
        coParents.listen(fake.db, "kid")
        fake.emit("users/kid/linkedParents")

        fake.emitError("users/kid/linkedParents")

        assertEquals(null, namesOf("kid"))
        coParents.listen(fake.db, "kid")
        fake.emit("users/kid/linkedParents")
        assertEquals(2, namesOf("kid")?.size)
    }

    @Test
    fun `a read refused right after linking is reported, so the names arrive on the retry without a restart`() {
        val failed = mutableListOf<String>()
        val delivered = mutableListOf<String>()
        val reporting = CoParentListeners(onFailed = { failed += it }, onDelivered = { delivered += it })
        reporting.listen(fake.db, "kid")

        fake.emitError("users/kid/linkedParents")

        assertEquals(listOf("kid"), failed)
        assertEquals(null, reporting.parentsOfChildren.value["kid"])

        reporting.listen(fake.db, failed.single())
        fake.emit("users/kid/linkedParents")

        assertEquals(listOf("kid"), delivered)
        assertEquals(2, reporting.parentsOfChildren.value["kid"]?.size)
    }

    @Test
    fun `the listeners follow the list of linked children and stop without a database`() {
        fake.seed("users/kid2/linkedParents/pa", mapOf("nickname" to "Ema"))

        coParents.keepOnly(fake.db, setOf("kid", "kid2"))
        fake.emit("users/kid/linkedParents")
        fake.emit("users/kid2/linkedParents")
        assertEquals(setOf("kid", "kid2"), coParents.parentsOfChildren.value.keys)

        coParents.keepOnly(fake.db, setOf("kid2"))
        assertEquals(setOf("kid2"), coParents.parentsOfChildren.value.keys)
        assertEquals(listOf("users/kid2/linkedParents"), fake.activeListenerPaths)

        coParents.keepOnly(null, setOf("kid2"))
        assertEquals(emptyList<String>(), fake.activeListenerPaths)
    }

    @Test
    fun `clearing on sign-out removes every listener and name`() {
        fake.seed("users/kid2/linkedParents/pa", mapOf("nickname" to "Ema"))
        coParents.listen(fake.db, "kid")
        coParents.listen(fake.db, "kid2")
        fake.emit("users/kid/linkedParents")
        fake.emit("users/kid2/linkedParents")

        coParents.clear()

        assertEquals(emptyMap<String, List<LinkedParent>>(), coParents.parentsOfChildren.value)
        assertEquals(emptyList<String>(), fake.activeListenerPaths)
    }
}
