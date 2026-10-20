import { initializeApp, cert } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { sweepOrphanedDependentMarks, type SweepFirestore } from "./dependents/orphanedMarksSweep.ts";
import { sweepAbandonedAnonymousUsers, type SweepAuth } from "./auth/abandonedAnonymousUsersSweep.ts";
import { readFile } from "fs/promises";
import { fileURLToPath } from "url";
import { dirname, join } from "path";

const __filename = fileURLToPath(import.meta.url);
const __dirname = dirname(__filename);

async function manualSweep() {
  const apply = process.argv.includes("--apply");
  try {
    const keyPath = join(__dirname, "..", "service-account.json");
    const serviceAccount = JSON.parse(await readFile(keyPath, "utf8"));

    initializeApp({
      credential: cert(serviceAccount)
    });

    const firestore = getFirestore();
    const target: SweepFirestore = apply
      ? firestore
      : {
          collection: (path) => firestore.collection(path),
          doc: (path) => firestore.doc(path),
          recursiveDelete: async (ref) => {
            console.log(`Would delete: ${ref.path}`);
          }
        };

    console.log(
      apply
        ? "🧹 Deleting orphaned dependent marks in production Firestore..."
        : "🔎 Dry run: listing orphaned dependent marks (nothing is deleted; add --apply to delete)..."
    );

    const result = await sweepOrphanedDependentMarks(target);

    console.log(JSON.stringify(result, null, 2));

    const auth = getAuth();
    const authTarget: SweepAuth = apply
      ? auth
      : {
          listUsers: (maxResults, pageToken) => auth.listUsers(maxResults, pageToken),
          deleteUsers: async (uids) => {
            uids.forEach((uid) => console.log(`Would delete: Auth user ${uid}`));
            return { successCount: uids.length, failureCount: 0, errors: [] };
          }
        };
    console.log(
      apply
        ? "🧹 Deleting abandoned anonymous Auth users..."
        : "🔎 Dry run: listing abandoned anonymous Auth users (nothing is deleted; add --apply to delete)..."
    );
    const authResult = await sweepAbandonedAnonymousUsers(authTarget, firestore);

    console.log(apply ? "✅ Sweep finished!" : "✅ Dry run finished! The 'deleted' counts are what --apply would delete.");
    console.log(JSON.stringify(authResult, null, 2));
  } catch (error: any) {
    if (error.code === "ENOENT") {
      console.error("❌ Error: 'service-account.json' not found in the 'functions/' folder.");
      console.error("Please download your service account key from the Firebase Console and save it as 'functions/service-account.json'.");
    } else {
      console.error("❌ Sweep failed:", error);
    }
    process.exitCode = 1;
  }
}

manualSweep();
