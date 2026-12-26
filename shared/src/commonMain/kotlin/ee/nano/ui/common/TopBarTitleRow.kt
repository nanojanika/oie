package ee.nano.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import ee.nano.ui.theme.Spacing

@Composable
internal fun TitleAndContent(
    title: String,
    titleStyle: TextStyle,
    titleYields: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val titleText: @Composable () -> Unit = {
        Text(
            text = title,
            style = titleStyle,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    if (titleYields) {
        YieldingTitleRow(titleText, content, modifier)
    } else {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            titleText()
            Box(modifier = Modifier.weight(1f)) { content() }
        }
    }
}

@Composable
private fun YieldingTitleRow(title: @Composable () -> Unit, content: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Layout(contents = listOf(title, content), modifier = modifier) { (titles, contents), constraints ->
        val gap = Spacing.sm.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val titleWidth = titles.single().maxIntrinsicWidth(Constraints.Infinity) + gap
        val contentWidth = contents.single().maxIntrinsicWidth(Constraints.Infinity)
        val shownTitle = if (titleWidth + contentWidth <= constraints.maxWidth) titles.single().measure(loose) else null
        val contentStart = if (shownTitle != null) shownTitle.width + gap else 0
        val shownContent = contents.single().measure(loose.copy(maxWidth = constraints.maxWidth - contentStart))
        val height = maxOf(shownTitle?.height ?: 0, shownContent.height)
        layout(constraints.maxWidth, height) {
            shownTitle?.placeRelative(0, (height - shownTitle.height) / 2)
            shownContent.placeRelative(contentStart, (height - shownContent.height) / 2)
        }
    }
}
