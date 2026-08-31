package ee.nano.ui.analysis

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.OieIndicator
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun IndicatorBottomSheet(
    selectedIndicatorIds: Set<Int>,
    onToggleIndicator: (Int) -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    isOieDataAvailable: Boolean,
    onDismiss: () -> Unit
) {
    val lang = LocalAppLanguage.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppStrings.get("analysis.filter_title", lang),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onSelectAll) {
                        Text(AppStrings.get("analysis.select_all", lang))
                    }
                    TextButton(onClick = onDeselectAll) {
                        Text(AppStrings.get("analysis.deselect_all", lang))
                    }
                }
            }

            if (!isOieDataAvailable) {
                Text(
                    text = AppStrings.get("analysis.missing_oie_data", lang),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OieIndicator.entries.forEach { indicator ->
                    FilterChip(
                        selected = indicator.id in selectedIndicatorIds,
                        onClick = { onToggleIndicator(indicator.id) },
                        label = { Text(indicator.displayName(lang)) }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium
            ) {
                Text(AppStrings.get("action.ok", lang))
            }
        }
    }
}

@Composable
fun ActionBar(
    modifier:    Modifier = Modifier,
    onExport:    (() -> Unit)? = null,
    zoomLevel:   Float = 1.0f,
    onZoomIn:    () -> Unit = {},
    onZoomOut:   () -> Unit = {},
    onZoomReset: () -> Unit = {},
    showZoomControls: Boolean = true,
    isLandscape: Boolean = false
) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = modifier.fillMaxWidth(),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (showZoomControls) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 2.dp else 4.dp)
            ) {
                IconButton(
                    onClick = onZoomOut,
                    enabled = zoomLevel > 1f,
                    modifier = if (isLandscape) Modifier.size(32.dp) else Modifier
                ) {
                    Icon(
                        Icons.Filled.ZoomOut,
                        contentDescription = AppStrings.get("analysis.zoom_out", lang),
                        tint = if (zoomLevel > 1f) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                        modifier = if (isLandscape) Modifier.size(20.dp) else Modifier
                    )
                }
                TextButton(
                    onClick = onZoomReset,
                    modifier = if (isLandscape) Modifier.height(32.dp) else Modifier
                ) {
                    Text(
                        "×${String.format(Locale.ROOT, "%.1f", zoomLevel)}",
                        style = if (isLandscape) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                }
                IconButton(
                    onClick = onZoomIn,
                    enabled = zoomLevel < 4f,
                    modifier = if (isLandscape) Modifier.size(32.dp) else Modifier
                ) {
                    Icon(
                        Icons.Filled.ZoomIn,
                        contentDescription = AppStrings.get("analysis.zoom_in", lang),
                        tint = if (zoomLevel < 4f) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                        modifier = if (isLandscape) Modifier.size(20.dp) else Modifier
                    )
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        if (onExport != null) {
            if (isLandscape) {
                IconButton(
                    onClick = onExport,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = AppStrings.get("analysis.csv_export", lang),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                Button(
                    onClick = onExport,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("CSV", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
