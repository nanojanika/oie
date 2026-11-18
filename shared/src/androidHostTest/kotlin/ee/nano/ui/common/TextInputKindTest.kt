package ee.nano.ui.common

import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import org.junit.Assert.assertEquals
import org.junit.Test

class TextInputKindTest {

    @Test
    fun `each kind asks the keyboard for its capitals, autocorrect and action key`() {
        val expected = mapOf(
            TextInputKind.PERSON_NAME to Triple(KeyboardCapitalization.Words, false, ImeAction.Done),
            TextInputKind.ITEM_NAME to Triple(KeyboardCapitalization.Sentences, true, ImeAction.Next),
            TextInputKind.DOSAGE to Triple(KeyboardCapitalization.None, false, ImeAction.Done),
            TextInputKind.EMOJI to Triple(KeyboardCapitalization.None, false, ImeAction.Done),
            TextInputKind.FREE_TEXT to Triple(KeyboardCapitalization.Sentences, true, ImeAction.Unspecified),
            TextInputKind.TYPED_DATE to Triple(KeyboardCapitalization.None, false, ImeAction.Done)
        )

        val actual = TextInputKind.entries.associateWith {
            Triple(it.keyboardOptions.capitalization, it.keyboardOptions.autoCorrectEnabled, it.keyboardOptions.imeAction)
        }

        assertEquals(expected, actual)
    }

    @Test
    fun `no kind changes the keyboard type, so a typed date keeps its dot`() {
        assertEquals(
            TextInputKind.entries.associateWith { KeyboardType.Unspecified },
            TextInputKind.entries.associateWith { it.keyboardOptions.keyboardType }
        )
    }
}
