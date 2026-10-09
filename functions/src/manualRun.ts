import { initializeApp, cert } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { FirestoreForecastWriter } from "./oieForecast/firestoreWriter.ts";
import { runOieForecastImport } from "./oieForecast/importer.ts";
import { readFile } from "fs/promises";
import { fileURLToPath } from "url";
import { dirname, join } from "path";

const __filename = fileURLToPath(import.meta.url);
const __dirname = dirname(__filename);

async function manualRun() {
  try {
    const keyPath = join(__dirname, "..", "service-account.json");
    const serviceAccount = JSON.parse(await readFile(keyPath, "utf8"));

    initializeApp({
      credential: cert(serviceAccount)
    });

    console.log("🚀 Starting manual Open-Meteo/CAMS forecast import to production Firestore...");

    const result = await runOieForecastImport({
      fetchImpl: fetch,
      writer: new FirestoreForecastWriter(getFirestore())
    });

    console.log("✅ Import finished!");
    console.log(JSON.stringify(result, null, 2));
  } catch (error: any) {
    if (error.code === "ENOENT") {
      console.error("❌ Error: 'service-account.json' not found in the 'functions/' folder.");
      console.error("Please download your service account key from the Firebase Console and save it as 'functions/service-account.json'.");
    } else {
      console.error("❌ Import failed:", error);
    }
    process.exitCode = 1;
  }
}

manualRun();
