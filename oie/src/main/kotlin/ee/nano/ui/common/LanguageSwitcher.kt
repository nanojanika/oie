package ee.nano.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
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
import androidx.compose.ui.unit.dp
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.EmojiSize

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
                imageVector = Icons.Default.Language,
                contentDescription = AppStrings.get("action.change_language", currentLanguage)
            )
        }
        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false }
        ) {
            DropdownMenuItem(
                text = { 
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = AppStrings.get("settings.lang.et", currentLanguage),
                            fontSize = EmojiSize.Display
                        )
                    }
                },
                onClick = {
                    onLanguageChanged(AppLanguage.ET)
                    showMenu = false
                },
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(64.dp).height(48.dp)
            )
            DropdownMenuItem(
                text = { 
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = AppStrings.get("settings.lang.en", currentLanguage),
                            fontSize = EmojiSize.Display
                        )
                    }
                },
                onClick = {
                    onLanguageChanged(AppLanguage.EN)
                    showMenu = false
                },
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(64.dp).height(48.dp)
            )
        }
    }
}
