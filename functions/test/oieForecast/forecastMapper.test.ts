import assert from "node:assert/strict";
import test from "node:test";
import type { OpenMeteoLocationResponse } from "../../src/oieForecast/forecastTypes.ts";
import {
  buildSnapshotForLocation,
  normalizeOpenMeteoForecastRun,
  normalizeOpenMeteoForecasts
} from "../../src/oieForecast/forecastMapper.ts";
import { FORECAST_SPECIES, MVP_FORECAST_LOCATIONS } from "../../src/oieForecast/sourceConfig.ts";

const nowIso = "2026-06-22T09:00:00.000Z";

test("normalizeOpenMeteoForecasts parses multi-location response", () => {
  const snapshots = normalizeOpenMeteoForecasts(
    [
      responseFor({ birch_pollen: [1, 2] }),
      responseFor({ birch_pollen: [3, 4] })
    ],
    nowIso,
    MVP_FORECAST_LOCATIONS.slice(0, 2)
  );

  assert.equal(snapshots.length, 2);
  assert.equal(snapshots[0].location.locationId, "tallinn");
  assert.equal(snapshots[1].location.locationId, "tartu");
});

test("MVP forecast location catalog exposes all canonical location IDs", () => {
  assert.deepEqual(
    MVP_FORECAST_LOCATIONS.map((location) => location.locationId),
    ["tallinn", "tartu", "parnu", "johvi", "kuressaare"]
  );
});

test("forecast species catalog represents visible forecastable species and hidden non-MVP species", () => {
  const dispositions = new Map(FORECAST_SPECIES.map((species) => [species.speciesKey, species]));

  assert.deepEqual(
    FORECAST_SPECIES.filter((species) => species.visibility === "visible").map((species) => species.speciesKey),
    ["ALDER", "BIRCH", "GRASS", "MUGWORT"]
  );
  assert.equal(dispositions.has("HAZEL"), false);
  assert.equal(dispositions.has("ALTERNARIA"), false);
  assert.equal(dispositions.has("JUNIPER"), false);
  assert.equal(dispositions.has("GOOSEFOOT"), false);
  assert.equal(dispositions.get("RAGWEED")?.visibility, "hidden");
  assert.equal(dispositions.get("OLIVE")?.visibility, "hidden");
});

test("buildSnapshotForLocation aggregates hourly values to daily maximum by Tallinn local date", () => {
  const snapshot = buildSnapshotForLocation(
    MVP_FORECAST_LOCATIONS[0],
    responseFor({
      alder_pollen: [1, 12, 4, 2],
      birch_pollen: [4, 41, 6, 3],
      grass_pollen: [0, 9, 11, 2],
      mugwort_pollen: [null, 5, null, 7],
      olive_pollen: [1, 1, 1, 1],
      ragweed_pollen: [2, 2, 2, 2]
    }),
    nowIso
  );

  assert.equal(snapshot.location.locationId, "tallinn");
  assert.equal(snapshot.source, "Open-Meteo");
  assert.equal(snapshot.runId, "forecast-20260622T090000");
  assert.deepEqual(snapshot.days.map((day) => day.date), ["2026-06-22", "2026-06-23"]);

  const firstDay = snapshot.days[0];
  assert.equal(firstDay.validFrom, "2026-06-21T21:00:00.000Z");
  assert.equal(firstDay.species.find((species) => species.speciesKey === "ALDER")?.value, 12);
  assert.equal(firstDay.species.find((species) => species.speciesKey === "ALDER")?.severity, "MODERATE");
  assert.equal(firstDay.species.find((species) => species.speciesKey === "BIRCH")?.severity, "HIGH");
  assert.equal(firstDay.species.find((species) => species.speciesKey === "GRASS")?.severity, "LOW");
  assert.equal(firstDay.species.find((species) => species.speciesKey === "MUGWORT")?.value, 5);
  assert.equal(firstDay.species.find((species) => species.speciesKey === "BIRCH")?.disposition, "available");
  assert.equal(snapshot.speciesDispositions.BIRCH, "available");
  assert.equal(snapshot.speciesDispositions.HAZEL, undefined);
  assert.deepEqual(snapshot.missingSpecies, []);
  assert.equal(snapshot.coverageStatus, "complete");
});

test("days across the spring DST switch follow the real Tallinn date of each hour", () => {
  const start = epochSeconds("2026-03-27T21:00:00Z");
  const hours = Array.from({ length: 72 }, (_, index) => index);
  const response = responseFor({});
  if (!response.hourly) throw new Error("missing hourly test fixture");
  response.hourly.time = hours.map((index) => start + index * 3600);
  for (const variable of ["birch_pollen", "grass_pollen", "mugwort_pollen", "olive_pollen", "ragweed_pollen"]) {
    response.hourly[variable] = hours;
  }
  response.hourly.alder_pollen = hours.map((index) => 100 - index);

  const snapshot = buildSnapshotForLocation(MVP_FORECAST_LOCATIONS[0], response, nowIso);
  const dailyMax = (date: string, speciesKey: string) =>
    snapshot.days.find((day) => day.date === date)?.species.find((species) => species.speciesKey === speciesKey)?.value;
  const birchMax = (date: string) => dailyMax(date, "BIRCH");
  const firstHour = (date: string) => 100 - (dailyMax(date, "ALDER") ?? Number.NaN);

  assert.deepEqual(snapshot.days.map((day) => day.date), ["2026-03-28", "2026-03-29", "2026-03-30"]);
  assert.deepEqual([firstHour("2026-03-28"), birchMax("2026-03-28")], [1, 24]);
  assert.deepEqual([firstHour("2026-03-29"), birchMax("2026-03-29")], [25, 47]);
  assert.deepEqual([firstHour("2026-03-30"), birchMax("2026-03-30")], [48, 71]);
  assert.equal(snapshot.days[1].validFrom, "2026-03-28T22:00:00.000Z");
  assert.equal(snapshot.days[1].validTo, "2026-03-29T21:00:00.000Z");
});

test("a single-hour date is kept when it is the whole series", () => {
  const response = responseFor({ birch_pollen: [7] });
  if (!response.hourly) throw new Error("missing hourly test fixture");
  response.hourly.time = [epochSeconds("2026-06-21T21:00:00Z")];
  for (const variable of ["alder_pollen", "grass_pollen", "mugwort_pollen", "olive_pollen", "ragweed_pollen"]) {
    response.hourly[variable] = [1];
  }

  const snapshot = buildSnapshotForLocation(MVP_FORECAST_LOCATIONS[0], response, nowIso);

  assert.deepEqual(snapshot.days.map((day) => day.date), ["2026-06-22"]);
});

test("single-hour dates are kept when no full day is next to them", () => {
  const response = responseFor({ birch_pollen: [3, 4] });
  if (!response.hourly) throw new Error("missing hourly test fixture");
  response.hourly.time = [epochSeconds("2026-06-21T20:00:00Z"), epochSeconds("2026-06-21T21:00:00Z")];
  for (const variable of ["alder_pollen", "grass_pollen", "mugwort_pollen", "olive_pollen", "ragweed_pollen"]) {
    response.hourly[variable] = [1, 1];
  }

  const snapshot = buildSnapshotForLocation(MVP_FORECAST_LOCATIONS[0], response, nowIso);

  assert.deepEqual(snapshot.days.map((day) => day.date), ["2026-06-21", "2026-06-22"]);
});

test("ISO time labels (no timeformat=unixtime) fail the location instead of being misread", () => {
  const response = responseFor({});
  if (!response.hourly) throw new Error("missing hourly test fixture");
  (response.hourly as Record<string, unknown>).time = ["2026-06-22T00:00", "2026-06-22T01:00", "2026-06-23T00:00", "2026-06-23T01:00"];

  assert.throws(() => buildSnapshotForLocation(MVP_FORECAST_LOCATIONS[0], response, nowIso), /missing_hourly_time_array/);
  (response.hourly as Record<string, unknown>).time = [1e13, 1e13 + 3600, 1e13 + 7200, 1e13 + 10800];
  assert.throws(() => buildSnapshotForLocation(MVP_FORECAST_LOCATIONS[0], response, nowIso), /missing_hourly_time_array/);
});

test("forecast threshold bands preserve the approved MVP severity table", () => {
  const cases: Array<[number, string]> = [
    [0, "NONE"],
    [0.1, "LOW"],
    [10, "LOW"],
    [10.1, "MODERATE"],
    [30, "MODERATE"],
    [30.1, "HIGH"],
    [100, "HIGH"],
    [100.1, "VERY_HIGH"]
  ];

  for (const [value, expectedSeverity] of cases) {
    const snapshot = buildSnapshotForLocation(
      MVP_FORECAST_LOCATIONS[0],
      responseFor({ birch_pollen: [value, value, value, value] }),
      nowIso
    );

    assert.equal(snapshot.thresholdVersion, "oie-pollen-severity-2026-06");
    assert.equal(snapshot.aggregationMethod, "daily_max");
    assert.equal(
      snapshot.days[0].species.find((species) => species.speciesKey === "BIRCH")?.severity,
      expectedSeverity
    );
  }
});

test("missing source variable maps species to UNKNOWN unavailable", () => {
  const snapshot = buildSnapshotForLocation(
    MVP_FORECAST_LOCATIONS[0],
    responseFor({ birch_pollen: [1, 2] }, ["alder_pollen"]),
    nowIso
  );

  const alder = snapshot.days[0].species.find((species) => species.speciesKey === "ALDER");
  assert.equal(alder?.isAvailable, false);
  assert.equal(alder?.severity, "UNKNOWN");
  assert.equal(alder?.disposition, "unknown");
  assert.equal(alder?.unavailableReason, "missing_source_variable");
});

test("null-only day maps to UNKNOWN unavailable while mixed null values keep numeric maximum", () => {
  const snapshot = buildSnapshotForLocation(
    MVP_FORECAST_LOCATIONS[0],
    responseFor({
      alder_pollen: [null, null, null, null],
      birch_pollen: [null, 8, null, 4]
    }),
    nowIso
  );

  const firstDay = snapshot.days[0];
  const alder = firstDay.species.find((species) => species.speciesKey === "ALDER");
  const birch = firstDay.species.find((species) => species.speciesKey === "BIRCH");

  assert.equal(alder?.isAvailable, false);
  assert.equal(alder?.unavailableReason, "null_only_day");
  assert.equal(alder?.severity, "UNKNOWN");
  assert.equal(alder?.disposition, "unknown");
  assert.equal(birch?.isAvailable, true);
  assert.equal(birch?.value, 8);
});

test("unparsable source values map to UNKNOWN and never measured NONE", () => {
  const response = responseFor({}) as unknown as OpenMeteoLocationResponse;
  if (!response.hourly) throw new Error("missing hourly test fixture");
  response.hourly.birch_pollen = ["not-a-number", null, Number.NaN, undefined];

  const snapshot = buildSnapshotForLocation(MVP_FORECAST_LOCATIONS[0], response, nowIso);
  const birch = snapshot.days[0].species.find((species) => species.speciesKey === "BIRCH");

  assert.equal(birch?.isAvailable, false);
  assert.equal(birch?.severity, "UNKNOWN");
  assert.equal(birch?.disposition, "unknown");
  assert.notEqual(birch?.severity, "NONE");
});

test("hidden species are kept out of default available forecast rows", () => {
  const snapshot = buildSnapshotForLocation(
    MVP_FORECAST_LOCATIONS[0],
    responseFor({
      olive_pollen: [100, 120],
      ragweed_pollen: [40, 50]
    }),
    nowIso
  );

  assert.equal(snapshot.days[0].species.find((species) => species.speciesKey === "OLIVE")?.visibility, "hidden");
  assert.equal(snapshot.days[0].species.find((species) => species.speciesKey === "RAGWEED")?.visibility, "hidden");
  assert.equal(snapshot.days[0].species.find((species) => species.speciesKey === "OLIVE")?.disposition, "hidden");
  assert.equal(snapshot.days[0].species.find((species) => species.speciesKey === "RAGWEED")?.isAvailable, false);
});

test("removed measured-only species are not emitted as forecast rows", () => {
  const snapshot = buildSnapshotForLocation(MVP_FORECAST_LOCATIONS[0], responseFor({}), nowIso);

  assert.equal(snapshot.days[0].species.some((species) => species.speciesKey === "HAZEL"), false);
  assert.equal(snapshot.days[0].species.some((species) => species.speciesKey === "ALTERNARIA"), false);
  assert.equal(snapshot.days[0].species.some((species) => species.speciesKey === "JUNIPER"), false);
  assert.equal(snapshot.days[0].species.some((species) => species.speciesKey === "GOOSEFOOT"), false);
  assert.equal(snapshot.speciesDispositions.HAZEL, undefined);
});

test("stale metadata follows 24h expected update, 30h stale, and 48h hard expiry", () => {
  const snapshot = buildSnapshotForLocation(MVP_FORECAST_LOCATIONS[0], responseFor({}), nowIso);

  assert.equal(snapshot.expectedNextUpdateAt, "2026-06-23T09:00:00.000Z");
  assert.equal(snapshot.staleAfter, "2026-06-23T15:00:00.000Z");
  assert.equal(snapshot.hardExpiresAt, "2026-06-24T09:00:00.000Z");
  assert.equal(snapshot.isStale, false);
  assert.equal(snapshot.staleReason, null);
});

test("missing species does not fail the whole location snapshot", () => {
  const snapshot = buildSnapshotForLocation(
    MVP_FORECAST_LOCATIONS[0],
    responseFor({ birch_pollen: [1, 2] }, ["grass_pollen"]),
    nowIso
  );

  assert.equal(snapshot.location.locationId, "tallinn");
  assert.equal(snapshot.days.length, 2);
  assert.equal(snapshot.speciesDispositions.GRASS, "unknown");
  assert(snapshot.failedSpecies.includes("GRASS"));
  assert.equal(snapshot.coverageStatus, "partial");
});

test("one failed city does not prevent successful city snapshots", () => {
  const result = normalizeOpenMeteoForecastRun(
    [
      responseFor({ birch_pollen: [1, 2] }),
      { hourly: { birch_pollen: [1, 2] } },
      responseFor({ birch_pollen: [5, 6] })
    ],
    nowIso,
    MVP_FORECAST_LOCATIONS.slice(0, 3)
  );

  assert.deepEqual(result.snapshots.map((snapshot) => snapshot.location.locationId), ["tallinn", "parnu"]);
  assert.deepEqual(result.failedLocations, ["tartu"]);
  assert.deepEqual(result.snapshots[0].failedLocations, ["tartu"]);
});

test("public snapshot omits raw source and backend-only fields", () => {
  const snapshot = buildSnapshotForLocation(MVP_FORECAST_LOCATIONS[0], responseFor({}), nowIso);
  const encoded = JSON.stringify(snapshot);

  assert(!encoded.includes("https://"));
  assert(!encoded.includes("air-quality-api"));
  assert(!encoded.includes("sourceVariable"));
  assert(!encoded.includes("alder_pollen"));
  assert(!encoded.includes("cams_europe"));
  assert(!encoded.includes("sourceMetadata"));
});

function epochSeconds(isoInstant: string): number {
  return Date.parse(isoInstant) / 1000;
}

function responseFor(
  overrides: Record<string, Array<number | null>>,
  omitVariables: string[] = []
): OpenMeteoLocationResponse {
  const baseVariables = {
    alder_pollen: [1, 2, 3, 4],
    birch_pollen: [1, 2, 3, 4],
    grass_pollen: [1, 2, 3, 4],
    mugwort_pollen: [1, 2, 3, 4],
    olive_pollen: [1, 2, 3, 4],
    ragweed_pollen: [1, 2, 3, 4],
    ...overrides
  };

  const hourly: Record<string, unknown> = {
    time: ["2026-06-21T21:00:00Z", "2026-06-21T22:00:00Z", "2026-06-22T21:00:00Z", "2026-06-22T22:00:00Z"].map(
      epochSeconds
    )
  };

  for (const [variable, values] of Object.entries(baseVariables)) {
    if (!omitVariables.includes(variable)) {
      hourly[variable] = values;
    }
  }

  return {
    latitude: 59.437,
    longitude: 24.7536,
    utc_offset_seconds: 10800,
    timezone: "Europe/Tallinn",
    hourly,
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
