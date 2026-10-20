package ee.nano.testsupport

import ee.nano.domain.analysis.CorrelationAnalyzer
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.analysis.DatedStation
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SymptomRecord

fun analyzeAtTallinn(
    entries: List<DiaryEntry>,
    symptomMarks: List<String> = emptyList(),
    allDiarySymptoms: List<DiarySymptom> = emptyList(),
    symptoms: List<SymptomRecord> = emptyList(),
    allergens: List<AllergenEntry> = emptyList(),
    pollenMeasurements: List<PollenMeasurement> = emptyList(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    startIso: String = "",
    endIso: String = ""
): CorrelationResult = analyzeAt(
    station = PollenStation.TALLINN,
    entries = entries,
    symptomMarks = symptomMarks,
    allDiarySymptoms = allDiarySymptoms,
    symptoms = symptoms,
    allergens = allergens,
    pollenMeasurements = pollenMeasurements,
    medicationPeriods = medicationPeriods,
    startIso = startIso,
    endIso = endIso
)

fun analyzeAt(
    station: PollenStation,
    entries: List<DiaryEntry>,
    symptomMarks: List<String> = emptyList(),
    allDiarySymptoms: List<DiarySymptom> = emptyList(),
    symptoms: List<SymptomRecord> = emptyList(),
    allergens: List<AllergenEntry> = emptyList(),
    pollenMeasurements: List<PollenMeasurement> = emptyList(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    startIso: String = "",
    endIso: String = ""
): CorrelationResult = CorrelationAnalyzer.analyze(
    entries = entries,
    symptomMarks = symptomMarks.map { DatedStation(it, station) },
    allDiarySymptoms = allDiarySymptoms,
    symptoms = symptoms,
    allergens = allergens,
    pollenByStation = mapOf(station to pollenMeasurements),
    medicationPeriods = medicationPeriods,
    startIso = startIso,
    endIso = endIso
)
