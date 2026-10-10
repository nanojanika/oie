import assert from "node:assert/strict";
import test from "node:test";
import type {
  ForecastImportWriter,
  OieForecastSnapshotDocument
} from "../../src/oieForecast/forecastTypes.ts";
import { buildSnapshotForLocation } from "../../src/oieForecast/forecastMapper.ts";
import { runOieForecastImport, type ForecastImportLogger } from "../../src/oieForecast/importer.ts";
import { MVP_FORECAST_LOCATIONS } from "../../src/oieForecast/sourceConfig.ts";

const nowIso = "2026-06-22T09:00:00.000Z";

test("runOieForecastImport fetches Open-Meteo and writes latest Firestore cache documents", async () => {
  const writer = new MemoryForecastWriter();
  const logger = new MemoryLogger();

  const fetchImpl = async (url: string | URL | Request) => {
    const requestUrl = new URL(String(url));
    assert.equal(requestUrl.searchParams.get("domains"), "cams_europe");
    assert.equal(requestUrl.searchParams.get("timezone"), "Europe/Tallinn");
    assert.equal(requestUrl.searchParams.get("timeformat"), "unixtime");
    assert.equal(requestUrl.searchParams.get("forecast_days"), "4");

    return {
      ok: true,
      status: 200,
      async json() {
        return [
          responseFor(1),
          responseFor(2),
          responseFor(3),
          responseFor(4),
          responseFor(5)
        ];
      }
    } as Response;
  };

  const result = await runOieForecastImport({
    fetchImpl,
    writer,
    logger,
    now: () => new Date(nowIso)
  });

  assert.equal(result.status, "success");
  assert.equal(result.writeCount, 5);
  assert.deepEqual(writer.writeOrder, ["tallinn", "tartu", "parnu", "johvi", "kuressaare"]);
  const tallinn = writer.documents.get("tallinn");
  assert(tallinn);
  assert.equal(tallinn.sourceId, "open_meteo_cams_forecast");
  assert.equal(tallinn.runId, "forecast-20260622T090000");
  assert.equal(tallinn.location.coordinatePrecision, "city_centroid");
  assert.equal(tallinn.expectedNextUpdateAt, "2026-06-23T09:00:00.000Z");
  assert.equal(tallinn.days[0].species.find((species) => species.speciesKey === "BIRCH")?.value, 2);
  assert.equal(logger.entries.at(-1)?.fields?.status, "success");
});

test("full source failure preserves last valid snapshots and marks them unavailable", async () => {
  const existing = buildSnapshotForLocation(MVP_FORECAST_LOCATIONS[0], responseFor(1), "2026-06-21T09:00:00.000Z");
  const writer = new MemoryForecastWriter([["tallinn", existing]]);
  const logger = new MemoryLogger();

  const result = await runOieForecastImport({
    fetchImpl: async () => ({ ok: false, status: 503 } as Response),
    writer,
    logger,
    now: () => new Date(nowIso)
  });

  assert.equal(result.status, "unavailable");
  assert.equal(result.stalePreservedCount, 1);
  const preserved = writer.documents.get("tallinn");
  assert(preserved);
  assert.equal(preserved.isStale, true);
  assert.equal(preserved.staleReason, "SOURCE_HTTP_503");
  assert.equal(preserved.coverageStatus, "unavailable");
  assert.equal(preserved.days.length, existing.days.length);
});

test("malformed JSON without existing snapshots is reported without cache writes", async () => {
  const writer = new MemoryForecastWriter();

  const result = await runOieForecastImport({
    fetchImpl: async () => ({
      ok: true,
      status: 200,
      async json() {
        throw new Error("bad json");
      }
    } as unknown as Response),
    writer,
    logger: new MemoryLogger(),
    now: () => new Date(nowIso)
  });

  assert.equal(result.status, "failed");
  assert.equal(result.writeCount, 0);
  assert.equal(writer.writeOrder.length, 0);
});

test("partial location failure writes successful snapshots and preserves failed locations", async () => {
  const existingTartu = buildSnapshotForLocation(
    MVP_FORECAST_LOCATIONS[1],
    responseFor(7),
    "2026-06-21T09:00:00.000Z"
  );
  const writer = new MemoryForecastWriter([["tartu", existingTartu]]);

  const result = await runOieForecastImport({
    fetchImpl: async () => ({
      ok: true,
      status: 200,
      async json() {
        return [
          responseFor(1),
          { hourly: { birch_pollen: [1, 2] } },
          responseFor(3)
        ];
      }
    } as Response),
    writer,
    logger: new MemoryLogger(),
    now: () => new Date(nowIso)
  });

  assert.equal(result.status, "partial");
  assert.deepEqual(result.failedLocations, ["tartu", "johvi", "kuressaare"]);
  assert.equal(writer.documents.get("tallinn")?.failedLocations.includes("tartu"), true);
  assert.equal(writer.documents.get("parnu")?.location.locationId, "parnu");
  assert.equal(writer.documents.get("tartu")?.isStale, true);
  assert.equal(writer.documents.get("tartu")?.coverageStatus, "unavailable");
});

test("missing species writes partial snapshots without deleting useful species values", async () => {
  const writer = new MemoryForecastWriter();

  const result = await runOieForecastImport({
    fetchImpl: async () => ({
      ok: true,
      status: 200,
      async json() {
        return [
          responseFor(1, ["grass_pollen"]),
          responseFor(2, ["grass_pollen"]),
          responseFor(3, ["grass_pollen"]),
          responseFor(4, ["grass_pollen"]),
          responseFor(5, ["grass_pollen"])
        ];
      }
    } as Response),
    writer,
    logger: new MemoryLogger(),
    now: () => new Date(nowIso)
  });

  const tallinn = writer.documents.get("tallinn");
  assert(tallinn);
  const birch = tallinn.days[0].species.find((species) => species.speciesKey === "BIRCH");
  const grass = tallinn.days[0].species.find((species) => species.speciesKey === "GRASS");

  assert.equal(result.status, "partial");
  assert.deepEqual(result.failedSpecies, ["GRASS"]);
  assert.equal(result.writeCount, 5);
  assert.equal(tallinn.coverageStatus, "partial");
  assert.equal(birch?.value, 2);
  assert.equal(grass?.severity, "UNKNOWN");
  assert.equal(grass?.disposition, "unknown");
});

test("unparsable species values are preserved as UNKNOWN without deleting snapshot", async () => {
  const writer = new MemoryForecastWriter();

  const result = await runOieForecastImport({
    fetchImpl: async () => ({
      ok: true,
      status: 200,
      async json() {
        const response = responseFor(1);
        response.hourly.birch_pollen = ["bad", null] as unknown as number[];
        return [response, responseFor(2), responseFor(3), responseFor(4), responseFor(5)];
      }
    } as Response),
    writer,
    logger: new MemoryLogger(),
    now: () => new Date(nowIso)
  });

  const tallinn = writer.documents.get("tallinn");
  assert(tallinn);
  const birch = tallinn.days[0].species.find((species) => species.speciesKey === "BIRCH");

  assert.equal(result.status, "partial");
  assert(tallinn.failedSpecies.includes("BIRCH"));
  assert.equal(birch?.severity, "UNKNOWN");
  assert.equal(birch?.isAvailable, false);
  assert.equal(writer.documents.get("tartu")?.location.locationId, "tartu");
});

test("structured logs include observability fields and omit raw source details", async () => {
  const writer = new MemoryForecastWriter();
  const logger = new MemoryLogger();

  await runOieForecastImport({
    fetchImpl: async () => ({
      ok: true,
      status: 200,
      async json() {
        return [
          responseFor(1),
          responseFor(2),
          responseFor(3),
          responseFor(4),
          responseFor(5)
        ];
      }
    } as Response),
    writer,
    logger,
    now: () => new Date(nowIso)
  });

  const encodedLog = JSON.stringify(logger.entries);
  assert(encodedLog.includes("runId"));
  assert(encodedLog.includes("sourceTimestamp"));
  assert(encodedLog.includes("successfulLocationCount"));
  assert(encodedLog.includes("visibleSpeciesCount"));
  assert(!encodedLog.includes("https://"));
  assert(!encodedLog.includes("air-quality-api"));
  assert(!encodedLog.includes("alder_pollen"));
  assert(!encodedLog.includes("cams_europe"));
});

class MemoryForecastWriter implements ForecastImportWriter {
  readonly documents = new Map<string, OieForecastSnapshotDocument>();
  readonly writeOrder: string[] = [];

  constructor(entries: Array<[string, OieForecastSnapshotDocument]> = []) {
    for (const [locationId, snapshot] of entries) {
      this.documents.set(locationId, snapshot);
    }
  }

  async readLatestSnapshot(locationId: string): Promise<OieForecastSnapshotDocument | null> {
    return this.documents.get(locationId) ?? null;
  }

  async writeLatestSnapshot(locationId: string, snapshot: OieForecastSnapshotDocument): Promise<void> {
    this.writeOrder.push(locationId);
    this.documents.set(locationId, snapshot);
  }
}

class MemoryLogger implements ForecastImportLogger {
  readonly entries: Array<{ level: string; message: string; fields?: Record<string, unknown> }> = [];

  info(message: string, fields?: Record<string, unknown>): void {
    this.entries.push({ level: "info", message, fields });
  }

  warn(message: string, fields?: Record<string, unknown>): void {
    this.entries.push({ level: "warn", message, fields });
  }

  error(message: string, fields?: Record<string, unknown>): void {
    this.entries.push({ level: "error", message, fields });
  }
}

function responseFor(seed: number, omitVariables: string[] = []) {
  const values = [seed, seed + 1];
  const hourly: Record<string, unknown> = {
    time: [Date.parse("2026-06-21T21:00:00Z") / 1000, Date.parse("2026-06-21T22:00:00Z") / 1000],
    alder_pollen: values,
    birch_pollen: values,
    grass_pollen: values,
    mugwort_pollen: values,
    olive_pollen: values,
    ragweed_pollen: values
  };

  for (const variable of omitVariables) {
    delete hourly[variable];
  }

  return {
    hourly: {
      ...hourly
    },
    hourly_units: {
      alder_pollen: "Grains/m³",
      birch_pollen: "Grains/m³",
      grass_pollen: "Grains/m³",
      mugwort_pollen: "Grains/m³",
      olive_pollen: "Grains/m³",
      ragweed_pollen: "Grains/m³"
    }
  };
}

test("a source that does not answer in time counts as unreachable and keeps the stale snapshot", async () => {
  const nowIso = "2026-06-21T10:00:00.000Z";
  const existing = buildSnapshotForLocation(MVP_FORECAST_LOCATIONS[0], responseFor(1), "2026-06-21T09:00:00.000Z");
  const writer = new MemoryForecastWriter([["tallinn", existing]]);
  let sawSignal = false;

  const result = await runOieForecastImport({
    fetchImpl: (_url: string | URL | Request, init?: RequestInit) =>
      new Promise<Response>((_resolve, reject) => {
        sawSignal = init?.signal != null;
        const keepAlive = setInterval(() => {}, 1_000);
        init?.signal?.addEventListener("abort", () => {
          clearInterval(keepAlive);
          reject(init.signal?.reason);
        });
      }),
    fetchTimeoutMs: 10,
    writer,
    logger: new MemoryLogger(),
    now: () => new Date(nowIso)
  });

  assert.equal(sawSignal, true);
  assert.equal(result.status, "unavailable");
  assert.equal(writer.documents.get("tallinn")?.staleReason, "SOURCE_UNREACHABLE");
});
