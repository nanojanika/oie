import assert from "node:assert/strict";
import test from "node:test";
import {
  addHoursIso,
  dateAfterLocalDate,
  tallinnDateOfEpochSeconds,
  tallinnLocalTimestampToUtcIso
} from "../../src/oieForecast/time.ts";

test("Tallinn local time converts with the winter (UTC+2) and summer (UTC+3) offsets", () => {
  assert.equal(tallinnLocalTimestampToUtcIso("2026-01-15T12:00"), "2026-01-15T10:00:00.000Z");
  assert.equal(tallinnLocalTimestampToUtcIso("2026-07-15T12:00"), "2026-07-15T09:00:00.000Z");
  assert.equal(tallinnLocalTimestampToUtcIso("2026-01-15T12:00:30"), "2026-01-15T10:00:30.000Z");
});

test("spring-forward: a time inside the missing hour is shifted forward by the gap", () => {
  assert.equal(tallinnLocalTimestampToUtcIso("2026-03-29T02:59"), "2026-03-29T00:59:00.000Z");
  assert.equal(tallinnLocalTimestampToUtcIso("2026-03-29T04:00"), "2026-03-29T01:00:00.000Z");
  assert.equal(tallinnLocalTimestampToUtcIso("2026-03-29T03:00"), "2026-03-29T01:00:00.000Z");
  assert.equal(tallinnLocalTimestampToUtcIso("2026-03-29T03:30"), "2026-03-29T01:30:00.000Z");
  assert.equal(tallinnLocalTimestampToUtcIso("2026-03-29T03:59:59"), "2026-03-29T01:59:59.000Z");
});

test("fall-back: the repeated local hour resolves to its later (EET) occurrence", () => {
  assert.equal(tallinnLocalTimestampToUtcIso("2026-10-25T02:59"), "2026-10-24T23:59:00.000Z");
  assert.equal(tallinnLocalTimestampToUtcIso("2026-10-25T03:00"), "2026-10-25T01:00:00.000Z");
  assert.equal(tallinnLocalTimestampToUtcIso("2026-10-25T03:30"), "2026-10-25T01:30:00.000Z");
  assert.equal(tallinnLocalTimestampToUtcIso("2026-10-25T04:00"), "2026-10-25T02:00:00.000Z");
});

test("malformed local timestamps throw", () => {
  for (const value of ["2026-01-15 12:00", "2026-01-15", "", "2026-01-15T12:00Z", "2026-01-15T12"]) {
    assert.throws(() => tallinnLocalTimestampToUtcIso(value), /Invalid local timestamp/, value);
  }
});

test("out-of-range fields are rejected, not rolled over", () => {
  for (const value of [
    "2026-02-30T00:00",
    "2026-02-29T00:00",
    "2026-13-01T00:00",
    "2026-00-10T00:00",
    "2026-01-00T00:00",
    "2026-01-15T24:00",
    "2026-01-15T12:60",
    "2026-01-15T12:00:60",
    "0050-01-15T12:00",
    "1969-12-31T23:00"
  ]) {
    assert.throws(() => tallinnLocalTimestampToUtcIso(value), /Invalid local timestamp: .*out of range/, value);
  }
  assert.equal(tallinnLocalTimestampToUtcIso("2028-02-29T00:00"), "2028-02-28T22:00:00.000Z");
  assert.equal(tallinnLocalTimestampToUtcIso("2026-01-31T23:59:59"), "2026-01-31T21:59:59.000Z");
});

test("dateAfterLocalDate and addHoursIso reject garbage with a clear error", () => {
  for (const value of ["x", "", "2026-1-5", "2026-02-30", "2026-13-01", "2026-01-15T00:00"]) {
    assert.throws(() => dateAfterLocalDate(value), /^Error: Invalid local date: /, value);
  }
  assert.throws(() => addHoursIso("bad", 1), /^Error: Invalid ISO instant: bad$/);
  assert.throws(() => addHoursIso("2026-01-01T00:00:00.000Z", Number.NaN), /^Error: Invalid hour count: NaN$/);
});

test("tallinnDateOfEpochSeconds uses the real Tallinn offset on each side of a DST switch", () => {
  const seconds = (iso: string) => Date.parse(iso) / 1000;
  assert.equal(tallinnDateOfEpochSeconds(seconds("2026-03-27T21:59:59Z")), "2026-03-27");
  assert.equal(tallinnDateOfEpochSeconds(seconds("2026-03-27T22:00:00Z")), "2026-03-28");
  assert.equal(tallinnDateOfEpochSeconds(seconds("2026-03-29T20:59:59Z")), "2026-03-29");
  assert.equal(tallinnDateOfEpochSeconds(seconds("2026-03-29T21:00:00Z")), "2026-03-30");
  assert.equal(tallinnDateOfEpochSeconds(seconds("2026-10-24T20:59:59Z")), "2026-10-24");
  assert.equal(tallinnDateOfEpochSeconds(seconds("2026-10-24T21:00:00Z")), "2026-10-25");
  assert.equal(tallinnDateOfEpochSeconds(seconds("2026-10-25T21:59:59Z")), "2026-10-25");
  assert.equal(tallinnDateOfEpochSeconds(seconds("2026-10-25T22:00:00Z")), "2026-10-26");
  assert.throws(() => tallinnDateOfEpochSeconds(Number.NaN), /Invalid epoch seconds/);
  assert.throws(() => tallinnDateOfEpochSeconds(1e13), /Invalid epoch seconds/);
});

test("dateAfterLocalDate rolls over months, years and leap days", () => {
  assert.equal(dateAfterLocalDate("2026-12-31"), "2027-01-01");
  assert.equal(dateAfterLocalDate("2028-02-28"), "2028-02-29");
  assert.equal(dateAfterLocalDate("2026-02-28"), "2026-03-01");
  assert.equal(dateAfterLocalDate("2026-03-28"), "2026-03-29");
});

test("addHoursIso adds and subtracts whole hours on the UTC instant", () => {
  assert.equal(addHoursIso("2026-01-01T00:00:00.000Z", 30), "2026-01-02T06:00:00.000Z");
  assert.equal(addHoursIso("2026-01-01T00:00:00.000Z", -1), "2025-12-31T23:00:00.000Z");
  assert.equal(addHoursIso("2026-03-28T23:00:00.000Z", 24), "2026-03-29T23:00:00.000Z");
});
