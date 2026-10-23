package ee.nano.ui.common

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import ee.nano.ui.theme.labelExtraSmall

@Composable
internal fun TabLabel(text: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelLarge
    Text(
        text     = text,
        modifier = modifier,
        style    = style,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = MaterialTheme.typography.labelExtraSmall.fontSize, maxFontSize = style.fontSize)
    )
}
