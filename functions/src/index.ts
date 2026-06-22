import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { onSchedule } from "firebase-functions/v2/scheduler";
import { FirestoreForecastWriter } from "./oieForecast/firestoreWriter.ts";
import { runOieForecastImport } from "./oieForecast/importer.ts";

initializeApp();

export const importOieForecasts = onSchedule(
  {
    schedule: "every 24 hours",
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
