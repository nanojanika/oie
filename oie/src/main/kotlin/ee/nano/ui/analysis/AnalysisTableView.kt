package ee.nano.ui.analysis

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.ui.analysis.AnalysisDataUiState
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.common.SymptomMarkX
import ee.nano.ui.diary.medicationCategoryColor
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.MedicationRowAlpha
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

@Composable
fun AnalysisDataTable(
    uiState: AnalysisDataUiState,
    monitoredSymptomIds: Set<Long>,
    allSymptoms: List<SymptomRecord>,
    isTablet: Boolean = false
) {
    val lang = LocalAppLanguage.current
    val selectedIndicators = OieIndicator.entries
        .filter { it.id in uiState.selectedIndicatorIds }
        .sortedBy { it.id }

    val monitoredSymptomIdsList = monitoredSymptomIds.toList().sorted()
    val symptomsById = allSymptoms.associateBy { it.id }

    val byDate = mutableMapOf<String, MutableMap<Int, Float>>()
    uiState.measurements.forEach { m ->
        val date = m.measured.take(10)
        byDate.getOrPut(date) { mutableMapOf() }[m.indicator] = m.value.toFloatOrNull() ?: 0f
    }
    val sortedDates = DateUtils.generateDateSequence(uiState.startDate, uiState.endDate).toList()

    val cellFontSize  = if (isTablet) 14.sp else 12.sp
    val cellPadding   = if (isTablet) 6.dp else 4.dp
    val dateColWidth  = if (isTablet) 96.dp  else 72.dp
    val dataCellWidth = if (isTablet) 100.dp else 80.dp
    val rowMinHeight  = if (isTablet) 48.dp  else 0.dp

    val sumByDate: Map<String, Float> = sortedDates.associateWith { date ->
        selectedIndicators.sumOf { ind ->
            byDate[date]?.get(ind.id)?.toDouble() ?: 0.0
        }.toFloat()
    }

    val hScrollState = rememberScrollState()
    val headerBg  = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f)
    val evenRowBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .background(headerBg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StickyCell(
                text     = AppStrings.get("csv.date_header", lang),
                width    = dateColWidth,
                isHeader = true,
                fontSize = cellFontSize,
                padding  = cellPadding
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(hScrollState)
            ) {
                selectedIndicators.forEach { ind ->
                    StickyCell(
                        text     = "${ind.icon} ${ind.displayName(lang)}",
                        width    = dataCellWidth,
                        isHeader = true,
                        fontSize = cellFontSize,
                        padding  = cellPadding
                    )
                }
                if (uiState.showSumSeries) {
                    StickyCell(
                        text     = AppStrings.get("analysis.sum_total", lang),
                        width    = dataCellWidth,
                        isHeader = true,
                        isBold   = true,
                        fontSize = cellFontSize,
                        padding  = cellPadding
                    )
                }
                if (uiState.showMedications) {
                    StickyCell(
                        text     = "💊 ${AppStrings.get("csv.medication_header", lang)}",
                        width    = dataCellWidth * 1.5f,
                        isHeader = true,
                        fontSize = cellFontSize,
                        padding  = cellPadding
                    )
                }
                if (uiState.showSymptoms) {
                    if (monitoredSymptomIdsList.isEmpty()) {
                        Row(
                            modifier          = Modifier
                                .padding(horizontal = cellPadding, vertical = cellPadding / 2)
                                .width(dataCellWidth),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            SymptomMarkX(fontSize = cellFontSize)
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text       = AppStrings.get("csv.marked_day_header", lang),
                                style      = MaterialTheme.typography.bodySmall,
                                fontSize   = cellFontSize,
                                fontWeight = FontWeight.SemiBold,
                                color      = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines   = 2,
                                textAlign  = TextAlign.Center
                            )
                        }
                        StickyCell(
                            text     = AppStrings.get("csv.symptoms_detail_header", lang),
                            width    = dataCellWidth * 1.5f,
                            isHeader = true,
                            fontSize = cellFontSize,
                            padding  = cellPadding
                        )
                    } else {
                        monitoredSymptomIdsList.forEach { id ->
                            if (id == -1L) {
                                Row(
                                    modifier          = Modifier
                                        .padding(horizontal = cellPadding, vertical = cellPadding / 2)
                                        .width(dataCellWidth),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    SymptomMarkX(fontSize = cellFontSize)
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        text       = AppStrings.get("csv.enesetunne_header", lang),
                                        style      = MaterialTheme.typography.bodySmall,
                                        fontSize   = cellFontSize,
                                        fontWeight = FontWeight.SemiBold,
                                        color      = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines   = 2,
                                        textAlign  = TextAlign.Center
                                    )
                                }
                            } else {
                                val s = symptomsById[id]
                                StickyCell(
                                    text     = "${s?.icon ?: ""} ${AppStrings.translateSymptomName(s?.nameEt ?: "", lang)}",
                                    width    = dataCellWidth,
                                    isHeader = true,
                                    fontSize = cellFontSize,
                                    padding  = cellPadding
                                )
                            }
                        }
                    }
                }
                if (uiState.showSymptoms) {
                    StickyCell(
                        text     = AppStrings.get("analysis.allergies_header", lang),
                        width    = dataCellWidth * 1.5f,
                        isHeader = true,
                        fontSize = cellFontSize,
                        padding  = cellPadding
                    )
                }
            }
        }
        if (isTablet) {
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) { sortedDates.forEachIndexed { rowIdx, date ->
            val measurementsForDate = uiState.measurements.filter { it.measured.take(10) == date }
            val isForecastRow = measurementsForDate.any { it.isForecast }
            val isStaleRow    = measurementsForDate.any { it.isForecast && it.isStale }
            
            val hasSym = uiState.showSymptoms && (date in uiState.symptomMarkedDates || uiState.symptomIdsByDate[date]?.isNotEmpty() == true)
            val symptomSev: Int? = when {
                !hasSym -> null
                uiState.symptomSeverityByDate.containsKey(date) -> uiState.symptomSeverityByDate[date]
                else -> -1
            }
            val hasMed = uiState.showMedications && uiState.medicationPeriods.any { it.isActiveOnDate(date) }
            val rowBg = when {
                isForecastRow      -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.20f)
                symptomSev != null -> when {
                    symptomSev < 0     -> Color(0xFFE53935).copy(alpha = 0.08f)
                    symptomSev in 0..3 -> Color(0xFF66BB6A).copy(alpha = 0.15f)
                    symptomSev in 4..6 -> Color(0xFFFFA726).copy(alpha = 0.15f)
                    else               -> Color(0xFFE53935).copy(alpha = 0.15f)
                }
                hasMed          -> MedicationBlue.copy(alpha = MedicationRowAlpha)
                rowIdx % 2 == 0 -> evenRowBg
                else            -> Color.Transparent
            }

            Row(
                modifier          = Modifier
                    .fillMaxWidth()
                    .heightIn(min = rowMinHeight)
                    .background(rowBg),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StickyCell(
                    text     = DateUtils.isoToDisplay(date),
                    subText  = when {
                        isStaleRow    -> AppStrings.get("analysis.stale_forecast_label", lang)
                        isForecastRow -> AppStrings.get("forecast.label.forecasted", lang)
                        else          -> null
                    },
                    width    = dateColWidth,
                    fontSize = cellFontSize,
                    padding  = cellPadding,
                    color    = when {
                        isStaleRow    -> MaterialTheme.colorScheme.error
                        isForecastRow -> MaterialTheme.colorScheme.secondary
                        else          -> null
                    }
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(hScrollState)
                ) {
                    selectedIndicators.forEach { ind ->
                        val v           = byDate[date]?.get(ind.id)
                        val oieLevel = v?.let { 
                            if (isForecastRow) OieSeverity.fromForecast(it.toString(), ind)
                            else OieSeverity.fromMeasured(it.toString(), ind)
                        }
                        StickyCell(
                            text     = if (v != null && v > 0f) "%.0f".format(v) else "–",
                            width    = dataCellWidth,
                            color    = oieLevel?.color?.copy(alpha = 0.85f),
                            fontSize = cellFontSize,
                            padding  = cellPadding
                        )
                    }
                    if (uiState.showSumSeries) {
                        val sum = sumByDate[date] ?: 0f
                        StickyCell(
                            text     = if (sum > 0f) "%.0f".format(sum) else "–",
                            width    = dataCellWidth,
                            isBold   = true,
                            fontSize = cellFontSize,
                            padding  = cellPadding
                        )
                    }
                    if (uiState.showMedications) {
                        val activeMeds = uiState.medicationPeriods.filter { it.isActiveOnDate(date) }
                        Box(
                            modifier         = Modifier
                                .padding(horizontal = cellPadding, vertical = cellPadding / 2)
                                .width(dataCellWidth * 1.5f),
                            contentAlignment = Alignment.Center
                        ) {
                            if (activeMeds.isEmpty()) {
                                Text(
                                    text      = "–",
                                    style     = MaterialTheme.typography.bodySmall,
                                    fontSize  = cellFontSize,
                                    color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                                    textAlign = TextAlign.Center
                                )
                            } else {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    activeMeds.forEach { med ->
                                        val medColor = medicationCategoryColor(med.category, med.medicationName)
                                        val displayName = AppStrings.translateMedicationName(med.medicationName, lang)
                                        Text(
                                            text      = displayName,
                                            style     = MaterialTheme.typography.bodySmall,
                                            fontSize  = cellFontSize,
                                            color     = medColor.copy(alpha = 0.85f),
                                            maxLines  = 1,
                                            overflow  = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                if (uiState.showSymptoms) {
                    if (monitoredSymptomIdsList.isEmpty()) {
                        val isMarked = date in uiState.symptomMarkedDates
                        val symptomText = if (isMarked) "❌" else "–"
                        StickyCell(
                            text     = symptomText,
                            width    = dataCellWidth,
                            color    = if (isMarked) Color(0xFFE53935) else null,
                            isBold   = isMarked,
                            fontSize = if (isMarked) (cellFontSize.value * 1.2f).sp else cellFontSize,
                            padding  = cellPadding
                        )
                        val event = uiState.healthEventsByDate[date]
                        val symptomIds = event?.symptomIds.orEmpty()
                        val icons = symptomIds.mapNotNull { id -> allSymptoms.find { it.id == id }?.icon }
                        val iconText = if (icons.isEmpty()) "–" else icons.joinToString(" ")
                        StickyCell(
                            text = iconText,
                            width = dataCellWidth * 1.5f,
                            color = if (icons.isNotEmpty()) MaterialTheme.colorScheme.tertiary else null,
                            fontSize = (cellFontSize.value * 1.3f).sp,
                            padding = cellPadding
                        )
                    } else {
                        val presentIds = uiState.symptomIdsByDate[date].orEmpty()
                        monitoredSymptomIdsList.forEach { id ->
                            if (id == -1L) {
                                val isMarked = date in uiState.symptomMarkedDates
                                val symptomText = if (isMarked) "❌" else "–"
                                StickyCell(
                                    text     = symptomText,
                                    width    = dataCellWidth,
                                    color    = if (isMarked) Color(0xFFE53935) else null,
                                    isBold   = isMarked,
                                    fontSize = if (isMarked) (cellFontSize.value * 1.2f).sp else cellFontSize,
                                    padding  = cellPadding
                                )
                            } else {
                                val isPresent = id in presentIds
                                val s = symptomsById[id]
                                val text = if (isPresent) s?.icon ?: "✓" else "–"
                                StickyCell(
                                    text     = text,
                                    width    = dataCellWidth,
                                    isBold   = isPresent,
                                    fontSize = (cellFontSize.value * 1.2f).sp,
                                    padding  = cellPadding
                                )
                            }
                        }
                    }
                }
                if (uiState.showSymptoms) {
                    val event = uiState.healthEventsByDate[date]
                    val allergens = event?.allergens.orEmpty()
                    val iconText = if (allergens.isEmpty()) "–" else "🤧".repeat(allergens.size.coerceAtMost(3))
                    StickyCell(
                        text = iconText,
                        width = dataCellWidth * 1.5f,
                        color = if (allergens.isNotEmpty()) MaterialTheme.colorScheme.error else null,
                        fontSize = (cellFontSize.value * 1.2f).sp,
                        padding = cellPadding
                    )
                }
                }
            }
        } }
    }
}

@Composable
fun StickyCell(
    text:     String,
    subText:  String?                            = null,
    width:    Dp,
    isHeader: Boolean                            = false,
    isBold:   Boolean                            = false,
    color:    Color?                             = null,
    fontSize: TextUnit,
    padding:  Dp
) {
    val textColor = color ?: if (isHeader)
        MaterialTheme.colorScheme.onPrimaryContainer
    else
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)

    Column(
        modifier = Modifier
            .padding(horizontal = padding, vertical = padding / 2)
            .width(width),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text       = text,
            style      = MaterialTheme.typography.bodySmall,
            fontSize   = fontSize,
            fontWeight = if (isHeader || isBold) FontWeight.SemiBold else FontWeight.Normal,
            color      = textColor,
            maxLines   = 1,
            textAlign  = TextAlign.Center
        )
        if (subText != null) {
            Text(
                text = subText,
                style = MaterialTheme.typography.labelSmall,
                fontSize = (fontSize.value * 0.75f).sp,
                color = textColor.copy(alpha = 0.7f),
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}
