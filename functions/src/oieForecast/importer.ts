import type { ForecastImportWriter, OpenMeteoAirQualityResponse } from "./forecastTypes.ts";
import { normalizeOpenMeteoForecasts, writeForecastSnapshots } from "./forecastMapper.ts";
import { buildOpenMeteoForecastUrl } from "./sourceConfig.ts";

export interface ForecastImporterOptions {
  fetchImpl: typeof fetch;
  writer: ForecastImportWriter;
  now?: () => Date;
}

export async function runOieForecastImport(options: ForecastImporterOptions): Promise<number> {
  const response = await options.fetchImpl(buildOpenMeteoForecastUrl());
  if (!response.ok) {
    throw new Error(`open_meteo_non_2xx_response_${response.status}`);
  }

  let payload: OpenMeteoAirQualityResponse;
  try {
    payload = (await response.json()) as OpenMeteoAirQualityResponse;
  } catch {
    throw new Error("open_meteo_malformed_json");
  }

  const nowIso = (options.now?.() ?? new Date()).toISOString();
  const snapshots = normalizeOpenMeteoForecasts(payload, nowIso);

  await writeForecastSnapshots(snapshots, options.writer);
  return snapshots.length;
}
