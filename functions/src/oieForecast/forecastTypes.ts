import type { ForecastLocationConfig } from "./sourceConfig.ts";

export type ForecastSeverity = "UNKNOWN" | "NONE" | "LOW" | "MODERATE" | "HIGH" | "VERY_HIGH";

export interface OpenMeteoLocationResponse {
  latitude?: number;
  longitude?: number;
  generationtime_ms?: number;
  utc_offset_seconds?: number;
  timezone?: string;
  timezone_abbreviation?: string;
  hourly_units?: Record<string, string>;
  hourly?: {
    time?: string[];
    [variable: string]: unknown;
  };
}

export type OpenMeteoAirQualityResponse = OpenMeteoLocationResponse | OpenMeteoLocationResponse[];

export interface OieForecastSnapshotDocument {
  schemaVersion: 1;
  source: string;
  sourceId: string;
  modelRunAt: string;
  generatedAt: string;
  updatedAt: string;
  expectedNextUpdateAt: string;
  staleAfter: string;
  hardExpiresAt: string;
  validFrom: string;
  validTo: string;
  isStale: boolean;
  staleReason: string | null;
  location: ForecastLocationDocument;
  days: OieForecastDayDocument[];
  aggregationMethod: "daily_max";
  thresholdVersion: string;
  disclaimer: {
    et: string;
    en: string;
  };
  sourceMetadata: {
    provider: string;
    upstreamProvider: string;
    modelFamily: string;
    domain: string;
    temporalResolution: "hourly";
    timezone: string;
    forecastDays: number;
    attribution: string;
    silamImageImportStatus: "blocked";
  };
}

export interface ForecastLocationDocument {
  locationId: string;
  displayName: string;
  nameEt: string;
  nameEn: string;
  countryCode: "EE";
  latitude: number;
  longitude: number;
  coordinatePrecision: "city_centroid";
  mappedStationId: number;
}

export interface OieForecastDayDocument {
  date: string;
  validFrom: string;
  validTo: string;
  species: OieForecastSpeciesDocument[];
}

export interface OieForecastSpeciesDocument {
  speciesKey: string;
  indicatorId: number | null;
  labelEt: string;
  labelEn: string;
  value: number | null;
  unit: string | null;
  severity: ForecastSeverity;
  trend: null;
  quality: "MODEL_FORECAST" | "UNKNOWN";
  isAvailable: boolean;
  visibility: "visible" | "hidden";
  forecastLabel: "prognoositud";
  sourceVariable: string | null;
  unavailableReason?: string;
}

export interface ForecastSnapshotBuildInput {
  location: ForecastLocationConfig;
  response: OpenMeteoLocationResponse;
}

export interface ForecastImportWriter {
  writeLatestSnapshot(locationId: string, snapshot: OieForecastSnapshotDocument): Promise<void>;
}
