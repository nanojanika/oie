package ee.nano.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.AppIcons
import ee.nano.util.AppLanguage
import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
fun LanguageSwitcher(
    onLanguageChanged: (AppLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentLanguage = LocalAppLanguage.current
    var showMenu by rememberSaveable { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(onClick = { showMenu = true }) {
            Icon(
                imageVector = AppIcons.Language,
                contentDescription = AppStrings.get("action.change_language", currentLanguage)
            )
        }
        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false }
        ) {
            languageOptions.forEach { (language, codeKey, nameKey) ->
                DropdownMenuItem(
                    text = {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                text = AppStrings.get(codeKey, currentLanguage),
                                modifier = Modifier.describedByParent()
                            )
                        }
                    },
                    onClick = {
                        onLanguageChanged(language)
                        showMenu = false
                    },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier
                        .width(64.dp)
                        .heightIn(min = MIN_TOUCH_TARGET)
                        .semantics { contentDescription = AppStrings.get(nameKey, currentLanguage) }
                )
            }
        }
    }
}

private val languageOptions = listOf(
    Triple(ET, "settings.lang.et", "settings.lang.et_name"),
    Triple(EN, "settings.lang.en", "settings.lang.en_name")
)
