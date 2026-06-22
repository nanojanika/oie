import type {
  ForecastImportWriter,
  OpenMeteoAirQualityResponse,
  OpenMeteoLocationResponse,
  OieForecastDayDocument,
  OieForecastSnapshotDocument,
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
  "Prognoosi õietolmuväärtused on Open-Meteo/CAMS mudelipõhised hinnangud ja võivad erineda mõõdetud kohalikest õietolmuandmetest. Kasuta neid juhisena, mitte meditsiinilise nõuna.";

const DISCLAIMER_EN =
  "Forecast oie values are model-based estimates from Open-Meteo/CAMS and may differ from measured local oie counts. Use them as guidance, not medical advice.";

const CAMS_ATTRIBUTION =
  "Contains modified Open-Meteo air-quality forecast data based on CAMS European air-quality forecasts.";

export function normalizeOpenMeteoForecasts(
  response: OpenMeteoAirQualityResponse,
  nowIso: string,
  locations: ForecastLocationConfig[] = MVP_FORECAST_LOCATIONS
): OieForecastSnapshotDocument[] {
  const locationResponses = Array.isArray(response) ? response : [response];

  if (locationResponses.length !== locations.length) {
    throw new Error("partial_location_failure");
  }

  return locations.flatMap((location, index) => {
    const locationResponse = locationResponses[index];
    if (!locationResponse) {
      return [];
    }

    return [buildSnapshotForLocation(location, locationResponse, nowIso)];
  });
}

export function buildSnapshotForLocation(
  location: ForecastLocationConfig,
  response: OpenMeteoLocationResponse,
  nowIso: string
): OieForecastSnapshotDocument {
  const time = readHourlyTime(response);
  const dates = Array.from(new Set(time.map((timestamp) => timestamp.slice(0, 10)))).sort();
  const days = dates.map((date) => buildDay(date, time, response));
  const fallbackNow = nowIso;
  const validFrom = days[0]?.validFrom ?? fallbackNow;
  const validTo = days[days.length - 1]?.validTo ?? fallbackNow;

  return {
    schemaVersion: 1,
    source: OPEN_METEO_SOURCE_CONFIG.sourceLabel,
    sourceId: OPEN_METEO_SOURCE_CONFIG.sourceId,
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
    aggregationMethod: OPEN_METEO_SOURCE_CONFIG.aggregationMethod,
    thresholdVersion: OPEN_METEO_SOURCE_CONFIG.thresholdVersion,
    disclaimer: {
      et: DISCLAIMER_ET,
      en: DISCLAIMER_EN
    },
    sourceMetadata: {
      provider: OPEN_METEO_SOURCE_CONFIG.provider,
      upstreamProvider: OPEN_METEO_SOURCE_CONFIG.upstreamProvider,
      modelFamily: OPEN_METEO_SOURCE_CONFIG.modelFamily,
      domain: OPEN_METEO_SOURCE_CONFIG.domain,
      temporalResolution: "hourly",
      timezone: OPEN_METEO_SOURCE_CONFIG.timezone,
      forecastDays: OPEN_METEO_SOURCE_CONFIG.forecastDays,
      attribution: CAMS_ATTRIBUTION,
      silamImageImportStatus: "blocked"
    }
  };
}

export async function writeForecastSnapshots(
  snapshots: OieForecastSnapshotDocument[],
  writer: ForecastImportWriter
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
  if (!species.isSupported || species.sourceVariable == null) {
    return unavailableSpecies(species, null, species.unavailableReason ?? "source_variable_not_supported");
  }

  const rawValues = response.hourly?.[species.sourceVariable];
  if (!Array.isArray(rawValues)) {
    return unavailableSpecies(species, species.sourceVariable, "missing_source_variable");
  }

  if (rawValues.length !== expectedLength) {
    return unavailableSpecies(species, species.sourceVariable, "species_array_length_mismatch");
  }

  const numericValues = indices
    .map((index) => rawValues[index])
    .filter((value): value is number => typeof value === "number" && Number.isFinite(value));

  if (numericValues.length === 0) {
    return unavailableSpecies(species, species.sourceVariable, "null_only_day");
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
    visibility: species.visibility,
    forecastLabel: "prognoositud",
    sourceVariable: species.sourceVariable
  };
}

function unavailableSpecies(
  species: ForecastSpeciesConfig,
  sourceVariable: string | null,
  unavailableReason: string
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
    visibility: species.visibility,
    forecastLabel: "prognoositud",
    sourceVariable,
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
