import assert from "node:assert/strict";
import test from "node:test";
import type { ForecastImportWriter, OieForecastSnapshotDocument } from "../../src/oieForecast/forecastTypes.ts";
import { runOieForecastImport } from "../../src/oieForecast/importer.ts";

test("runOieForecastImport fetches Open-Meteo and writes latest Firestore cache documents", async () => {
  const calls: Array<{ locationId: string; snapshot: OieForecastSnapshotDocument }> = [];
  const writer: ForecastImportWriter = {
    async writeLatestSnapshot(locationId, snapshot) {
      calls.push({ locationId, snapshot });
    }
  };

  const fetchImpl = async (url: string | URL | Request) => {
    const requestUrl = new URL(String(url));
    assert.equal(requestUrl.searchParams.get("domains"), "cams_europe");
    assert.equal(requestUrl.searchParams.get("timezone"), "Europe/Tallinn");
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

  const count = await runOieForecastImport({
    fetchImpl,
    writer,
    now: () => new Date("2026-06-22T09:00:00.000Z")
  });

  assert.equal(count, 5);
  assert.deepEqual(calls.map((call) => call.locationId), ["tallinn", "tartu", "parnu", "johvi", "kuressaare"]);
  assert.equal(calls[0].snapshot.sourceId, "open_meteo_cams_oie");
  assert.equal(calls[0].snapshot.location.coordinatePrecision, "city_centroid");
  assert.equal(calls[0].snapshot.days[0].species.find((species) => species.speciesKey === "BIRCH")?.value, 2);
});

test("runOieForecastImport fails on non-2xx response without writing cache", async () => {
  const writer: ForecastImportWriter = {
    async writeLatestSnapshot() {
      throw new Error("writer should not be called");
    }
  };

  const fetchImpl = async () => ({ ok: false, status: 503 } as Response);

  await assert.rejects(
    () => runOieForecastImport({ fetchImpl, writer }),
    /open_meteo_non_2xx_response_503/
  );
});

test("runOieForecastImport fails on malformed JSON without writing cache", async () => {
  const writer: ForecastImportWriter = {
    async writeLatestSnapshot() {
      throw new Error("writer should not be called");
    }
  };

  const fetchImpl = async () => ({
    ok: true,
    status: 200,
    async json() {
      throw new Error("bad json");
    }
  } as Response);

  await assert.rejects(
    () => runOieForecastImport({ fetchImpl, writer }),
    /open_meteo_malformed_json/
  );
});

test("runOieForecastImport fails on partial location response without writing cache", async () => {
  const writer: ForecastImportWriter = {
    async writeLatestSnapshot() {
      throw new Error("writer should not be called");
    }
  };

  const fetchImpl = async () => ({
    ok: true,
    status: 200,
    async json() {
      return [responseFor(1), responseFor(2), responseFor(3)];
    }
  } as Response);

  await assert.rejects(
    () => runOieForecastImport({ fetchImpl, writer }),
    /partial_location_failure/
  );
});

function responseFor(seed: number) {
  const values = [seed, seed + 1];
  return {
    hourly: {
      time: ["2026-06-22T00:00", "2026-06-22T01:00"],
      alder_oie: values,
      birch_oie: values,
      grass_oie: values,
      mugwort_oie: values,
      olive_oie: values,
      ragweed_oie: values
    },
    hourly_units: {
      alder_oie: "Grains/m³",
      birch_oie: "Grains/m³",
      grass_oie: "Grains/m³",
      mugwort_oie: "Grains/m³",
      olive_oie: "Grains/m³",
      ragweed_oie: "Grains/m³"
    }
  };
}
