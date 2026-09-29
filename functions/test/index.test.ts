import assert from "node:assert/strict";
import test from "node:test";

test("importOieForecasts runs every day at 05:00 Tallinn time in europe-north1", async () => {
  const { importOieForecasts } = await import("../src/index.ts");
  const endpoint = (importOieForecasts as unknown as { __endpoint?: Record<string, unknown> }).__endpoint;
  assert.ok(endpoint, "firebase-functions no longer exposes __endpoint");

  assert.equal(typeof importOieForecasts, "function");
  assert.equal(endpoint.platform, "gcfv2");
  assert.deepEqual(endpoint.region, ["europe-north1"]);
  const trigger = endpoint.scheduleTrigger as { schedule: string; timeZone: string };
  assert.equal(trigger.schedule, "every day 05:00");
  assert.equal(trigger.timeZone, "Europe/Tallinn");
});

test("sweepOrphanedDependentMarksWeekly runs every Monday at 04:00 Tallinn time in europe-north1", async () => {
  const { sweepOrphanedDependentMarksWeekly } = await import("../src/index.ts");
  const endpoint = (sweepOrphanedDependentMarksWeekly as unknown as { __endpoint?: Record<string, unknown> }).__endpoint;
  assert.ok(endpoint, "firebase-functions no longer exposes __endpoint");

  assert.deepEqual(endpoint.region, ["europe-north1"]);
  const trigger = endpoint.scheduleTrigger as { schedule: string; timeZone: string };
  assert.equal(trigger.schedule, "every monday 04:00");
  assert.equal(trigger.timeZone, "Europe/Tallinn");
  assert.equal(endpoint.timeoutSeconds, 540);
});
