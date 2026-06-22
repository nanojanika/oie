import type { Firestore } from "firebase-admin/firestore";
import type { ForecastImportWriter, OieForecastSnapshotDocument } from "./forecastTypes.ts";

export class FirestoreForecastWriter implements ForecastImportWriter {
  constructor(private readonly firestore: Firestore) {}

  async writeLatestSnapshot(locationId: string, snapshot: OieForecastSnapshotDocument): Promise<void> {
    await this.firestore
      .collection("oieForecasts")
      .doc(locationId)
      .set(snapshot, { merge: false });
  }
}
