import assert from "node:assert/strict";
import test from "node:test";

test("importOieForecasts is a v2 schedule of every 24 hours in europe-north1", async () => {
  const { importOieForecasts } = await import("../src/index.ts");
  const endpoint = (importOieForecasts as unknown as { __endpoint?: Record<string, unknown> }).__endpoint;
  assert.ok(endpoint, "firebase-functions no longer exposes __endpoint");

  assert.equal(typeof importOieForecasts, "function");
  assert.equal(endpoint.platform, "gcfv2");
  assert.deepEqual(endpoint.region, ["europe-north1"]);
  const trigger = endpoint.scheduleTrigger as { schedule: string; timeZone: string };
  assert.equal(trigger.schedule, "every 24 hours");
  assert.equal(trigger.timeZone, "Europe/Tallinn");
});
