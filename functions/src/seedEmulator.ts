import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { SEED_CHILD_UID, SEED_PAIRING_CODE, seedDocuments, seedRoots } from "./seed/seedDocuments.ts";

const BATCH_SIZE = 400;

function argument(name: string): string | undefined {
  const index = process.argv.indexOf(name);
  return index >= 0 ? process.argv[index + 1] : undefined;
}

function fail(message: string): never {
  console.error(message);
  process.exit(1);
}

function todayInTallinn(): string {
  return new Intl.DateTimeFormat("sv-SE", { timeZone: "Europe/Tallinn" }).format(new Date());
}

async function seedEmulator() {
  const firestoreHost = process.env.FIRESTORE_EMULATOR_HOST;
  const authHost = process.env.FIREBASE_AUTH_EMULATOR_HOST;
  if (!firestoreHost || !authHost) {
    fail("Refusing to run: FIRESTORE_EMULATOR_HOST and FIREBASE_AUTH_EMULATOR_HOST must both be set. This script only writes to emulators.");
  }
  const projectId = argument("--project") ?? process.env.GCLOUD_PROJECT;
  if (!projectId) fail("Name the emulator project: --project <id> (the debug app uses the project id of google-services.json).");
  const parentUid = argument("--parent");
  const remove = process.argv.includes("--remove");

  initializeApp({ projectId });
  const firestore = getFirestore();
  const auth = getAuth();
  console.log(`Emulators: Firestore ${firestoreHost}, Auth ${authHost}, project ${projectId}`);

  if (remove) {
    const roots = seedRoots(parentUid);
    for (const path of roots.recursive) await firestore.recursiveDelete(firestore.doc(path));
    for (const path of roots.documents) await firestore.doc(path).delete();
    await auth.deleteUser(SEED_CHILD_UID).catch(() => undefined);
    console.log(`Removed the seed: ${[...roots.recursive, ...roots.documents].join(", ")}`);
    return;
  }

  await auth.getUser(SEED_CHILD_UID).catch(() => auth.createUser({ uid: SEED_CHILD_UID }));
  const parentProfile = parentUid ? (await firestore.doc(`users/${parentUid}/profile/data`).get()).data() : undefined;
  const parentCard = parentProfile
    ? { ...(parentProfile.nickname ? { nickname: String(parentProfile.nickname) } : {}), avatar: String(parentProfile.avatar ?? "🦊") }
    : undefined;
  const documents = seedDocuments(
    { today: todayInTallinn(), parentUid, parentCard },
    { timestamp: (millis) => Timestamp.fromMillis(millis), serverTime: () => FieldValue.serverTimestamp() }
  );
  for (let start = 0; start < documents.length; start += BATCH_SIZE) {
    const batch = firestore.batch();
    documents.slice(start, start + BATCH_SIZE).forEach((document) => batch.set(firestore.doc(document.path), document.data));
    await batch.commit();
  }
  console.log(`Wrote ${documents.length} documents for the child ${SEED_CHILD_UID}${parentUid ? ` and the parent ${parentUid}` : ""}.`);
  console.log(
    parentUid
      ? "The parent is linked to the child and has one managed member."
      : `In the app, as a parent, enter the pairing code ${SEED_PAIRING_CODE} within 10 minutes; run the seed again for a fresh code.`
  );
}

seedEmulator().catch((error) => fail(`Seed failed: ${error instanceof Error ? error.message : String(error)}`));
