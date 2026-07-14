export const OPEN_METEO_SOURCE_CONFIG = {
  sourceId: "silam_oie_forecast",
  sourceLabel: "SILAM",
  provider: "SILAM",
  upstreamProvider: "SILAM Model / Copernicus Atmosphere Monitoring Service",
  modelFamily: "SILAM Model Forecast",
  endpoint: "https://air-quality-api.open-meteo.com/v1/air-quality",
  domain: "cams_europe",
  timezone: "Europe/Tallinn",
  forecastDays: 4,
  pastDays: 3,
  aggregationMethod: "daily_max",
  thresholdVersion: "oie-oie-severity-2026-06",
  expectedUpdateIntervalHours: 24,
  staleAfterHours: 30,
  hardExpireAfterHours: 48
} as const;

export const OPEN_METEO_HOURLY_VARIABLES = [
  "alder_oie",
  "birch_oie",
  "grass_oie",
  "mugwort_oie",
  "olive_oie",
  "ragweed_oie"
] as const;

export type OpenMeteoHourlyVariable = (typeof OPEN_METEO_HOURLY_VARIABLES)[number];

export type ForecastVisibility = "visible" | "hidden";

export interface ForecastLocationConfig {
  locationId: string;
  displayName: string;
  nameEt: string;
  nameEn: string;
  countryCode: "EE";
  latitude: number;
  longitude: number;
  mappedStationId: number;
  sortOrder: number;
}

export const MVP_FORECAST_LOCATIONS: ForecastLocationConfig[] = [
  {
    locationId: "tallinn",
    displayName: "Tallinn",
    nameEt: "Tallinn",
    nameEn: "Tallinn",
    countryCode: "EE",
    latitude: 59.4370,
    longitude: 24.7536,
    mappedStationId: 23,
    sortOrder: 10
  },
  {
    locationId: "tartu",
    displayName: "Tartu",
    nameEt: "Tartu",
    nameEn: "Tartu",
    countryCode: "EE",
    latitude: 58.3776,
    longitude: 26.7290,
    mappedStationId: 25,
    sortOrder: 20
  },
  {
    locationId: "parnu",
    displayName: "Pärnu",
    nameEt: "Pärnu",
    nameEn: "Parnu",
    countryCode: "EE",
    latitude: 58.3859,
    longitude: 24.4971,
    mappedStationId: 27,
    sortOrder: 30
  },
  {
    locationId: "johvi",
    displayName: "Jõhvi",
    nameEt: "Jõhvi",
    nameEn: "Johvi",
    countryCode: "EE",
    latitude: 59.3590,
    longitude: 27.4211,
    mappedStationId: 29,
    sortOrder: 40
  },
  {
    locationId: "kuressaare",
    displayName: "Kuressaare",
    nameEt: "Kuressaare",
    nameEn: "Kuressaare",
    countryCode: "EE",
    latitude: 58.2526,
    longitude: 22.4856,
    mappedStationId: 31,
    sortOrder: 50
  }
];

export interface ForecastSpeciesConfig {
  speciesKey: string;
  indicatorId: number | null;
  labelEt: string;
  labelEn: string;
  sourceVariable: OpenMeteoHourlyVariable | null;
  visibility: ForecastVisibility;
  isSupported: boolean;
  unavailableReason?: string;
  sortOrder: number;
}

export const FORECAST_SPECIES: ForecastSpeciesConfig[] = [
  {
    speciesKey: "ALDER",
    indicatorId: 51,
    labelEt: "Lepp",
    labelEn: "Alder",
    sourceVariable: "alder_oie",
    visibility: "visible",
    isSupported: true,
    sortOrder: 10
  },
  {
    speciesKey: "HAZEL",
    indicatorId: 59,
    labelEt: "Sarapuu",
    labelEn: "Hazel",
    sourceVariable: null,
    visibility: "visible",
    isSupported: false,
    unavailableReason: "source_variable_not_supported",
    sortOrder: 20
  },
  {
    speciesKey: "BIRCH",
    indicatorId: 48,
    labelEt: "Kask",
    labelEn: "Birch",
    sourceVariable: "birch_oie",
    visibility: "visible",
    isSupported: true,
    sortOrder: 30
  },
  {
    speciesKey: "GRASS",
    indicatorId: 49,
    labelEt: "Kõrrelised",
    labelEn: "Grass",
    sourceVariable: "grass_oie",
    visibility: "visible",
    isSupported: true,
    sortOrder: 40
  },
  {
    speciesKey: "MUGWORT",
    indicatorId: 57,
    labelEt: "Puju",
    labelEn: "Mugwort",
    sourceVariable: "mugwort_oie",
    visibility: "visible",
    isSupported: true,
    sortOrder: 50
  },
  {
    speciesKey: "ALTERNARIA",
    indicatorId: 44,
    labelEt: "Alternaria",
    labelEn: "Alternaria",
    sourceVariable: null,
    visibility: "visible",
    isSupported: false,
    unavailableReason: "source_variable_not_supported",
    sortOrder: 60
  },
  {
    speciesKey: "JUNIPER",
    indicatorId: 47,
    labelEt: "Kadakas",
    labelEn: "Juniper",
    sourceVariable: null,
    visibility: "visible",
    isSupported: false,
    unavailableReason: "source_variable_not_supported",
    sortOrder: 70
  },
  {
    speciesKey: "GOOSEFOOT",
    indicatorId: 62,
    labelEt: "Malts",
    labelEn: "Goosefoot",
    sourceVariable: null,
    visibility: "visible",
    isSupported: false,
    unavailableReason: "source_variable_not_supported",
    sortOrder: 80
  },
  {
    speciesKey: "RAGWEED",
    indicatorId: null,
    labelEt: "Ambroosia",
    labelEn: "Ragweed",
    sourceVariable: "ragweed_oie",
    visibility: "hidden",
    isSupported: true,
    sortOrder: 90
  },
  {
    speciesKey: "OLIVE",
    indicatorId: null,
    labelEt: "Õlipuu",
    labelEn: "Olive",
    sourceVariable: "olive_oie",
    visibility: "hidden",
    isSupported: true,
    sortOrder: 100
  }
];

export function buildOpenMeteoForecastUrl(
  locations: ForecastLocationConfig[] = MVP_FORECAST_LOCATIONS
): string {
  const url = new URL(OPEN_METEO_SOURCE_CONFIG.endpoint);

  url.searchParams.set("latitude", locations.map((location) => formatCoordinate(location.latitude)).join(","));
  url.searchParams.set("longitude", locations.map((location) => formatCoordinate(location.longitude)).join(","));
  url.searchParams.set("hourly", OPEN_METEO_HOURLY_VARIABLES.join(","));
  url.searchParams.set("domains", OPEN_METEO_SOURCE_CONFIG.domain);
  url.searchParams.set("timezone", OPEN_METEO_SOURCE_CONFIG.timezone);
  url.searchParams.set("forecast_days", String(OPEN_METEO_SOURCE_CONFIG.forecastDays));
  url.searchParams.set("past_days", String(OPEN_METEO_SOURCE_CONFIG.pastDays));

  return url.toString();
}

function formatCoordinate(value: number): string {
  return value.toFixed(4);
}
