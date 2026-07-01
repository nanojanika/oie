import type { Firestore } from "firebase-admin/firestore";
import type { ForecastImportWriter, OieForecastSnapshotDocument } from "./forecastTypes.ts";

export class FirestoreForecastWriter implements ForecastImportWriter {
  constructor(private readonly firestore: Firestore) {}

  async readLatestSnapshot(locationId: string): Promise<OieForecastSnapshotDocument | null> {
    const snapshot = await this.firestore
      .collection("oieForecasts")
      .doc(locationId)
      .get();

    return snapshot.exists ? (snapshot.data() as OieForecastSnapshotDocument) : null;
  }

  async writeLatestSnapshot(locationId: string, snapshot: OieForecastSnapshotDocument): Promise<void> {
    await this.firestore
      .collection("oieForecasts")
      .doc(locationId)
      .set(snapshot, { merge: false });
  }
}
