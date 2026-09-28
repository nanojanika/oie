import assert from "node:assert/strict";
import test from "node:test";
import {
  MVP_FORECAST_LOCATIONS,
  OPEN_METEO_HOURLY_VARIABLES,
  buildOpenMeteoForecastUrl
} from "../../src/oieForecast/sourceConfig.ts";

test("buildOpenMeteoForecastUrl includes fixed MVP coordinates and CAMS pollen variables", () => {
  const url = new URL(buildOpenMeteoForecastUrl());

  assert.equal(url.origin + url.pathname, "https://air-quality-api.open-meteo.com/v1/air-quality");
  assert.equal(
    url.searchParams.get("latitude"),
    MVP_FORECAST_LOCATIONS.map((location) => location.latitude.toFixed(4)).join(",")
  );
  assert.equal(
    url.searchParams.get("longitude"),
    MVP_FORECAST_LOCATIONS.map((location) => location.longitude.toFixed(4)).join(",")
  );
  assert.equal(url.searchParams.get("hourly"), OPEN_METEO_HOURLY_VARIABLES.join(","));
  assert.equal(url.searchParams.get("domains"), "cams_europe");
  assert.equal(url.searchParams.get("timezone"), "Europe/Tallinn");
  assert.equal(url.searchParams.get("timeformat"), "unixtime");
  assert.equal(url.searchParams.get("forecast_days"), "4");
  assert.equal(url.searchParams.get("past_days"), "14");
});
