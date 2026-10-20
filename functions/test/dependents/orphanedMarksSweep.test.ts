import assert from "node:assert/strict";
import test from "node:test";
import { sweepOrphanedDependentMarks, type SweepFirestore } from "../../src/dependents/orphanedMarksSweep.ts";

function fakeFirestore(listed: Record<string, string[]>, existing: string[], failing: string[] = []) {
  const deleted: string[] = [];
  const logs: string[] = [];
  const firestore: SweepFirestore = {
    collection: (path) => ({
      listDocuments: async () => {
        if (failing.includes(path)) throw new Error(`list ${path}`);
        return (listed[path] ?? []).map((id) => ({ id, path: `${path}/${id}` }));
      }
    }),
    doc: (path) => ({
      get: async () => {
        if (failing.includes(path)) throw new Error(`get ${path}`);
        return { exists: existing.includes(path) };
      }
    }),
    recursiveDelete: async (ref) => {
      if (failing.includes(ref.path)) throw new Error(`delete ${ref.path}`);
      deleted.push(ref.path);
    }
  };
  const logger = { info: (m: string) => logs.push(m), warn: (m: string) => logs.push(`warn: ${m}`) };
  return { firestore, deleted, logs, logger };
}

test("deletes the marks of dependents whose doc is gone and keeps the others", async () => {
  const fake = fakeFirestore(
    {
      marks: ["p1", "p2"],
      "marks/p1/dependents": ["alive", "gone"],
      "marks/p2/dependents": ["flagged"]
    },
    ["users/p1/dependents/alive", "users/p2/dependents/flagged"]
  );

  const result = await sweepOrphanedDependentMarks(fake.firestore, fake.logger);

  assert.deepEqual(fake.deleted, ["marks/p1/dependents/gone"]);
  assert.deepEqual(result, { deleted: 1, failed: 0 });
  assert.deepEqual(fake.logs, ["Orphaned dependent marks swept: 1 deleted, 0 failed"]);
});

test("a failure for one user or dependent is logged and the sweep goes on", async () => {
  const fake = fakeFirestore(
    {
      marks: ["p1", "p2", "p3"],
      "marks/p2/dependents": ["broken", "gone"],
      "marks/p3/dependents": ["unreadable", "gone"]
    },
    [],
    ["marks/p1/dependents", "marks/p2/dependents/broken", "users/p3/dependents/unreadable"]
  );

  const result = await sweepOrphanedDependentMarks(fake.firestore, fake.logger);

  assert.deepEqual(fake.deleted, ["marks/p2/dependents/gone", "marks/p3/dependents/gone"]);
  assert.deepEqual(result, { deleted: 2, failed: 3 });
  assert.equal(fake.logs.filter((m) => m.startsWith("warn:")).length, 4);
  assert.equal(fake.logs.at(-1), "warn: Orphaned dependent marks swept: 2 deleted, 3 failed");
});

test("a failed listing of the owners is logged, no owners are swept and the run still ends with the summary", async () => {
  const fake = fakeFirestore({}, [], ["marks"]);

  assert.deepEqual(await sweepOrphanedDependentMarks(fake.firestore, fake.logger), { deleted: 0, failed: 1 });
  assert.deepEqual(fake.logs, [
    "warn: Listing the marks owners failed",
    "warn: Orphaned dependent marks swept: 0 deleted, 1 failed"
  ]);
});

test("nothing to sweep deletes nothing", async () => {
  const fake = fakeFirestore({}, []);

  assert.deepEqual(await sweepOrphanedDependentMarks(fake.firestore, fake.logger), { deleted: 0, failed: 0 });
  assert.deepEqual(fake.deleted, []);
  assert.deepEqual(fake.logs, ["Orphaned dependent marks swept: 0 deleted, 0 failed"]);
});
