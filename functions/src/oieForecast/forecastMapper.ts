import type {
  ForecastCoverageStatus,
  ForecastSnapshotWriter,
  OpenMeteoAirQualityResponse,
  OpenMeteoLocationResponse,
  OieForecastDayDocument,
  OieForecastSnapshotDocument,
  OieForecastSpeciesDisposition,
  OieForecastSpeciesDocument
} from "./forecastTypes.ts";
import {
  FORECAST_SPECIES,
  MVP_FORECAST_LOCATIONS,
  OPEN_METEO_SOURCE_CONFIG,
  type ForecastLocationConfig,
  type ForecastSpeciesConfig
} from "./sourceConfig.ts";
import { addHoursIso, dateAfterLocalDate, tallinnLocalTimestampToUtcIso } from "./time.ts";

const DISCLAIMER_ET =
  "Prognoos põhineb mudelandmetel ega asenda mõõdetud õietolmuandmeid ega meditsiinilist nõu.";

const DISCLAIMER_EN =
  "Forecasts are model-based and do not replace measured oie data or medical advice.";

export interface ForecastNormalizationResult {
  snapshots: OieForecastSnapshotDocument[];
  failedLocations: string[];
  failedSpecies: string[];
}

export function normalizeOpenMeteoForecasts(
  response: OpenMeteoAirQualityResponse,
  nowIso: string,
  locations: ForecastLocationConfig[] = MVP_FORECAST_LOCATIONS,
  runId: string = buildRunId(nowIso)
): OieForecastSnapshotDocument[] {
  return normalizeOpenMeteoForecastRun(response, nowIso, locations, runId).snapshots;
}

export function normalizeOpenMeteoForecastRun(
  response: OpenMeteoAirQualityResponse,
  nowIso: string,
  locations: ForecastLocationConfig[] = MVP_FORECAST_LOCATIONS,
  runId: string = buildRunId(nowIso)
): ForecastNormalizationResult {
  const locationResponses = Array.isArray(response) ? response : [response];
  const snapshots: OieForecastSnapshotDocument[] = [];
  const failedLocations: string[] = [];

  for (const [index, location] of locations.entries()) {
    const locationResponse = locationResponses[index];
    if (!locationResponse) {
      failedLocations.push(location.locationId);
      continue;
    }

    try {
      snapshots.push(buildSnapshotForLocation(location, locationResponse, nowIso, runId));
    } catch {
      failedLocations.push(location.locationId);
    }
  }

  const decoratedSnapshots = snapshots.map((snapshot) => withFailedLocations(snapshot, failedLocations));

  return {
    snapshots: decoratedSnapshots,
    failedLocations,
    failedSpecies: Array.from(new Set(decoratedSnapshots.flatMap((snapshot) => snapshot.failedSpecies))).sort()
  };
}

export function buildSnapshotForLocation(
  location: ForecastLocationConfig,
  response: OpenMeteoLocationResponse,
  nowIso: string,
  runId: string = buildRunId(nowIso)
): OieForecastSnapshotDocument {
  const time = readHourlyTime(response);
  const dates = Array.from(new Set(time.map((timestamp) => timestamp.slice(0, 10)))).sort();
  const days = dates.map((date) => buildDay(date, time, response));
  const fallbackNow = nowIso;
  const validFrom = days[0]?.validFrom ?? fallbackNow;
  const validTo = days[days.length - 1]?.validTo ?? fallbackNow;
  const coverage = buildCoverage(days, []);

  return {
    schemaVersion: 1,
    source: OPEN_METEO_SOURCE_CONFIG.sourceLabel,
    sourceId: OPEN_METEO_SOURCE_CONFIG.sourceId,
    runId,
    modelRunAt: nowIso,
    generatedAt: nowIso,
    updatedAt: nowIso,
    expectedNextUpdateAt: addHoursIso(nowIso, OPEN_METEO_SOURCE_CONFIG.expectedUpdateIntervalHours),
    staleAfter: addHoursIso(nowIso, OPEN_METEO_SOURCE_CONFIG.staleAfterHours),
    hardExpiresAt: addHoursIso(nowIso, OPEN_METEO_SOURCE_CONFIG.hardExpireAfterHours),
    validFrom,
    validTo,
    isStale: false,
    staleReason: null,
    location: {
      locationId: location.locationId,
      displayName: location.displayName,
      nameEt: location.nameEt,
      nameEn: location.nameEn,
      countryCode: location.countryCode,
      latitude: location.latitude,
      longitude: location.longitude,
      coordinatePrecision: "city_centroid",
      mappedStationId: location.mappedStationId
    },
    days,
    coverageStatus: coverage.coverageStatus,
    partial: coverage.partial,
    speciesDispositions: coverage.speciesDispositions,
    missingSpecies: coverage.missingSpecies,
    failedSpecies: coverage.failedSpecies,
    failedLocations: coverage.failedLocations,
    aggregationMethod: OPEN_METEO_SOURCE_CONFIG.aggregationMethod,
    thresholdVersion: OPEN_METEO_SOURCE_CONFIG.thresholdVersion,
    disclaimer: {
      et: DISCLAIMER_ET,
      en: DISCLAIMER_EN
    }
  };
}

export async function writeForecastSnapshots(
  snapshots: OieForecastSnapshotDocument[],
  writer: ForecastSnapshotWriter
): Promise<void> {
  await Promise.all(
    snapshots.map((snapshot) => writer.writeLatestSnapshot(snapshot.location.locationId, snapshot))
  );
}

function buildDay(
  date: string,
  time: string[],
  response: OpenMeteoLocationResponse
): OieForecastDayDocument {
  const indices = time
    .map((timestamp, index) => ({ timestamp, index }))
    .filter(({ timestamp }) => timestamp.slice(0, 10) === date)
    .map(({ index }) => index);

  return {
    date,
    validFrom: tallinnLocalTimestampToUtcIso(`${date}T00:00`),
    validTo: tallinnLocalTimestampToUtcIso(`${dateAfterLocalDate(date)}T00:00`),
    species: FORECAST_SPECIES
      .map((species) => buildSpecies(species, response, indices, time.length))
      .sort((a, b) => speciesSortOrder(a.speciesKey) - speciesSortOrder(b.speciesKey))
  };
}

function buildSpecies(
  species: ForecastSpeciesConfig,
  response: OpenMeteoLocationResponse,
  indices: number[],
  expectedLength: number
): OieForecastSpeciesDocument {
  if (species.visibility === "hidden") {
    return unavailableSpecies(species, "hidden_by_default", "hidden");
  }

  if (!species.isSupported || species.sourceVariable == null) {
    return unavailableSpecies(species, species.unavailableReason ?? "source_variable_not_supported", "unavailable");
  }

  const rawValues = response.hourly?.[species.sourceVariable];
  if (!Array.isArray(rawValues)) {
    return unavailableSpecies(species, "missing_source_variable", "unknown");
  }

  if (rawValues.length !== expectedLength) {
    return unavailableSpecies(species, "species_array_length_mismatch", "unknown");
  }

  const numericValues = indices
    .map((index) => rawValues[index])
    .filter((value): value is number => typeof value === "number" && Number.isFinite(value));

  if (numericValues.length === 0) {
    return unavailableSpecies(species, "null_only_day", "unknown");
  }

  const dailyMax = Math.max(...numericValues);

  return {
    speciesKey: species.speciesKey,
    indicatorId: species.indicatorId,
    labelEt: species.labelEt,
    labelEn: species.labelEn,
    value: dailyMax,
    unit: normalizeUnit(response.hourly_units?.[species.sourceVariable]),
    severity: severityFromValue(dailyMax),
    trend: null,
    quality: "MODEL_FORECAST",
    isAvailable: true,
    disposition: "available",
    visibility: species.visibility,
    forecastLabel: "prognoositud"
  };
}

function unavailableSpecies(
  species: ForecastSpeciesConfig,
  unavailableReason: string,
  disposition: OieForecastSpeciesDisposition
): OieForecastSpeciesDocument {
  return {
    speciesKey: species.speciesKey,
    indicatorId: species.indicatorId,
    labelEt: species.labelEt,
    labelEn: species.labelEn,
    value: null,
    unit: null,
    severity: "UNKNOWN",
    trend: null,
    quality: "UNKNOWN",
    isAvailable: false,
    disposition,
    visibility: species.visibility,
    forecastLabel: "prognoositud",
    unavailableReason
  };
}

function severityFromValue(value: number): OieForecastSpeciesDocument["severity"] {
  if (value <= 0) return "NONE";
  if (value <= 10) return "LOW";
  if (value <= 30) return "MODERATE";
  if (value <= 100) return "HIGH";
  return "VERY_HIGH";
}

function normalizeUnit(unit: string | undefined): string | null {
  if (!unit) return "grains/m3";
  return unit.replace("Grains", "grains").replace("m³", "m3");
}

function readHourlyTime(response: OpenMeteoLocationResponse): string[] {
  const time = response.hourly?.time;
  if (!Array.isArray(time) || time.length === 0 || !time.every((value) => typeof value === "string")) {
    throw new Error("missing_hourly_time_array");
  }
  return time;
}

function speciesSortOrder(speciesKey: string): number {
  return FORECAST_SPECIES.find((species) => species.speciesKey === speciesKey)?.sortOrder ?? 999;
}

function buildCoverage(days: OieForecastDayDocument[], failedLocations: string[]) {
  const speciesDispositions: Record<string, OieForecastSpeciesDisposition> = {};

  for (const species of FORECAST_SPECIES) {
    const dispositions = days.flatMap((day) =>
      day.species
        .filter((entry) => entry.speciesKey === species.speciesKey)
        .map((entry) => entry.disposition)
    );
    speciesDispositions[species.speciesKey] = mostSevereDisposition(species.visibility, dispositions);
  }

  const visibleSpecies = FORECAST_SPECIES.filter((species) => species.visibility === "visible");
  const missingSpecies = visibleSpecies
    .filter((species) => speciesDispositions[species.speciesKey] !== "available")
    .map((species) => species.speciesKey);
  const failedSpecies = visibleSpecies
    .filter((species) => speciesDispositions[species.speciesKey] === "unknown")
    .map((species) => species.speciesKey);
  const hasAvailableVisibleSpecies = visibleSpecies.some(
    (species) => speciesDispositions[species.speciesKey] === "available"
  );
  const partial = missingSpecies.length > 0 || failedSpecies.length > 0 || failedLocations.length > 0;
  const coverageStatus: ForecastCoverageStatus = hasAvailableVisibleSpecies
    ? partial
      ? "partial"
      : "complete"
    : "unavailable";

  return {
    coverageStatus,
    partial: partial || coverageStatus !== "complete",
    speciesDispositions,
    missingSpecies,
    failedSpecies,
    failedLocations
  };
}

function mostSevereDisposition(
  visibility: ForecastSpeciesConfig["visibility"],
  dispositions: OieForecastSpeciesDisposition[]
): OieForecastSpeciesDisposition {
  if (visibility === "hidden") return "hidden";
  if (dispositions.includes("available")) return "available";
  if (dispositions.includes("unknown")) return "unknown";
  if (dispositions.includes("unavailable")) return "unavailable";
  return "unknown";
}

function withFailedLocations(
  snapshot: OieForecastSnapshotDocument,
  failedLocations: string[]
): OieForecastSnapshotDocument {
  if (failedLocations.length === 0) return snapshot;
  const coverage = buildCoverage(snapshot.days, failedLocations);
  return {
    ...snapshot,
    coverageStatus: coverage.coverageStatus,
    partial: coverage.partial,
    speciesDispositions: coverage.speciesDispositions,
    missingSpecies: coverage.missingSpecies,
    failedSpecies: coverage.failedSpecies,
    failedLocations: coverage.failedLocations
  };
}

export function buildRunId(nowIso: string): string {
  return `forecast-${nowIso.replace(/[^0-9A-Za-z]/g, "").slice(0, 15)}`;
}
