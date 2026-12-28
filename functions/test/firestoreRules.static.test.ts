import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import test from "node:test";
import { fileURLToPath } from "node:url";

const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const rules = readFileSync(resolve(repoRoot, "firestore.rules"), "utf8");

test("the retired forecast cache has no rule block, so the deny-all fallback covers it", () => {
  assert.doesNotMatch(rules, /match \/pollenForecasts\//);
  const wildcardMatches = rules.match(/^\s*match\s+\/\{[^}]*\}[^{]*\{/gm) ?? [];
  assert.deepEqual(wildcardMatches.map((line) => line.trim()), ["match /{document=**} {"]);
});

test("no rule allows access unconditionally", () => {
  assert.doesNotMatch(rules, /\bif\s+true\b/);
  assert.doesNotMatch(rules, /\|\|\s*true\b/);
  assert.doesNotMatch(rules, /\ballow\s+[a-z,\s]+;/);
});

test("owner and linked-parent rules keep their private semantics", () => {
  const usersBlock = blockFor("match /users/{uid}/{document=**}");
  const marksBlock = blockFor("match /marks/{uid}/{document=**}");
  const linkedParentProfileBlock = blockFor("match /users/{childUid}/profile/{doc}");
  const linkedParentMarksWriteBlock = blockFor("match /marks/{childUid}/symptomMarks/{markId}");

  assert.match(usersBlock, /allow read:\s*if isSignedIn\(\) && isOwner\(uid\);/);
  assert.match(usersBlock, /allow write:\s*if isSignedIn\(\) && isOwner\(uid\) && !isOwnProfileDoc\(uid\);/);
  assert.match(marksBlock, /allow read,\s*delete:\s*if isSignedIn\(\) && isOwner\(uid\);/);
  assert.match(marksBlock, /allow create:\s*if isSignedIn\(\) && isOwner\(uid\) && namesNoOtherAuthor\(\);/);
  assert.match(marksBlock, /allow update:\s*if isSignedIn\(\) && isOwner\(uid\) && keepsNewerCourseCopy\(\) && keepsNewerEdit\(\) && namesNoOtherAuthor\(\);/);
  assert.match(marksBlock, /allow read:\s*if isSignedIn\(\) && isLinkedParent\(uid\);/);
  assert.match(linkedParentProfileBlock, /allow read:\s*if isSignedIn\(\) && isLinkedParent\(childUid\);/);
  assert.match(
    linkedParentMarksWriteBlock,
    /allow update:\s*if canParentWrite\(childUid\) && isValidSymptomMark\(request\.resource\.data, writtenKeys\(\)\)\s*&& keepsNewerEdit\(\);/,
  );
  assert.match(linkedParentMarksWriteBlock, /allow delete:\s*if canParentWrite\(childUid\);/);
  assert.match(
    blockFor("function canParentWrite(childUid)"),
    /return isSignedIn\(\) && isLinkedParent\(childUid\) && isChildActive\(childUid\);/,
  );
});

test("only a marked automatic status change is checked against the stored copy, for the owner or a linked parent", () => {
  const guard = blockFor("function keepsNewerCourseCopy()");
  const marked = blockFor("function isStatusBaseWrite()");
  const parentCourseBlock = blockFor("match /marks/{childUid}/medicationEntries/{entryId}");

  assert.match(guard, /!isStatusBaseWrite\(\)/);
  assert.match(guard, /request\.resource\.data\.statusBase == resource\.data\.get\('updatedAt', 0\)/);
  assert.match(guard, /resource\.data\.get\('status', ''\) != 'COMPLETED'/);
  assert.match(marked, /request\.resource\.data\.keys\(\)\.hasAny\(\['statusBase'\]\)/);
  assert.match(marked, /hasOnly\(\['status', 'statusBase'\]\)/);
  assert.match(parentCourseBlock, /allow update:[^;]*keepsNewerCourseCopy\(\) && keepsNewerEdit\(\);/);
  assert.match(blockFor("function isValidMedicationEntry(d, ks)"), /optionalInt\(d, ks, 'statusBase'/);
});

test("an edit older than the stored copy is refused, a dose is not compared", () => {
  const guard = blockFor("function keepsNewerEdit()");
  assert.match(guard, /hasAny\(\['takenByUid'\]\)/);
  assert.match(guard, /!\(written is int\) \|\| !\(stored is int\) \|\| written >= stored;/);
});

test("pairing codes can be fetched by exact code but never listed, and only owner or linked parent deletes", () => {
  const pairingBlock = blockFor("match /pairingCodes/{code}");

  assert.match(pairingBlock, /allow get:\s*if isSignedIn\(\) && \(\s*resource == null\s*\|\| resource\.data\.uid == request\.auth\.uid\s*\|\| isFreshPairingCode\(resource\.data\)\s*\);/);
  assert.doesNotMatch(pairingBlock, /allow read\b/);
  assert.doesNotMatch(pairingBlock, /allow [^:]*\blist\b/);
  assert.doesNotMatch(pairingBlock, /allow delete:\s*if isSignedIn\(\);/);
  assert.match(pairingBlock, /resource\.data\.uid == request\.auth\.uid/);
  assert.match(pairingBlock, /allow update:\s*if false;/);
});

test("creating a parent link requires the child's pairing code", () => {
  const linkedParentsBlock = blockFor("match /users/{childUid}/linkedParents/{parentUid}");
  const helper = functionBody("presentsChildPairingCode");

  assert.doesNotMatch(linkedParentsBlock, /allow write\b/);
  assert.match(linkedParentsBlock, /allow create:[^;]*request\.auth\.uid == parentUid[^;]*presentsChildPairingCode\(childUid\)/);
  assert.match(helper, /pairingCodes\/\$\(code\)\)\.data\.uid == childUid/);
  assert.match(helper, /isFreshPairingCode\(get\(\/databases\/\$\(database\)\/documents\/pairingCodes\/\$\(code\)\)\.data\)/);
});

test("pairing codes are server-stamped and expire after the pairing screen's ten minutes", () => {
  const pairingBlock = blockFor("match /pairingCodes/{code}");
  const fresh = blockFor("function isFreshPairingCode(code)");

  assert.match(pairingBlock, /allow create:[^;]*request\.resource\.data\.createdAt == request\.time;/);
  assert.match(pairingBlock, /allow create:[^;]*keys\(\)\.hasOnly\(\['uid', 'nickname', 'avatar', 'createdAt'\]\)/);
  assert.match(fresh, /code\.get\('createdAt', null\) is timestamp/);
  assert.match(fresh, /request\.time < code\.createdAt \+ duration\.value\(10, 'm'\)/);
});

test("names and avatars shared between people are short texts, and a child's requests carry only them and the server time", () => {
  assert.match(blockFor("function isShortText(d, key)"), /d\.get\(key, ''\) is string && d\.get\(key, ''\)\.size\(\) <= 100/);
  assert.match(blockFor("match /pairingCodes/{code}"), /allow create:[^;]*hasShortProfileTexts\(request\.resource\.data\)/);
  const link = blockFor("match /users/{childUid}/linkedParents/{parentUid}");
  assert.match(link, /allow create:[^;]*hasShortProfileTexts\(request\.resource\.data\)/);
  assert.match(link, /allow update:[^;]*hasShortProfileTexts\(request\.resource\.data\)/);
  assert.match(blockFor("function isValidRelationRequest(d)"), /hasOnly\(\['nickname', 'avatar', 'timestamp'\]\)[\s\S]*== request\.time/);
  for (const requests of ["match /roleChangeRequests/{uid}", "match /accountDeletionRequests/{uid}"]) {
    assert.match(blockFor(requests), /allow create: if isSignedIn\(\) && isOwner\(uid\) && isValidRelationRequest\(request\.resource\.data\);/);
  }
});

test("the rules' pairing-code minutes are the pairing screen's PAIRING_CODE_LIFETIME_MS", () => {
  const controller = readFileSync(resolve(repoRoot, "shared/src/commonMain/kotlin/ee/nano/sync/PairingController.kt"), "utf8");
  const rulesMinutes = /duration\.value\((\d+), 'm'\)/.exec(blockFor("function isFreshPairingCode(code)"));
  const appMinutes = /PAIRING_CODE_LIFETIME_MS = (\d+) \* 60 \* 1000L/.exec(controller);
  assert.ok(rulesMinutes && appMinutes, "both lifetimes must be written as minutes");
  assert.equal(rulesMinutes[1], appMinutes[1]);
});

test("linkedChildren entries cannot be deleted by arbitrary signed-in users", () => {
  const linkedChildrenBlock = blockFor("match /users/{parentUid}/linkedChildren/{childUid}");

  assert.doesNotMatch(rules, /match \/users\/\{childUid\}\/linkedChildren\/\{otherUid\}/);
  assert.doesNotMatch(linkedChildrenBlock, /allow delete:\s*if isSignedIn\(\);/);
  for (const [, condition] of linkedChildrenBlock.matchAll(/allow (?:delete|update):([^;]*);/g)) {
    assert.match(condition, /request\.auth\.uid == childUid|isLinkedParent\(childUid\)/);
  }
});

test("a linked co-parent may get one linkedChildren entry but never list them", () => {
  const linkedChildrenBlock = blockFor("match /users/{parentUid}/linkedChildren/{childUid}");

  assert.match(linkedChildrenBlock, /allow get:\s*if isSignedIn\(\) && isLinkedParent\(childUid\) && hasAccountDeletionRequest\(childUid\);/);
  assert.doesNotMatch(linkedChildrenBlock, /allow (?:read|list)\b/);
});

test("a child without an isInactive flag counts as active, a missing profile does not", () => {
  const body = blockFor("function isChildActive(childUid)");

  assert.match(body, /return exists\(profile\) && /);
  assert.match(body, /\.data\.get\('isInactive', false\) == false;/);
  assert.doesNotMatch(body, /\.data\.isInactive/);
});

test("the owner's own profile has its own rule: role once, never isInactive, pendingDeletion only with the request", () => {
  const ownProfileBlock = blockFor("match /users/{uid}/profile/data");
  const updateBody = blockFor("function ownProfileUpdateAllowed(uid)");
  const createBody = blockFor("function ownProfileCreateAllowed()");

  assert.match(blockFor("function isOwnProfileDoc(uid)"), /request\.path == \/databases\/\$\(database\)\/documents\/users\/\$\(uid\)\/profile\/data;/);
  assert.match(blockFor("function isLinkedParent(childUid)"), /request\.auth\.uid != childUid/);
  assert.match(ownProfileBlock, /allow create:\s*if isSignedIn\(\) && isOwner\(uid\) && ownProfileCreateAllowed\(\);/);
  assert.match(ownProfileBlock, /allow update:\s*if isSignedIn\(\) && isOwner\(uid\) && ownProfileUpdateAllowed\(uid\);/);
  assert.match(updateBody, /resource\.data\.get\('role', null\) == null/);
  assert.match(updateBody, /&& !keys\.hasAny\(\['isInactive'\]\)/);
  assert.match(updateBody, /existsAfter\(\/databases\/\$\(database\)\/documents\/accountDeletionRequests\/\$\(uid\)\)/);
  assert.match(createBody, /!request\.resource\.data\.keys\(\)\.hasAny\(\['isInactive', 'pendingDeletion'\]\)/);
});

test("every parent write into a child's five mark collections is shape-checked, deletes are not", () => {
  const checks: Record<string, string> = {
    "symptomMarks/{markId}": "isValidSymptomMark",
    "diaryEntries/{entryId}": "isValidDiaryEntry",
    "medicationEntries/{entryId}": "isValidMedicationEntry",
    "medicationRecords/{recordId}": "isValidMedicationRecord",
    "medicationTakenLogs/{logId}": "isValidMedicationTakenLog",
  };
  for (const [collection, check] of Object.entries(checks)) {
    const body = blockFor(`match /marks/{childUid}/${collection}`);
    const checked = `if canParentWrite\\(childUid\\) && ${check}\\(request\\.resource\\.data, writtenKeys\\(\\)\\)`;
    const guard = collection.startsWith("medicationEntries") ? "keepsNewerCourseCopy\\(\\) && keepsNewerEdit" : "keepsNewerEdit";
    const writes = collection.startsWith("medicationTakenLogs")
      ? `allow create, update:\\s*${checked};`
      : `allow create:\\s*${checked};\\s*allow update:\\s*${checked}\\s*&& ${guard}\\(\\);`;
    assert.match(body, new RegExp(writes), collection);
    assert.doesNotMatch(body, /allow write/, `${collection}: no unchecked write`);
    assert.match(rules, new RegExp(`function ${check}\\(d, ks\\) \\{\\s*return ks\\.hasOnly\\(`), `${check} starts with an allowlist`);
  }
});

test("a parent may only delete a child's retired quickMarks documents", () => {
  const allowed = blockFor("match /marks/{childUid}/quickMarks/{markId}").match(/allow [^;]*;/g) ?? [];

  assert.deepEqual(allowed, ["allow delete: if canParentWrite(childUid);"]);
  assert.doesNotMatch(rules, /isValidQuickMark/);
});

test("a day-mark record may carry a boolean marked flag, so a removed mark can keep its note (LV-03)", () => {
  const body = blockFor("function isValidSymptomMark(d, ks)");
  assert.match(body, /hasOnly\(\[[^\]]*'marked'[^\]]*\]\)/);
  assert.match(body, /&& optionalBool\(d, ks, 'marked'\)/);
});

test("a written author or dose taker is always the signed-in user, for the owner and for a linked parent", () => {
  const requester = blockFor("function writtenByRequester(d, ks, key)");
  const owner = blockFor("function namesNoOtherAuthor()");

  assert.match(requester, /return unsetOrNull\(d, ks, key\) \|\| \(d\[key\] is string && d\[key\] == request\.auth\.uid\);/);
  assert.match(owner, /writtenByRequester\(request\.resource\.data, writtenKeys\(\), 'authorUid'\)/);
  assert.match(owner, /writtenByRequester\(request\.resource\.data, writtenKeys\(\), 'takenByUid'\)/);
  for (const check of ["isValidSymptomMark", "isValidDiaryEntry", "isValidMedicationEntry"]) {
    const body = blockFor(`function ${check}(d, ks)`);
    assert.match(body, /hasOnly\(\[[^\]]*'authorUid'\]\)/, `${check} allows the author field`);
    assert.match(body, /&& writtenByRequester\(d, ks, 'authorUid'\)/, `${check} binds the author to the requester`);
  }
  for (const check of ["isValidMedicationRecord", "isValidMedicationTakenLog"]) {
    assert.doesNotMatch(blockFor(`function ${check}(d, ks)`), /authorUid/, `${check} has no author field`);
  }
  const taken = blockFor("function isValidMedicationTakenLog(d, ks)");
  assert.match(taken, /&& writtenByRequester\(d, ks, 'takenByUid'\)/);
  assert.doesNotMatch(taken, /optionalText\(d, ks, 'takenByUid'/);
});

test("a child's list of parents, with their names, is read only by the child and by its linked parents", () => {
  const block = blockFor("match /users/{childUid}/linkedParents/{parentUid}");
  const reads = block.match(/allow (?:read|get|list)[^;]*;/g) ?? [];

  assert.deepEqual(reads, ["allow read: if isSignedIn() && isLinkedParent(childUid);"]);
  assert.match(blockFor("match /users/{uid}/{document=**}"), /allow read:\s*if isSignedIn\(\) && isOwner\(uid\);/);
});

test("an update justifies only the keys it adds or changes, a create all of them", () => {
  const body = blockFor("function writtenKeys()");
  assert.match(body, /request\.method == 'create'\s*\?\s*request\.resource\.data\.keys\(\)\.toSet\(\)/);
  assert.match(body, /\.diff\(resource\.data\)\.affectedKeys\(\)\s*\.intersection\(request\.resource\.data\.keys\(\)\.toSet\(\)\)/);
});

test("a linked parent's message to a child is only what the app writes: type, server time, an auto or removal_ id", () => {
  const messagesBlock = blockFor("match /users/{uid}/messages/{messageId}");
  const parentCreates = (messagesBlock.match(/allow create:[^;]*;/g) ?? [])
    .filter((rule) => rule.includes("['removal', 'delete_approved', 'role_denied']"));
  assert.equal(parentCreates.length, 1, "exactly one create for a linked parent's message");
  const rule = parentCreates[0];
  assert.doesNotMatch(rule, /\|\|/);
  assert.match(rule, /request\.resource\.data\.keys\(\)\.hasOnly\(\['type', 'timestamp'\]\)/);
  assert.match(rule, /request\.resource\.data\.timestamp == request\.time/);
  assert.match(rule, /isParentMessageId\(messageId, request\.resource\.data\.type\)/);
  assert.match(rule, /isLinkedParent\(uid\)/);

  const id = blockFor("function isParentMessageId(messageId, type)");
  assert.match(id, /messageId\.matches\('\[A-Za-z0-9\]\{20\}'\)/);
  assert.match(id, /type == 'removal' && messageId == 'removal_' \+ request\.auth\.uid/);
});

test("a linked child's request message to a parent is only what the app writes: type, child, nickname, server time", () => {
  const messagesBlock = blockFor("match /users/{uid}/messages/{messageId}");
  const childCreates = (messagesBlock.match(/allow create:[^;]*;/g) ?? [])
    .filter((rule) => rule.includes("['role_request', 'delete_request']"));
  assert.equal(childCreates.length, 1, "exactly one create for a linked child's message");
  const rule = childCreates[0];
  assert.doesNotMatch(rule, /\|\|/);
  assert.match(rule, /request\.resource\.data\.childUid == request\.auth\.uid/);
  assert.match(rule, /messageId == request\.resource\.data\.type \+ '_' \+ request\.auth\.uid/);
  assert.match(rule, /request\.resource\.data\.keys\(\)\.hasOnly\(\['type', 'childUid', 'childNickname', 'timestamp'\]\)/);
  assert.match(rule, /request\.resource\.data\.get\('childNickname', ''\) is string/);
  assert.match(rule, /request\.resource\.data\.get\('childNickname', ''\)\.size\(\) <= 100/);
  assert.match(rule, /request\.resource\.data\.timestamp == request\.time/);
});

test("a co-parent's deletion-approved notice is only what the app writes: fixed id and fields, server time", () => {
  const messagesBlock = blockFor("match /users/{uid}/messages/{messageId}");
  const noticeCreates = (messagesBlock.match(/allow create:[^;]*;/g) ?? [])
    .filter((rule) => /request\.resource\.data\.type\b[^&]*'child_deletion_approved'/.test(rule));
  assert.equal(noticeCreates.length, 1, "exactly one create for the co-parent's notice");
  const rule = noticeCreates[0];
  assert.doesNotMatch(rule, /\|\|/);
  assert.match(rule, /request\.resource\.data\.type == 'child_deletion_approved'/);
  assert.match(rule, /messageId == 'child_deletion_approved_' \+ request\.resource\.data\.childUid/);
  assert.match(rule, /request\.resource\.data\.keys\(\)\.hasOnly\(\['type', 'childUid', 'childNickname', 'timestamp'\]\)/);
  assert.match(rule, /request\.resource\.data\.timestamp == request\.time/);
  assert.doesNotMatch(rule, /get\('timestamp'/);
  assert.match(rule, /request\.resource\.data\.get\('childNickname', ''\)\.size\(\) <= 100/);
  assert.match(rule, /isLinkedParent\(request\.resource\.data\.childUid\)/);
  assert.match(rule, /linkedParents\/\$\(uid\)\)/);
  assert.match(rule, /hasAccountDeletionRequest\(request\.resource\.data\.childUid\)/);
});

test("rules end with deny-all fallback", () => {
  const fallbackBlock = blockFor("match /{document=**}");
  assert.match(fallbackBlock, /allow read,\s*write:\s*if false;/);
});

function functionBody(name: string): string {
  return blockFor(`function ${name}(childUid)`);
}

function blockFor(header: string): string {
  const start = rules.indexOf(header);
  assert.notEqual(start, -1, `missing rules block: ${header}`);

  const opening = `${header} {`;
  const openingStart = rules.indexOf(opening, start);
  assert.notEqual(openingStart, -1, `missing opening brace for: ${header}`);
  const openBrace = openingStart + opening.length - 1;

  let depth = 0;
  for (let index = openBrace; index < rules.length; index += 1) {
    const char = rules[index];
    if (char === "{") depth += 1;
    if (char === "}") depth -= 1;
    if (depth === 0) return rules.slice(start, index + 1);
  }

  throw new Error(`missing closing brace for: ${header}`);
}
