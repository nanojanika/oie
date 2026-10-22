package ee.nano.util

import kotlin.test.Test
import kotlin.test.assertEquals

class NicknameLabelsTest {

    @Test
    fun `a blank or missing nickname reads as the kind's label in each language`() {
        assertEquals("Child", displayNickname("", NicknameKind.CHILD, AppLanguage.EN))
        assertEquals("Laps", displayNickname(null, NicknameKind.CHILD, AppLanguage.ET))
        assertEquals("Parent", displayNickname("  ", NicknameKind.PARENT, AppLanguage.EN))
        assertEquals("Vanem", displayNickname("", NicknameKind.PARENT, AppLanguage.ET))
        assertEquals("Person", displayNickname("", NicknameKind.PERSON, AppLanguage.EN))
        assertEquals("Isik", displayNickname(null, NicknameKind.PERSON, AppLanguage.ET))
    }

    @Test
    fun `a legacy stored fallback from older builds reads as its own label`() {
        assertEquals("Child", displayNickname("Laps", NicknameKind.CHILD, AppLanguage.EN))
        assertEquals("Laps", displayNickname("Laps", NicknameKind.CHILD, AppLanguage.ET))
        assertEquals("Parent", displayNickname("Vanem", NicknameKind.PARENT, AppLanguage.EN))
        assertEquals("Person", displayNickname("Isik", NicknameKind.PERSON, AppLanguage.EN))
        assertEquals("Child", displayNickname(" Laps ", NicknameKind.CHILD, AppLanguage.EN))
        assertEquals("Vanem", displayNickname("Vanem", NicknameKind.PERSON, AppLanguage.EN))
        assertEquals("Laps", displayNickname("Laps", NicknameKind.PERSON, AppLanguage.EN))
    }

    @Test
    fun `any other nickname is shown as stored`() {
        assertEquals("Mari", displayNickname("Mari", NicknameKind.CHILD, AppLanguage.EN))
        assertEquals("Lapsuke", displayNickname("Lapsuke", NicknameKind.CHILD, AppLanguage.EN))
        assertEquals("laps", displayNickname("laps", NicknameKind.CHILD, AppLanguage.EN))
    }

    @Test
    fun `a missing nickname is left out of a parent's link doc`() {
        assertEquals(mapOf("avatar" to "🦊"), ee.nano.data.remote.linkedChildToFirestore("", "🦊"))
        assertEquals(mapOf("nickname" to "Mari", "avatar" to "🐻"), ee.nano.data.remote.linkedChildToFirestore("Mari", "🐻"))
    }

    @Test
    fun `the owner's own name is the nickname - else Minu or Mine`() {
        assertEquals("Mari", ownDisplayName("Mari", AppLanguage.EN))
        assertEquals("Mine", ownDisplayName("  ", AppLanguage.EN))
        assertEquals("Minu", ownDisplayName(null, AppLanguage.ET))
    }
}
