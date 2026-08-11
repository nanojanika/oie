package ee.nano.ui.analysis.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.material3.MaterialTheme
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import androidx.compose.runtime.remember

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailySummaryBottomSheet(
    dayData: DailyEffectiveness?,
    onDismissRequest: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState
    ) {
        if (dayData == null) {
            Column(modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)) {
                Text(text = AppStrings.get("analysis.no_data", lang))
            }
            return@ModalBottomSheet
        }

        Column(modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)) {
            Text(text = dayData.date, style = MaterialTheme.typography.titleLarge)

            Spacer(modifier = Modifier.height(8.dp))

            Text(text = AppStrings.get("analysis.dominant_trigger", lang) + ": " + (dayData.dominantOie?.displayName(lang) ?: "–"))
            Text(text = AppStrings.get("analysis.sum_total", lang) + ": " + dayData.oieSeverity.name)

            Spacer(modifier = Modifier.height(16.dp))

            Text(text = AppStrings.get("oie.symptoms", lang), style = MaterialTheme.typography.titleMedium)
            if (dayData.hasSymptoms && dayData.symptoms.isNotEmpty()) {
                Text(text = dayData.symptoms.joinToString(", "))
            } else {
                Text(text = AppStrings.get("timeline.symptoms.none", lang))
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(text = AppStrings.get("med.title", lang), style = MaterialTheme.typography.titleMedium)
            if (dayData.takenMedication && dayData.medications.isNotEmpty()) {
                Text(text = dayData.medications.joinToString(", "))
            } else {
                Text(text = AppStrings.get("timeline.medication.not_taken", lang))
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DailySummaryBottomSheetPreview() {
    MaterialTheme {
        val sample = remember {
            DailyEffectiveness(
                date = "2026-08-10",
                dominantOie = OieIndicator.BIRCH,
                oieSeverity = OieSeverity.HIGH,
                hasSymptoms = true,
                symptoms = listOf("sneezing", "watery eyes"),
                takenMedication = true,
                medications = listOf("Cetirizine")
            )
        }
        DailySummaryBottomSheet(dayData = sample, onDismissRequest = {})
    }
}
