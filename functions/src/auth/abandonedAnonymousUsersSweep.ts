export const ABANDONED_AFTER_DAYS = 30;
const DAY_MS = 24 * 60 * 60 * 1000;
const AUTH_BATCH = 1000;

export interface SweepAuthUser {
  uid: string;
  providerData: unknown[];
  metadata: { creationTime: string; lastSignInTime?: string | null; lastRefreshTime?: string | null };
}

export interface SweepAuth {
  listUsers(maxResults?: number, pageToken?: string): Promise<{ users: SweepAuthUser[]; pageToken?: string }>;
  deleteUsers(uids: string[]): Promise<{ successCount: number; failureCount: number; errors: Array<{ index: number; error: unknown }> }>;
}

export interface SweepProfiles {
  doc(path: string): {
    get(): Promise<{ exists: boolean }>;
    listCollections(): Promise<Array<{ id: string }>>;
  };
}

export interface SweepLogger {
  info(message: string): void;
  warn(message: string, error?: unknown): void;
}

export interface AnonymousSweepResult {
  examined: number;
  deleted: number;
  failed: number;
}

function before(time: string | null | undefined, cutoff: number): boolean {
  if (!time) return true;
  const at = Date.parse(time);
  return Number.isNaN(at) ? false : at < cutoff;
}

function isAbandonedCandidate(user: SweepAuthUser, cutoff: number): boolean {
  const lastActive = user.metadata.lastRefreshTime ?? user.metadata.lastSignInTime;
  return user.providerData.length === 0 && !!user.metadata.creationTime
    && before(user.metadata.creationTime, cutoff) && before(lastActive, cutoff);
}

async function hasNoData(firestore: SweepProfiles, uid: string): Promise<boolean> {
  if ((await firestore.doc(`users/${uid}/profile/data`).get()).exists) return false;
  if ((await firestore.doc(`users/${uid}`).listCollections()).length > 0) return false;
  return (await firestore.doc(`marks/${uid}`).listCollections()).length === 0;
}

export async function sweepAbandonedAnonymousUsers(
  auth: SweepAuth,
  firestore: SweepProfiles,
  now: number = Date.now(),
  logger: SweepLogger = console
): Promise<AnonymousSweepResult> {
  const result: AnonymousSweepResult = { examined: 0, deleted: 0, failed: 0 };
  const cutoff = now - ABANDONED_AFTER_DAYS * DAY_MS;
  const doomed: string[] = [];
  let pageToken: string | undefined;
  try {
    do {
      const page = await auth.listUsers(AUTH_BATCH, pageToken);
      for (const user of page.users) {
        result.examined++;
        if (!isAbandonedCandidate(user, cutoff)) continue;
        try {
          if (await hasNoData(firestore, user.uid)) doomed.push(user.uid);
        } catch (error) {
          result.failed++;
          logger.warn("Reading an anonymous user's data failed; the user is kept", error);
        }
      }
      pageToken = page.pageToken;
    } while (pageToken);
  } catch (error) {
    result.failed++;
    logger.warn("Listing the Auth users failed", error);
  }
  for (let i = 0; i < doomed.length; i += AUTH_BATCH) {
    const chunk = doomed.slice(i, i + AUTH_BATCH);
    try {
      const outcome = await auth.deleteUsers(chunk);
      result.deleted += outcome.successCount;
      result.failed += outcome.failureCount;
      outcome.errors.forEach(({ error }) => logger.warn("Deleting an anonymous user failed", error));
    } catch (error) {
      result.failed += chunk.length;
      logger.warn("Deleting a batch of anonymous users failed", error);
    }
  }
  const summary = `Abandoned anonymous users swept: ${result.deleted} deleted, ${result.failed} failed (${result.examined} examined)`;
  if (result.failed > 0) logger.warn(summary);
  else logger.info(summary);
  return result;
}
