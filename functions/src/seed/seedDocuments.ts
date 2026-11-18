export const SEED_CHILD_UID = "seed-child-juri";
export const SEED_DEPENDENT_ID = "seed-dependent-vanaisa";
export const SEED_PAIRING_CODE = "SEEDJUR2";
export const SEED_SEASON_DAYS = 60;

const CHILD = { nickname: "Jüri", avatar: "🐻" };
const DEPENDENT = { nickname: "Vanaisa", avatar: "👴" };
const TALLINN_STATION = 23;
const FIRST_ID = 900_000;
const MEDICATION_ID = FIRST_ID + 1;
const COURSE_ID = FIRST_ID + 2;
const COURSE_START_DAYS_AGO = 20;
const COURSE_END_DAYS_AHEAD = 10;
const NOON_MILLIS = 12 * 60 * 60 * 1000;
const DAY_MILLIS = 24 * 60 * 60 * 1000;

export type SeedTimes = {
  timestamp: (millis: number) => unknown;
  serverTime: () => unknown;
};

export type SeedDocument = { path: string; data: Record<string, unknown> };

export type SeedOptions = { today: string; parentUid?: string; parentCard?: { nickname?: string; avatar: string } };

export function dayBefore(today: string, daysAgo: number): string {
  return new Date(Date.parse(`${today}T00:00:00Z`) - daysAgo * DAY_MILLIS).toISOString().slice(0, 10);
}

function noonOf(date: string): number {
  return Date.parse(`${date}T00:00:00Z`) + NOON_MILLIS;
}

function isMarkedDay(daysAgo: number): boolean {
  return (daysAgo * 7) % 10 < 6;
}

function seasonMarks(root: string, authorUid: string, today: string, times: SeedTimes): SeedDocument[] {
  const documents: SeedDocument[] = [];
  for (let daysAgo = 0; daysAgo < SEED_SEASON_DAYS; daysAgo++) {
    const date = dayBefore(today, daysAgo);
    const at = noonOf(date);
    const id = FIRST_ID + 100 + daysAgo;
    if (isMarkedDay(daysAgo)) {
      documents.push({
        path: `${root}/symptomMarks/${id}`,
        data: {
          date,
          notes: daysAgo % 6 === 0 ? "Õhtul hullem" : "",
          stationId: TALLINN_STATION,
          createdAt: times.timestamp(at),
          updatedAt: at,
          authorUid
        }
      });
    }
    if (daysAgo % 3 === 0) {
      const severity = 1 + (daysAgo % 5);
      documents.push({
        path: `${root}/diaryEntries/${id}`,
        data: {
          date,
          timeSlot: daysAgo % 2 === 0 ? "MORNING" : "EVENING",
          hour: null,
          overallSeverity: severity,
          notes: "",
          stationId: TALLINN_STATION,
          createdAt: times.timestamp(at),
          symptoms: [
            { symptomId: 1, severity, nameEt: "Aevastamine", icon: "🤧", isCustom: false },
            { symptomId: 2, severity: Math.max(1, severity - 1), nameEt: "Nohu", icon: "🤒", isCustom: false }
          ],
          allergens: [],
          updatedAt: at,
          authorUid
        }
      });
    }
    if (daysAgo % 7 === 2) {
      documents.push({
        path: `${root}/quickMarks/${id}`,
        data: { date, timeSlot: "DAY", hour: 14, icon: "🌿", stationId: TALLINN_STATION, createdAt: times.timestamp(at), updatedAt: at }
      });
    }
  }
  return documents;
}

function course(root: string, authorUid: string, today: string, times: SeedTimes): SeedDocument[] {
  const startDate = dayBefore(today, COURSE_START_DAYS_AGO);
  const startedAt = noonOf(startDate);
  const documents: SeedDocument[] = [
    {
      path: `${root}/medicationRecords/${MEDICATION_ID}`,
      data: {
        name: "Tsetirisiin (Zyrtec)",
        dosage: "10 mg",
        category: "ANTIHISTAMINE",
        icon: "💊",
        isCustom: false,
        targetUid: null,
        createdAt: times.timestamp(startedAt),
        updatedAt: startedAt
      }
    },
    {
      path: `${root}/medicationEntries/${COURSE_ID}`,
      data: {
        medicationId: MEDICATION_ID,
        startDate,
        endDate: dayBefore(today, -COURSE_END_DAYS_AHEAD),
        status: "ACTIVE",
        notes: "1 tablett õhtul",
        createdAt: times.timestamp(startedAt),
        reminderEnabled: false,
        reminderIntervalDays: 1,
        reminderTime: "20:00",
        targetUid: null,
        reminderType: "DAYS",
        reminderWeekdays: "",
        updatedAt: startedAt,
        authorUid
      }
    }
  ];
  for (let daysAgo = 1; daysAgo <= COURSE_START_DAYS_AGO; daysAgo++) {
    if (daysAgo % 4 === 0) continue;
    const date = dayBefore(today, daysAgo);
    const at = noonOf(date);
    documents.push({
      path: `${root}/medicationTakenLogs/${FIRST_ID + 300 + daysAgo}`,
      data: { medicationEntryId: COURSE_ID, date, takenAt: times.timestamp(at), takenByUid: authorUid, updatedAt: at }
    });
  }
  return documents;
}

export function seedDocuments(options: SeedOptions, times: SeedTimes): SeedDocument[] {
  const childMarks = `marks/${SEED_CHILD_UID}`;
  const documents: SeedDocument[] = [
    { path: `users/${SEED_CHILD_UID}/profile/data`, data: { ...CHILD, role: "child", pairingCode: SEED_PAIRING_CODE } },
    { path: `pairingCodes/${SEED_PAIRING_CODE}`, data: { uid: SEED_CHILD_UID, ...CHILD, createdAt: times.serverTime() } },
    ...seasonMarks(childMarks, SEED_CHILD_UID, options.today, times),
    ...course(childMarks, SEED_CHILD_UID, options.today, times)
  ];
  const parentUid = options.parentUid;
  if (parentUid === undefined) return documents;

  const parentCard = options.parentCard ?? { avatar: "🦊" };
  const dependentMarks = `marks/${parentUid}/dependents/${SEED_DEPENDENT_ID}`;
  return [
    ...documents,
    { path: `users/${parentUid}/linkedChildren/${SEED_CHILD_UID}`, data: { ...CHILD } },
    { path: `users/${SEED_CHILD_UID}/linkedParents/${parentUid}`, data: { ...parentCard, pairingCode: SEED_PAIRING_CODE } },
    { path: `users/${parentUid}/dependents/${SEED_DEPENDENT_ID}`, data: { ...DEPENDENT } },
    ...seasonMarks(dependentMarks, parentUid, options.today, times).filter((document) => !document.path.includes("/quickMarks/"))
  ];
}

export function seedRoots(parentUid?: string): { recursive: string[]; documents: string[] } {
  const recursive = [`users/${SEED_CHILD_UID}`, `marks/${SEED_CHILD_UID}`];
  const documents = [`pairingCodes/${SEED_PAIRING_CODE}`];
  if (parentUid !== undefined) {
    recursive.push(`marks/${parentUid}/dependents/${SEED_DEPENDENT_ID}`);
    documents.push(`users/${parentUid}/linkedChildren/${SEED_CHILD_UID}`, `users/${parentUid}/dependents/${SEED_DEPENDENT_ID}`);
  }
  return { recursive, documents };
}
