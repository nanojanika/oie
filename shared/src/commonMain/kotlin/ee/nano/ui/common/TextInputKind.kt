package ee.nano.ui.common

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization

enum class TextInputKind(val keyboardOptions: KeyboardOptions) {
    PERSON_NAME(
        KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Done)
    ),
    ITEM_NAME(
        KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, autoCorrectEnabled = true, imeAction = ImeAction.Next)
    ),
    DOSAGE(
        KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done)
    ),
    EMOJI(
        KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done)
    ),
    FREE_TEXT(
        KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, autoCorrectEnabled = true)
    ),
    TYPED_DATE(
        KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done)
    )
}

@Composable
fun rememberDoneClearsFocus(): KeyboardActions {
    val focusManager = LocalFocusManager.current
    return remember(focusManager) { KeyboardActions(onDone = { focusManager.clearFocus() }) }
}
