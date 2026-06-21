package ee.nano.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.material3.Text
import ee.nano.ui.theme.SymptomMarkColor

@Composable
fun SymptomMarkX(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = MaterialTheme.typography.labelMedium.fontSize
) {
    Text(
        text       = "✕",
        style      = MaterialTheme.typography.labelMedium,
        color      = SymptomMarkColor,
        fontWeight = FontWeight.Bold,
        modifier   = modifier
    )
}
