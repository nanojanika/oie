package ee.nano.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.StudyVariant
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.enum.ThemeMode.DARK
import ee.nano.domain.enum.ThemeMode.LIGHT
import ee.nano.domain.enum.ThemeMode.SYSTEM
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.ui.diary.SectionLabel
import ee.nano.ui.theme.AppIcons
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.ui.theme.Spacing

@Composable
internal fun StartViewPicker(startView: StartView, lang: AppLanguage, onSelect: (StartView) -> Unit) {
    SectionLabel(AppStrings.get("settings.start_view", lang))
    RadioOptions(
        options = StartView.entries.map { it to it.section.label(lang) },
        selected = startView,
        onSelect = onSelect
    )
    HorizontalDivider()
}

@Composable
internal fun DiaryTabPicker(diaryTab: DiarySubTab, lang: AppLanguage, onSelect: (DiarySubTab) -> Unit) {
    SectionLabel(AppStrings.get("settings.diary_tab", lang))
    RadioOptions(
        options = DiarySubTab.entries.map { it to it.label(lang) },
        selected = diaryTab,
        onSelect = onSelect
    )
    HorizontalDivider()
}

@Composable
internal fun ThemePicker(themeMode: ThemeMode, lang: AppLanguage, onSelect: (ThemeMode) -> Unit) {
    SectionLabel(AppStrings.get("settings.theme", lang))
    RadioOptions(
        options = listOf(
            SYSTEM to AppStrings.get("settings.theme_system", lang),
            LIGHT  to AppStrings.get("settings.theme_light", lang),
            DARK   to AppStrings.get("settings.theme_dark", lang)
        ),
        selected = themeMode,
        onSelect = onSelect
    )
    HorizontalDivider()
}

@Composable
internal fun <T> RadioOptions(
    options: List<Pair<T, String>>,
    selected: T,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit
) {
    Column(
        modifier            = modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        options.forEach { (key, label) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = selected == key,
                        role     = Role.RadioButton,
                        onClick  = { onSelect(key) }
                    )
                    .padding(vertical = Spacing.sm),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                Icon(
                    imageVector        = if (selected == key)
                        AppIcons.RadioButtonChecked
                    else
                        AppIcons.RadioButtonUnchecked,
                    contentDescription = null,
                    tint               = if (selected == key)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    modifier           = Modifier.size(20.dp)
                )
                Text(
                    text  = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

internal const val STUDY_VARIANT_PICKER_TAG = "settings-study-variant"

@Composable
internal fun StudyVariantPicker(variant: StudyVariant, lang: AppLanguage, onSelect: (StudyVariant) -> Unit) {
    SectionLabel(AppStrings.get("settings.study_variant", lang))
    Text(
        text  = AppStrings.get("settings.study_variant.hint", lang),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
    )
    Column(
        modifier            = Modifier.selectableGroup().testTag(STUDY_VARIANT_PICKER_TAG),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        listOf(
            StudyVariant.A to AppStrings.get("settings.study_variant.a", lang),
            StudyVariant.B to AppStrings.get("settings.study_variant.b", lang)
        ).forEach { (option, label) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MIN_TOUCH_TARGET)
                    .selectable(
                        selected = variant == option,
                        role     = Role.RadioButton,
                        onClick  = { onSelect(option) }
                    ),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                Icon(
                    imageVector        = if (variant == option) AppIcons.RadioButtonChecked else AppIcons.RadioButtonUnchecked,
                    contentDescription = null,
                    tint               = if (variant == option) MaterialTheme.colorScheme.primary
                                         else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    modifier           = Modifier.size(20.dp)
                )
                Text(
                    text  = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
    HorizontalDivider()
}
