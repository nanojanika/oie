package ee.nano.ui.pollen

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import ee.nano.ui.common.InfoNote
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import ee.nano.util.formatTemplate

internal const val SAVED_POLLEN_COPY_NOTE_TAG = "saved-pollen-copy-note"

internal fun savedPollenCopyText(upToIso: String, lang: AppLanguage): String =
    formatTemplate(AppStrings.get("pollen.saved_copy_notice", lang), DateUtils.isoToDisplay(upToIso))

@Composable
fun SavedPollenCopyNote(upToIso: String, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    InfoNote(
        text = savedPollenCopyText(upToIso, lang),
        modifier = modifier.testTag(SAVED_POLLEN_COPY_NOTE_TAG),
        warning = true
    )
}
