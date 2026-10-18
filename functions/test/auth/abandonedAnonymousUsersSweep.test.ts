import assert from "node:assert/strict";
import test from "node:test";
import {
  sweepAbandonedAnonymousUsers,
  type SweepAuth,
  type SweepAuthUser,
  type SweepProfiles
} from "../../src/auth/abandonedAnonymousUsersSweep.ts";

const NOW = Date.parse("2026-10-17T12:00:00Z");
const OLD = "Mon, 01 Sep 2026 00:00:00 GMT";
const RECENT = "Sat, 10 Oct 2026 00:00:00 GMT";

function user(uid: string, opts: Partial<{ created: string; signedIn: string | null; refreshed: string | null; provider: boolean }> = {}): SweepAuthUser {
  return {
    uid,
    providerData: opts.provider ? [{ providerId: "google.com" }] : [],
    metadata: { creationTime: opts.created ?? OLD, lastSignInTime: "signedIn" in opts ? opts.signedIn : OLD, lastRefreshTime: opts.refreshed ?? null }
  };
}

function fake(pages: SweepAuthUser[][], docs: string[] = [], withCollections: string[] = [], failing: string[] = []) {
  const deleteCalls: string[][] = [];
  const logs: string[] = [];
  const auth: SweepAuth = {
    listUsers: async (_max, token) => {
      const index = token ? Number(token) : 0;
      if (failing.includes(`page${index}`)) throw new Error(`page ${index}`);
      return { users: pages[index] ?? [], pageToken: index + 1 < pages.length ? String(index + 1) : undefined };
    },
    deleteUsers: async (uids) => {
      deleteCalls.push(uids);
      const errors = uids.flatMap((uid, index) => (failing.includes(`delete:${uid}`) ? [{ index, error: new Error(uid) }] : []));
      return { successCount: uids.length - errors.length, failureCount: errors.length, errors };
    }
  };
  const firestore: SweepProfiles = {
    doc: (path) => ({
      get: async () => {
        if (failing.includes(path)) throw new Error(`get ${path}`);
        return { exists: docs.includes(path) };
      },
      listCollections: async () => (withCollections.includes(path) ? [{ id: "x" }] : [])
    })
  };
  const logger = { info: (m: string) => logs.push(m), warn: (m: string) => logs.push(`warn: ${m}`) };
  return { auth, firestore, deleteCalls, logs, logger };
}

test("deletes only old, inactive anonymous users without any data", async () => {
  const f = fake(
    [
      [user("gone"), user("profiled"), user("new", { created: RECENT, signedIn: RECENT }), user("google", { provider: true })],
      [user("active", { refreshed: RECENT }), user("signedIn", { signedIn: RECENT }), user("withData"), user("withMarks"), user("never", { signedIn: null })]
    ],
    ["users/profiled/profile/data"],
    ["users/withData", "marks/withMarks"]
  );

  const result = await sweepAbandonedAnonymousUsers(f.auth, f.firestore, NOW, f.logger);

  assert.deepEqual(f.deleteCalls, [["gone", "never"]]);
  assert.deepEqual(result, { examined: 9, deleted: 2, failed: 0 });
  assert.deepEqual(f.logs, ["Abandoned anonymous users swept: 2 deleted, 0 failed (9 examined)"]);
});

test("a failed read keeps that user, a failed delete is counted, and the run ends with the summary", async () => {
  const f = fake([[user("unreadable"), user("refused"), user("gone")]], [], [], ["users/unreadable/profile/data", "delete:refused"]);

  const result = await sweepAbandonedAnonymousUsers(f.auth, f.firestore, NOW, f.logger);

  assert.deepEqual(f.deleteCalls, [["refused", "gone"]]);
  assert.deepEqual(result, { examined: 3, deleted: 1, failed: 2 });
  assert.equal(f.logs.filter((m) => m.startsWith("warn:")).length, 3);
  assert.equal(f.logs.at(-1), "warn: Abandoned anonymous users swept: 1 deleted, 2 failed (3 examined)");
});

test("an unreadable creation, sign-in or refresh time, or no creation time, keeps that user", async () => {
  const f = fake([[
    user("badCreated", { created: "not-a-date" }),
    user("noCreated", { created: "" }),
    user("badSignedIn", { signedIn: "not-a-date" }),
    user("badRefreshed", { refreshed: "not-a-date" }),
    user("gone")
  ]]);

  const result = await sweepAbandonedAnonymousUsers(f.auth, f.firestore, NOW, f.logger);

  assert.deepEqual(f.deleteCalls, [["gone"]]);
  assert.deepEqual(result, { examined: 5, deleted: 1, failed: 0 });
});

test("a failed page listing still sweeps the users found before it", async () => {
  const f = fake([[user("gone")], [user("unseen")]], [], [], ["page1"]);

  const result = await sweepAbandonedAnonymousUsers(f.auth, f.firestore, NOW, f.logger);

  assert.deepEqual(f.deleteCalls, [["gone"]]);
  assert.deepEqual(result, { examined: 1, deleted: 1, failed: 1 });
  assert.equal(f.logs[0], "warn: Listing the Auth users failed");
});

test("more than 1000 abandoned users are deleted in calls of at most 1000", async () => {
  const f = fake([Array.from({ length: 1000 }, (_, i) => user(`a${i}`)), Array.from({ length: 5 }, (_, i) => user(`b${i}`))]);

  const result = await sweepAbandonedAnonymousUsers(f.auth, f.firestore, NOW, f.logger);

  assert.deepEqual(f.deleteCalls.map((c) => c.length), [1000, 5]);
  assert.deepEqual(result, { examined: 1005, deleted: 1005, failed: 0 });
});

test("nothing to sweep deletes nothing", async () => {
  const f = fake([[]]);

  assert.deepEqual(await sweepAbandonedAnonymousUsers(f.auth, f.firestore, NOW, f.logger), { examined: 0, deleted: 0, failed: 0 });
  assert.deepEqual(f.deleteCalls, []);
});
