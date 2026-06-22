export const TALLINN_TIMEZONE = "Europe/Tallinn";

export function addHoursIso(isoInstant: string, hours: number): string {
  return new Date(Date.parse(isoInstant) + hours * 60 * 60 * 1000).toISOString();
}

export function dateAfterLocalDate(date: string): string {
  const [year, month, day] = date.split("-").map(Number);
  const next = new Date(Date.UTC(year, month - 1, day + 1, 0, 0, 0));
  return next.toISOString().slice(0, 10);
}

export function tallinnLocalTimestampToUtcIso(localTimestamp: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2}))?$/.exec(localTimestamp);
  if (!match) {
    throw new Error(`Invalid local timestamp: ${localTimestamp}`);
  }

  const [, year, month, day, hour, minute, second = "00"] = match;
  const localAsUtc = Date.UTC(
    Number(year),
    Number(month) - 1,
    Number(day),
    Number(hour),
    Number(minute),
    Number(second)
  );

  let utc = localAsUtc;
  for (let i = 0; i < 3; i += 1) {
    utc = localAsUtc - getTimeZoneOffsetMillis(utc, TALLINN_TIMEZONE);
  }

  return new Date(utc).toISOString();
}

function getTimeZoneOffsetMillis(utcMillis: number, timeZone: string): number {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone,
    hourCycle: "h23",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit"
  }).formatToParts(new Date(utcMillis));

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
