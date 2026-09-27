import assert from "node:assert/strict";
import test from "node:test";
import type { Firestore } from "firebase-admin/firestore";
import { FirestoreForecastWriter } from "../../src/oieForecast/firestoreWriter.ts";
import type { OieForecastSnapshotDocument } from "../../src/oieForecast/forecastTypes.ts";

interface Call {
  op: "get" | "set";
  path: string;
  data?: unknown;
  options?: unknown;
}

function fakeFirestore(stored: Record<string, unknown> = {}) {
  const calls: Call[] = [];
  const firestore = {
    collection: (collection: string) => ({
      doc: (id: string) => {
        const path = `${collection}/${id}`;
        return {
          get: async () => {
            calls.push({ op: "get", path });
            return { exists: path in stored, data: () => stored[path] };
          },
          set: async (data: unknown, options?: { merge?: boolean }) => {
            calls.push({ op: "set", path, data, options });
            stored[path] = options?.merge ? { ...(stored[path] as object), ...(data as object) } : data;
          }
        };
      }
    })
  };
  return { firestore: firestore as unknown as Firestore, calls, stored };
}

const snapshot = { schemaVersion: 1, locationId: "tartu" } as unknown as OieForecastSnapshotDocument;

test("readLatestSnapshot returns null when the location has no snapshot", async () => {
  const { firestore, calls } = fakeFirestore();

  assert.equal(await new FirestoreForecastWriter(firestore).readLatestSnapshot("tallinn"), null);
  assert.deepEqual(calls, [{ op: "get", path: "oieForecasts/tallinn" }]);
});

test("readLatestSnapshot returns the stored snapshot of that location", async () => {
  const { firestore, calls } = fakeFirestore({ "oieForecasts/tartu": snapshot });

  assert.deepEqual(await new FirestoreForecastWriter(firestore).readLatestSnapshot("tartu"), snapshot);
  assert.deepEqual(calls, [{ op: "get", path: "oieForecasts/tartu" }]);
});

test("writeLatestSnapshot replaces the location's document without merging", async () => {
  const { firestore, calls, stored } = fakeFirestore({ "oieForecasts/tartu": { stale: true } });

  await new FirestoreForecastWriter(firestore).writeLatestSnapshot("tartu", snapshot);

  assert.deepEqual(calls, [{ op: "set", path: "oieForecasts/tartu", data: snapshot, options: { merge: false } }]);
  assert.deepEqual(stored["oieForecasts/tartu"], snapshot);
  assert.equal("stale" in (stored["oieForecasts/tartu"] as object), false);
});
