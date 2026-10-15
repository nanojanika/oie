export interface SweepFirestore {
  collection(path: string): { listDocuments(): Promise<Array<{ id: string; path: string }>> };
  doc(path: string): { get(): Promise<{ exists: boolean }> };
  recursiveDelete(ref: { path: string }): Promise<void>;
}

export interface SweepLogger {
  info(message: string): void;
  warn(message: string, error?: unknown): void;
}

export interface SweepResult {
  deleted: number;
  failed: number;
}

export async function sweepOrphanedDependentMarks(
  firestore: SweepFirestore,
  logger: SweepLogger = console
): Promise<SweepResult> {
  const result: SweepResult = { deleted: 0, failed: 0 };
  let owners: Array<{ id: string; path: string }> = [];
  try {
    owners = await firestore.collection("marks").listDocuments();
  } catch (error) {
    result.failed++;
    logger.warn("Listing the marks owners failed", error);
  }
  for (const owner of owners) {
    let dependents: Array<{ id: string; path: string }>;
    try {
      dependents = await firestore.collection(`marks/${owner.id}/dependents`).listDocuments();
    } catch (error) {
      result.failed++;
      logger.warn("Listing a user's dependent marks failed", error);
      continue;
    }
    for (const dependent of dependents) {
      try {
        const profile = await firestore.doc(`users/${owner.id}/dependents/${dependent.id}`).get();
        if (profile.exists) continue;
        await firestore.recursiveDelete(dependent);
        result.deleted++;
      } catch (error) {
        result.failed++;
        logger.warn("Deleting an orphaned dependent's marks failed", error);
      }
    }
  }
  const summary = `Orphaned dependent marks swept: ${result.deleted} deleted, ${result.failed} failed`;
  if (result.failed > 0) logger.warn(summary);
  else logger.info(summary);
  return result;
}
