package ee.nano.ui.analysis

import androidx.compose.material3.MaterialTheme
import ee.nano.ui.theme.symptomMark
import ee.nano.ui.common.describedByParent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.theme.symptomFeelingColor
import ee.nano.ui.common.MarkedDayMark
import ee.nano.ui.diary.medicationCategoryColor
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.MedicationRowAlpha
import ee.nano.ui.theme.textColor
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.SeverityTints
import ee.nano.ui.theme.levelMark
import ee.nano.util.fixedDecimal
import ee.nano.ui.pollen.speciesChipDescription
import ee.nano.ui.pollen.spokenValue

@Composable
fun AnalysisDataTable(
    uiState: AnalysisDataUiState,
    monitoredSymptomIds: Set<Long>,
    allSymptoms: List<SymptomRecord>,
    modifier: Modifier = Modifier,
    largeWindow: Boolean = false
) {
    val markColor = MaterialTheme.colorScheme.symptomMark
    val lang = LocalAppLanguage.current
    val selectedIndicators = PollenIndicator.entries
        .filter { it.id in uiState.selectedIndicatorIds }
        .sortedBy { it.id }

    val monitoredSymptomIdsList = monitoredSymptomIds.toList().sorted()
    val symptomsById = allSymptoms.associateBy { it.id }

    val byDate = mutableMapOf<String, MutableMap<Int, Float>>()
    uiState.measurements.forEach { m ->
        byDate.getOrPut(m.date) { mutableMapOf() }[m.indicator] = m.concentration ?: 0f
    }
    val sortedDates = DateUtils.generateDateSequence(uiState.startDate, uiState.endDate).toList()

    val cellFontSize = if (largeWindow) MaterialTheme.typography.bodyMedium.fontSize else MaterialTheme.typography.bodySmall.fontSize
    val cellPadding = if (largeWindow) 6.dp else 4.dp
    val fontGrowth = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val dateColWidth = (if (largeWindow) 96.dp else 72.dp) * fontGrowth
    val dataCellWidth = (if (largeWindow) 100.dp else 80.dp) * fontGrowth
    val rowMinHeight = if (largeWindow) 48.dp else 0.dp

    val sumByDate: Map<String, Float> = sortedDates.associateWith { date ->
        selectedIndicators.sumOf { ind ->
            (byDate[date]?.get(ind.id)?.toDouble() ?: 0.0).coerceAtLeast(0.0)
        }.toFloat()
    }

    val hScrollState = rememberScrollState()
    val headerBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f)
    val evenRowBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = SeverityTints.EvenRow)

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StickyCell(
                text = AppStrings.get("csv.date_header", lang),
                width = dateColWidth,
                isHeader = true,
                fontSize = cellFontSize,
                padding = cellPadding
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(hScrollState)
            ) {
                selectedIndicators.forEach { ind ->
                    StickyCell(
                        text = "${ind.icon} ${ind.displayName(lang)}",
                        width = dataCellWidth,
                        isHeader = true,
                        fontSize = cellFontSize,
                        padding = cellPadding
                    )
                }
                if (uiState.showSumSeries) {
                    StickyCell(
                        text = AppStrings.get("analysis.sum_total", lang),
                        width = dataCellWidth,
                        isHeader = true,
                        isBold = true,
                        fontSize = cellFontSize,
                        padding = cellPadding
                    )
                }
                if (uiState.showMedications) {
                    StickyCell(
                        text = "💊 ${AppStrings.get("csv.medication_header", lang)}",
                        width = dataCellWidth * 1.5f,
                        isHeader = true,
                        fontSize = cellFontSize,
                        padding = cellPadding
                    )
                }
                if (uiState.showSymptoms) {
                    if (monitoredSymptomIdsList.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = cellPadding, vertical = cellPadding / 2)
                                .width(dataCellWidth),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            MarkedDayMark(fontSize = cellFontSize)
                            Spacer(Modifier.width(Spacing.xxs))
                            Text(
                                text = AppStrings.get("csv.marked_day_header", lang),
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = cellFontSize,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 2,
                                textAlign = TextAlign.Center
                            )
                        }
                        StickyCell(
                            text = AppStrings.get("csv.symptoms_detail_header", lang),
                            width = dataCellWidth * 1.5f,
                            isHeader = true,
                            fontSize = cellFontSize,
                            padding = cellPadding
                        )
                    } else {
                        monitoredSymptomIdsList.forEach { id ->
                            if (id == MARKED_DAY_SYMPTOM_ID) {
                                Row(
                                    modifier = Modifier
                                        .padding(horizontal = cellPadding, vertical = cellPadding / 2)
                                        .width(dataCellWidth),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    MarkedDayMark(fontSize = cellFontSize)
                                    Spacer(Modifier.width(Spacing.xxs))
                                    Text(
                                        text = AppStrings.get("csv.marked_day_header", lang),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontSize = cellFontSize,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 2,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            } else {
                                val s = symptomsById[id]
                                StickyCell(
                                    text = "${s?.icon ?: ""} ${AppStrings.translateSymptomName(s?.nameEt ?: "", lang)}",
                                    width = dataCellWidth,
                                    isHeader = true,
                                    fontSize = cellFontSize,
                                    padding = cellPadding
                                )
                            }
                        }
                    }
                }
                if (uiState.showSymptoms) {
                    StickyCell(
                        text = AppStrings.get("analysis.allergies_header", lang),
                        width = dataCellWidth * 1.5f,
                        isHeader = true,
                        fontSize = cellFontSize,
                        padding = cellPadding
                    )
                }
            }
        }
        if (largeWindow) {
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            sortedDates.forEachIndexed { rowIdx, date ->
                val measurementsForDate = uiState.measurements.filter { it.date == date }
                val isForecastRow = measurementsForDate.any { it.isForecast }

                val hasSym = uiState.showSymptoms && (date in uiState.symptomMarkedDates || uiState.symptomIdsByDate[date]?.isNotEmpty() == true)
                val symptomFeeling: Int? = if (hasSym) uiState.symptomSeverityByDate[date] else null
                val hasMed = uiState.showMedications && uiState.medicationPeriods.any { it.isActiveOnDate(date) }
                val rowBg = when {
                    isForecastRow          -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = SeverityTints.ForecastRow)
                    symptomFeeling != null -> symptomFeelingColor(symptomFeeling).copy(alpha = SeverityTints.FeelingRow)
                    hasSym                 -> markColor.copy(alpha = SeverityTints.MarkedRow)
                    hasMed          -> MedicationBlue.copy(alpha = MedicationRowAlpha)
                    rowIdx % 2 == 0 -> evenRowBg
                    else            -> Color.Transparent
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = rowMinHeight)
                        .background(rowBg),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dateSubText = if (isForecastRow) AppStrings.get("forecast.label.forecasted", lang) else null
                    StickyCell(
                        text = DateUtils.isoToDisplay(date),
                        modifier = Modifier.tableFeelingSemantics(date, symptomFeeling, lang, dateSubText),
                        describedByParent = tableFeelingOnScale(symptomFeeling) != null,
                        feeling = symptomFeeling,
                        subText = dateSubText,
                        width = dateColWidth,
                        fontSize = cellFontSize,
                        padding = cellPadding,
                        color = when {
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
                            val v = byDate[date]?.get(ind.id)
                            val pollenLevel = v?.let {
                                if (isForecastRow) PollenSeverity.fromForecast(it, ind)
                                else PollenSeverity.fromMeasured(it, ind)
                            }
                            val shown = tableCellValue(v)
                            val mark = if (shown != null) pollenLevel?.levelMark().orEmpty() else ""
                            StickyCell(
                                text = if (shown == null) "–" else if (mark.isEmpty()) shown else "$shown $mark",
                                modifier = Modifier.semantics(mergeDescendants = true) {
                                    contentDescription = when {
                                        pollenLevel == null ->
                                            AppStrings.get("analysis.table.species_empty_cd", lang)
                                                .replace("{species}", ind.displayName(lang))
                                        else -> speciesChipDescription(ind.displayName(lang), shown ?: "0", pollenLevel, lang)
                                    }
                                },
                                width = dataCellWidth,
                                describedByParent = true,
                                color = pollenLevel?.textColor(MaterialTheme.colorScheme),
                                fontSize = cellFontSize,
                                padding = cellPadding,
                                maxLines = 2
                            )
                        }
                        if (uiState.showSumSeries) {
                            val total = tableCellValue(sumByDate[date])
                            val measured = selectedIndicators.any { byDate[date]?.get(it.id) != null }
                            StickyCell(
                                text = total ?: "–",
                                modifier = Modifier.semantics(mergeDescendants = true) {
                                    contentDescription = when {
                                        total != null -> AppStrings.get("analysis.table.total_cd", lang).replace("{total}", spokenValue(total, lang))
                                        measured -> AppStrings.get("analysis.table.total_cd", lang).replace("{total}", "0")
                                        else -> AppStrings.get("analysis.table.total_empty_cd", lang)
                                    }
                                },
                                width = dataCellWidth,
                                describedByParent = true,
                                isBold = true,
                                fontSize = cellFontSize,
                                padding = cellPadding
                            )
                        }
                        if (uiState.showMedications) {
                            val activeMeds = uiState.medicationPeriods.filter { it.isActiveOnDate(date) }
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = cellPadding, vertical = cellPadding / 2)
                                    .width(dataCellWidth * 1.5f),
                                contentAlignment = Alignment.Center
                            ) {
                                if (activeMeds.isEmpty()) {
                                    Text(
                                        text = "–",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontSize = cellFontSize,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                                        textAlign = TextAlign.Center
                                    )
                                } else {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        activeMeds.forEach { med ->
                                            val medColor = medicationCategoryColor(med.category, med.medicationName)
                                            val displayName = AppStrings.translateMedicationName(med.medicationName, lang, med.isCustom)
                                            Text(
                                                text = displayName,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontSize = cellFontSize,
                                                color = medColor.copy(alpha = 0.85f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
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
                                val symptomText = if (isMarked) MARKED_DAY_ICON else "–"
                                StickyCell(
                                    text = symptomText,
                                    width = dataCellWidth,
                                    color = if (isMarked) markColor else null,
                                    isBold = isMarked,
                                    fontSize = if (isMarked) (cellFontSize.value * 1.2f).sp else cellFontSize,
                                    padding = cellPadding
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
                                    if (id == MARKED_DAY_SYMPTOM_ID) {
                                        val isMarked = date in uiState.symptomMarkedDates
                                        val symptomText = if (isMarked) MARKED_DAY_ICON else "–"
                                        StickyCell(
                                            text = symptomText,
                                            width = dataCellWidth,
                                            color = if (isMarked) markColor else null,
                                            isBold = isMarked,
                                            fontSize = if (isMarked) (cellFontSize.value * 1.2f).sp else cellFontSize,
                                            padding = cellPadding
                                        )
                                    } else {
                                        val isPresent = id in presentIds
                                        val s = symptomsById[id]
                                        val text = if (isPresent) s?.icon ?: "✓" else "–"
                                        StickyCell(
                                            text = text,
                                            width = dataCellWidth,
                                            isBold = isPresent,
                                            fontSize = (cellFontSize.value * 1.2f).sp,
                                            padding = cellPadding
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
            }
        }
    }
}

@Composable
fun StickyCell(
    text: String,
    modifier: Modifier = Modifier,
    subText: String? = null,
    width: Dp,
    isHeader: Boolean = false,
    isBold: Boolean = false,
    color: Color? = null,
    fontSize: TextUnit,
    padding: Dp,
    feeling: Int? = null,
    maxLines: Int = 1,
    describedByParent: Boolean = false
) {
    val textColor = color ?:
        if (isHeader) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)

    Column(
        modifier = modifier
            .padding(horizontal = padding, vertical = padding / 2)
            .width(width),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontSize = fontSize,
            fontWeight = if (isHeader || isBold) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            maxLines = maxLines,
            textAlign = TextAlign.Center,
            modifier = Modifier.describedByParent(describedByParent)
        )
        if (subText != null) {
            Text(
                text = subText,
                style = MaterialTheme.typography.labelSmall,
                fontSize = (fontSize.value * 0.75f).sp,
                color = textColor.copy(alpha = 0.7f),
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.describedByParent(describedByParent)
            )
        }
        if (feeling != null) TableFeelingBadge(feeling)
    }
}

private const val TABLE_ROUNDS_TO_ZERO = 0.5f

internal const val TABLE_SMALL_VALUE = "<1"

internal fun tableCellValue(v: Float?): String? = when {
    v == null || !v.isFinite() || v <= 0f -> null
    v < TABLE_ROUNDS_TO_ZERO -> TABLE_SMALL_VALUE
    else -> fixedDecimal(v, 0)
}
