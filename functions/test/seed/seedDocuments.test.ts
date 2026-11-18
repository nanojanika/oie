import assert from "node:assert/strict";
import test from "node:test";
import {
  SEED_CHILD_UID,
  SEED_DEPENDENT_ID,
  SEED_PAIRING_CODE,
  SEED_SEASON_DAYS,
  dayBefore,
  seedDocuments,
  seedRoots
} from "../../src/seed/seedDocuments.ts";

const times = { timestamp: (millis: number) => ({ millis }), serverTime: () => "server-time" };
const today = "2026-11-17";

const allowedFields: Record<string, string[]> = {
  symptomMarks: ["date", "notes", "stationId", "createdAt", "updatedAt", "authorUid"],
  quickMarks: ["date", "icon", "timeSlot", "hour", "stationId", "createdAt", "updatedAt"],
  diaryEntries: ["date", "timeSlot", "hour", "overallSeverity", "notes", "symptoms", "allergens", "stationId", "createdAt", "updatedAt", "authorUid"],
  medicationEntries: [
    "medicationId", "startDate", "endDate", "status", "notes", "reminderEnabled", "reminderIntervalDays", "reminderTime", "targetUid",
    "reminderType", "reminderWeekdays", "statusBase", "createdAt", "updatedAt", "authorUid"
  ],
  medicationRecords: ["name", "dosage", "category", "icon", "isCustom", "targetUid", "createdAt", "updatedAt"],
  medicationTakenLogs: ["medicationEntryId", "date", "takenAt", "takenByUid", "updatedAt"]
};

test("the seed is the same on every run of a day, so a rerun overwrites and adds nothing", () => {
  assert.deepEqual(seedDocuments({ today }, times), seedDocuments({ today }, times));
  const paths = seedDocuments({ today, parentUid: "parent-1" }, times).map((document) => document.path);
  assert.equal(new Set(paths).size, paths.length);
});

test("without a parent the seed stays inside the child's own documents and its pairing code", () => {
  const paths = seedDocuments({ today }, times).map((document) => document.path);
  assert.ok(paths.every((path) => path.startsWith(`users/${SEED_CHILD_UID}/`) || path.startsWith(`marks/${SEED_CHILD_UID}/`) || path === `pairingCodes/${SEED_PAIRING_CODE}`));
  assert.ok(paths.includes(`users/${SEED_CHILD_UID}/profile/data`));
});

test("the pairing code is one the app can type and the rules accept", () => {
  assert.match(SEED_PAIRING_CODE, /^[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{8}$/);
  const code = seedDocuments({ today }, times).find((document) => document.path === `pairingCodes/${SEED_PAIRING_CODE}`);
  assert.deepEqual(code?.data, { uid: SEED_CHILD_UID, nickname: "Jüri", avatar: "🐻", createdAt: "server-time" });
});

test("every mark has a numeric id, a date inside the season and only fields the rules allow a parent to write", () => {
  const first = dayBefore(today, SEED_SEASON_DAYS - 1);
  const marks = seedDocuments({ today, parentUid: "parent-1" }, times).filter((document) => document.path.startsWith("marks/"));
  assert.ok(marks.length > SEED_SEASON_DAYS);
  for (const mark of marks) {
    const [collection, id] = mark.path.split("/").slice(-2);
    assert.match(id, /^\d+$/, mark.path);
    assert.deepEqual(Object.keys(mark.data).filter((key) => !allowedFields[collection].includes(key)), [], mark.path);
    const date = (mark.data.date ?? mark.data.startDate) as string | undefined;
    if (date !== undefined) assert.ok(date >= first && date <= today, `${mark.path}: ${date}`);
  }
});

test("each record names its own account as the author, as the rules require", () => {
  const documents = seedDocuments({ today, parentUid: "parent-1" }, times);
  for (const document of documents) {
    const owner = document.path.split("/")[1];
    const author = document.data.authorUid ?? document.data.takenByUid;
    if (author !== undefined) assert.equal(author, owner, document.path);
  }
});

test("a named parent gets the link in both directions, a managed member and that member's marks", () => {
  const documents = seedDocuments({ today, parentUid: "parent-1", parentCard: { nickname: "Mari", avatar: "🦊" } }, times);
  const byPath = new Map(documents.map((document) => [document.path, document.data]));
  assert.deepEqual(byPath.get(`users/parent-1/linkedChildren/${SEED_CHILD_UID}`), { nickname: "Jüri", avatar: "🐻" });
  assert.deepEqual(byPath.get(`users/${SEED_CHILD_UID}/linkedParents/parent-1`), { nickname: "Mari", avatar: "🦊", pairingCode: SEED_PAIRING_CODE });
  assert.deepEqual(byPath.get(`users/parent-1/dependents/${SEED_DEPENDENT_ID}`), { nickname: "Vanaisa", avatar: "👴" });
  assert.ok(documents.some((document) => document.path.startsWith(`marks/parent-1/dependents/${SEED_DEPENDENT_ID}/symptomMarks/`)));
});

test("removal names only seed paths and never the parent's own account", () => {
  const roots = seedRoots("parent-1");
  const all = [...roots.recursive, ...roots.documents];
  assert.ok(all.every((path) => path.includes("seed-") || path === `pairingCodes/${SEED_PAIRING_CODE}`));
  assert.ok(!roots.recursive.includes("users/parent-1") && !roots.recursive.includes("marks/parent-1"));
});
