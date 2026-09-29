import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { onSchedule } from "firebase-functions/v2/scheduler";
import { sweepOrphanedDependentMarks } from "./dependents/orphanedMarksSweep.ts";
import { FirestoreForecastWriter } from "./oieForecast/firestoreWriter.ts";
import { runOieForecastImport } from "./oieForecast/importer.ts";

initializeApp();

export const importOieForecasts = onSchedule(
  {
    schedule: "every day 05:00",
    region: "europe-north1",
    timeZone: "Europe/Tallinn"
  },
  async () => {
    await runOieForecastImport({
      fetchImpl: fetch,
      writer: new FirestoreForecastWriter(getFirestore())
    });
  }
);

export const sweepOrphanedDependentMarksWeekly = onSchedule(
  {
    schedule: "every monday 04:00",
    region: "europe-north1",
    timeZone: "Europe/Tallinn",
    timeoutSeconds: 540
  },
  async () => {
    await sweepOrphanedDependentMarks(getFirestore());
  }
);
