export const TALLINN_TIMEZONE = "Europe/Tallinn";

const HOUR_MS = 60 * 60 * 1000;
const DAY_MS = 24 * HOUR_MS;

export function addHoursIso(isoInstant: string, hours: number): string {
  const millis = Date.parse(isoInstant);
  if (Number.isNaN(millis)) {
    throw new Error(`Invalid ISO instant: ${isoInstant}`);
  }
  if (!Number.isFinite(hours)) {
    throw new Error(`Invalid hour count: ${hours}`);
  }
  return new Date(millis + hours * HOUR_MS).toISOString();
}

export function dateAfterLocalDate(date: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date);
  if (!match || !isValidDate(Number(match[1]), Number(match[2]), Number(match[3]))) {
    throw new Error(`Invalid local date: ${date}`);
  }
  const [, year, month, day] = match;
  const next = new Date(Date.UTC(Number(year), Number(month) - 1, Number(day) + 1, 0, 0, 0));
  return next.toISOString().slice(0, 10);
}

export function tallinnDateOfEpochSeconds(epochSeconds: number): string {
  const utcMillis = epochSeconds * 1000;
  if (!Number.isFinite(utcMillis) || Number.isNaN(new Date(utcMillis).getTime())) {
    throw new Error(`Invalid epoch seconds: ${epochSeconds}`);
  }
  return new Date(utcMillis + getTimeZoneOffsetMillis(utcMillis)).toISOString().slice(0, 10);
}

export function tallinnLocalTimestampToUtcIso(localTimestamp: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2}))?$/.exec(localTimestamp);
  if (!match) {
    throw new Error(`Invalid local timestamp: ${localTimestamp}`);
  }

  const [year, month, day, hour, minute, second] = match.slice(1).map((value) => Number(value ?? "0"));
  if (!isValidDate(year, month, day) || hour > 23 || minute > 59 || second > 59) {
    throw new Error(`Invalid local timestamp: ${localTimestamp} (field out of range)`);
  }

  const localAsUtc = Date.UTC(year, month - 1, day, hour, minute, second);
  const offsetBefore = getTimeZoneOffsetMillis(localAsUtc - DAY_MS);
  const offsetAfter = getTimeZoneOffsetMillis(localAsUtc + DAY_MS);

  const fixedPoints = Array.from(new Set([offsetBefore, offsetAfter]))
    .map((offset) => localAsUtc - offset)
    .filter((utc) => localAsUtc - getTimeZoneOffsetMillis(utc) === utc);

  const utc = fixedPoints.length > 0 ? Math.max(...fixedPoints) : localAsUtc - offsetBefore;
  return new Date(utc).toISOString();
}

function isValidDate(year: number, month: number, day: number): boolean {
  if (year < 1970 || month < 1 || month > 12 || day < 1) return false;
  const daysInMonth = new Date(Date.UTC(year, month, 0)).getUTCDate();
  return day <= daysInMonth;
}

const TALLINN_PARTS_FORMAT = new Intl.DateTimeFormat("en-US", {
  timeZone: TALLINN_TIMEZONE,
  hourCycle: "h23",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
  hour: "2-digit",
  minute: "2-digit",
  second: "2-digit"
});

function getTimeZoneOffsetMillis(utcMillis: number): number {
  const parts = TALLINN_PARTS_FORMAT.formatToParts(new Date(utcMillis));

  const part = (type: string): number => {
    const value = parts.find((item) => item.type === type)?.value;
    if (value == null) {
      throw new Error(`Missing ${type} in timezone formatter output`);
    }
    return Number(value);
  };

  const localAsUtc = Date.UTC(
    part("year"),
    part("month") - 1,
    part("day"),
    part("hour"),
    part("minute"),
    part("second")
  );

  return localAsUtc - utcMillis;
}
