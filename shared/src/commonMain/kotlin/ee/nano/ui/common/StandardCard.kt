package ee.nano.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.cardContainer
import ee.nano.ui.theme.cardOutline

@Composable
fun StandardCard(
    modifier: Modifier = Modifier,
    elevation: Dp = 1.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.cardContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = elevation),
        border = standardCardBorder(),
        content = content
    )
}

@Composable
fun standardCardBorder(): BorderStroke? =
    MaterialTheme.colorScheme.cardOutline?.let { BorderStroke(1.dp, it) }
