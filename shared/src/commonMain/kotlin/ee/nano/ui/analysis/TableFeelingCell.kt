package ee.nano.ui.analysis

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import ee.nano.ui.theme.ChartTextSize
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.SymptomFeelingColors
import ee.nano.ui.theme.feelingBadgeDigit
import ee.nano.ui.theme.symptomFeelingColor
import ee.nano.ui.theme.symptomFeelingTextColor
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

internal const val TABLE_FEELING_TAG = "table-feeling"

private const val TAG = "TableFeelingCell"

private val loggedOutOfRange = mutableSetOf<Int>()
private val loggedOutOfRangeLock = SynchronizedObject()

internal fun tableFeelingOnScale(feeling: Int?): Int? {
    if (feeling == null || feeling in SYMPTOM_FEELING_RANGE) return feeling
    if (synchronized(loggedOutOfRangeLock) { loggedOutOfRange.add(feeling) }) {
        AppLog.w(TAG, "Feeling $feeling is outside 1–5; the Tabel shows no digit for it")
    }
    return null
}

internal fun resetLoggedFeelingsForTests() = synchronized(loggedOutOfRangeLock) { loggedOutOfRange.clear() }

internal fun tableFeelingDescription(dateIso: String, feeling: Int, lang: AppLanguage, subText: String? = null): String {
    val date = DateUtils.formatFullDate(dateIso, lang)
    return AppStrings.get("analysis.table.feeling_cd", lang)
        .replace("{date}", if (subText == null) date else "$date, $subText")
        .replace("{feeling}", feeling.toString())
}

internal fun Modifier.tableFeelingSemantics(
    dateIso: String,
    feeling: Int?,
    lang: AppLanguage,
    subText: String? = null
): Modifier {
    val onScale = tableFeelingOnScale(feeling) ?: return this
    val description = tableFeelingDescription(dateIso, onScale, lang, subText)
    return semantics(mergeDescendants = true) { contentDescription = description }
}

@Composable
internal fun TableFeelingBadge(feeling: Int, modifier: Modifier = Modifier) {
    if (tableFeelingOnScale(feeling) == null) return
    val badgeSize = with(LocalDensity.current) { ChartTextSize.BadgeDiameter.toDp() }
    Box(
        modifier = modifier
            .padding(top = Spacing.xxs)
            .size(badgeSize)
            .clip(CircleShape)
            .background(symptomFeelingColor(feeling))
            .testTag("$TABLE_FEELING_TAG-$feeling"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text  = "$feeling",
            color = symptomFeelingTextColor(feeling),
            style = MaterialTheme.typography.feelingBadgeDigit
        )
    }
}

private val SYMPTOM_FEELING_RANGE = 1..SymptomFeelingColors.size
