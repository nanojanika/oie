import type { ForecastImportWriter, OpenMeteoAirQualityResponse } from "./forecastTypes.ts";
import {
  buildRunId,
  normalizeOpenMeteoForecastRun,
  writeForecastSnapshots
} from "./forecastMapper.ts";
import { FORECAST_SPECIES, MVP_FORECAST_LOCATIONS, buildOpenMeteoForecastUrl } from "./sourceConfig.ts";

type ForecastImportStatus = "success" | "partial" | "unavailable" | "failed";

export interface ForecastImportLogger {
  info(message: string, fields?: Record<string, unknown>): void;
  warn(message: string, fields?: Record<string, unknown>): void;
  error(message: string, fields?: Record<string, unknown>): void;
}

export interface ForecastImporterOptions {
  fetchImpl: typeof fetch;
  fetchTimeoutMs?: number;
  writer: ForecastImportWriter;
  now?: () => Date;
  logger?: ForecastImportLogger;
  runIdFactory?: (nowIso: string) => string;
}

export interface ForecastImportResult {
  runId: string;
  status: ForecastImportStatus;
  sourceTimestamp: string | null;
  locationCount: number;
  successfulLocationCount: number;
  writeCount: number;
  stalePreservedCount: number;
  failedLocations: string[];
  failedSpecies: string[];
}

const DEFAULT_FETCH_TIMEOUT_MS = 20_000;

export async function runOieForecastImport(options: ForecastImporterOptions): Promise<ForecastImportResult> {
  const nowIso = (options.now?.() ?? new Date()).toISOString();
  const runId = options.runIdFactory?.(nowIso) ?? buildRunId(nowIso);
  const logger = options.logger ?? consoleLogger;

  let response: Response;
  try {
    response = await options.fetchImpl(buildOpenMeteoForecastUrl(), {
      signal: AbortSignal.timeout(options.fetchTimeoutMs ?? DEFAULT_FETCH_TIMEOUT_MS)
    });
  } catch {
    return preserveFullFailure(options.writer, logger, nowIso, runId, "SOURCE_UNREACHABLE");
  }

  if (!response.ok) {
    return preserveFullFailure(options.writer, logger, nowIso, runId, `SOURCE_HTTP_${response.status}`);
  }

  let payload: OpenMeteoAirQualityResponse;
  try {
    payload = (await response.json()) as OpenMeteoAirQualityResponse;
  } catch (error) {
    const timedOut = error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError");
    return preserveFullFailure(options.writer, logger, nowIso, runId, timedOut ? "SOURCE_UNREACHABLE" : "SOURCE_MALFORMED_JSON");
  }

  const normalized = normalizeOpenMeteoForecastRun(payload, nowIso, MVP_FORECAST_LOCATIONS, runId);
  const snapshots = normalized.snapshots;

  if (snapshots.length === 0) {
    return preserveFullFailure(options.writer, logger, nowIso, runId, "SOURCE_NO_USABLE_LOCATIONS");
  }

  await writeForecastSnapshots(snapshots, options.writer);
  const stalePreservedCount = await preserveFailedLocationSnapshots(
    options.writer,
    nowIso,
    runId,
    normalized.failedLocations,
    "PARTIAL_LOCATION_FAILURE"
  );

  const status: ForecastImportStatus =
    normalized.failedLocations.length > 0 || normalized.failedSpecies.length > 0
      ? "partial"
      : "success";
  const result: ForecastImportResult = {
    runId,
    status,
    sourceTimestamp: nowIso,
    locationCount: MVP_FORECAST_LOCATIONS.length,
    successfulLocationCount: snapshots.length,
    writeCount: snapshots.length + stalePreservedCount,
    stalePreservedCount,
    failedLocations: normalized.failedLocations,
    failedSpecies: normalized.failedSpecies
  };

  logImportResult(logger, result);
  return result;
}

async function preserveFullFailure(
  writer: ForecastImportWriter,
  logger: ForecastImportLogger,
  nowIso: string,
  runId: string,
  staleReason: string
): Promise<ForecastImportResult> {
  const failedLocations = MVP_FORECAST_LOCATIONS.map((location) => location.locationId);
  const stalePreservedCount = await preserveFailedLocationSnapshots(
    writer,
    nowIso,
    runId,
    failedLocations,
    staleReason
  );
  const result: ForecastImportResult = {
    runId,
    status: stalePreservedCount > 0 ? "unavailable" : "failed",
    sourceTimestamp: null,
    locationCount: MVP_FORECAST_LOCATIONS.length,
    successfulLocationCount: 0,
    writeCount: stalePreservedCount,
    stalePreservedCount,
    failedLocations,
    failedSpecies: FORECAST_SPECIES
      .filter((species) => species.visibility === "visible")
      .map((species) => species.speciesKey)
  };

  logImportResult(logger, result);
  return result;
}

async function preserveFailedLocationSnapshots(
  writer: ForecastImportWriter,
  nowIso: string,
  runId: string,
  failedLocations: string[],
  staleReason: string
): Promise<number> {
  let preserved = 0;

  for (const locationId of failedLocations) {
    const existing = await writer.readLatestSnapshot(locationId);
    if (!existing) continue;

    await writer.writeLatestSnapshot(locationId, {
      ...existing,
      runId,
      updatedAt: nowIso,
      isStale: true,
      staleReason,
      coverageStatus: "unavailable",
      partial: true,
      failedLocations,
      failedSpecies: existing.failedSpecies,
      missingSpecies: existing.missingSpecies,
      speciesDispositions: existing.speciesDispositions
    });
    preserved += 1;
  }

  return preserved;
}

function logImportResult(logger: ForecastImportLogger, result: ForecastImportResult): void {
  const fields = {
    runId: result.runId,
    sourceTimestamp: result.sourceTimestamp,
    locationCount: result.locationCount,
    successfulLocationCount: result.successfulLocationCount,
    visibleSpeciesCount: FORECAST_SPECIES.filter((species) => species.visibility === "visible").length,
    writeCount: result.writeCount,
    stalePreservedCount: result.stalePreservedCount,
    failedLocations: result.failedLocations,
    failedSpecies: result.failedSpecies,
    status: result.status
  };

  if (result.status === "success") {
    logger.info("oie_forecast_import_completed", fields);
  } else if (result.status === "partial" || result.status === "unavailable") {
    logger.warn("oie_forecast_import_completed", fields);
  } else {
    logger.error("oie_forecast_import_completed", fields);
  }
}

const consoleLogger: ForecastImportLogger = {
  info: (message, fields) => console.info(message, fields),
  warn: (message, fields) => console.warn(message, fields),
  error: (message, fields) => console.error(message, fields)
};
