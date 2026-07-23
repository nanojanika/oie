package com.oie.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.oie.R
import com.oie.ui.theme.OieTheme
import java.util.Locale

data class LanguageOption(val locale: Locale, val displayName: String)

@Composable
fun LanguageSwitcher(
    currentLocale: Locale,
    availableLanguages: List<LanguageOption>,
    onLanguageSelected: (Locale) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.clip(MaterialTheme.shapes.small)
        ) {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = stringResource(R.string.change_language),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .background(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium
                )
                .clip(MaterialTheme.shapes.medium)
        ) {
            availableLanguages.forEach { languageOption ->
                val isSelected = languageOption.locale == currentLocale
                DropdownMenuItem(
                    text = {
                        Text(
                            text = languageOption.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    },
                    onClick = {
                        onLanguageSelected(languageOption.locale)
                        expanded = false
                    },
                    modifier = Modifier
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .background(
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(4.dp)
                        )
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun LanguageSwitcherPreview() {
    OieTheme {
        LanguageSwitcher(
            currentLocale = Locale("en"),
            availableLanguages = listOf(
                LanguageOption(Locale("et"), "Eesti"),
                LanguageOption(Locale("en"), "English")
            ),
            onLanguageSelected = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
fun LanguageSwitcherExpandedPreview() {
    OieTheme {
        var currentLocale by remember { mutableStateOf(Locale("et")) }
        val availableLanguages = listOf(
            LanguageOption(Locale("et"), "Eesti"),
            LanguageOption(Locale("en"), "English")
        )
        Box {
            LanguageSwitcher(
                currentLocale = currentLocale,
                availableLanguages = availableLanguages,
                onLanguageSelected = { newLocale -> currentLocale = newLocale }
            )
            DropdownMenu(
                expanded = true,
                onDismissRequest = {  }
            ) {
                availableLanguages.forEach { languageOption ->
                    val isSelected = languageOption.locale == currentLocale
                    DropdownMenuItem(
                        text = { Text(languageOption.displayName, style = MaterialTheme.typography.bodyLarge, color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface) },
                        onClick = { currentLocale = languageOption.locale },
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .background(
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(4.dp)
                            )
                    )
                }
            }
        }
    }
}