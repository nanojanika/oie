import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import test from "node:test";
import { fileURLToPath } from "node:url";

const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const rules = readFileSync(resolve(repoRoot, "firestore.rules"), "utf8");

test("forecast cache rules allow public reads and deny all client writes", () => {
  const forecastBlock = blockFor("match /oieForecasts/{locationId}");
  const catalogBlock = blockFor("match /oieForecastCatalog/{document=**}");

  assert.match(forecastBlock, /allow read,\s*list:\s*if true;/);
  assert.match(forecastBlock, /allow write:\s*if false;/);
  assert.match(catalogBlock, /allow read,\s*list:\s*if true;/);
  assert.match(catalogBlock, /allow write:\s*if false;/);
});

test("forecast rules keep existing private owner and linked-parent semantics", () => {
  const usersBlock = blockFor("match /users/{uid}/{document=**}");
  const marksBlock = blockFor("match /marks/{uid}/{document=**}");
  const linkedParentProfileBlock = blockFor("match /users/{childUid}/profile/{doc}");
  const linkedParentMarksWriteBlock = blockFor("match /marks/{childUid}/symptomMarks/{markId}");

  assert.match(usersBlock, /allow read,\s*write:\s*if isSignedIn\(\) && isOwner\(uid\);/);
  assert.match(marksBlock, /allow read,\s*write:\s*if isSignedIn\(\) && isOwner\(uid\);/);
  assert.match(marksBlock, /allow read:\s*if isSignedIn\(\) && isLinkedParent\(uid\);/);
  assert.match(linkedParentProfileBlock, /allow read:\s*if isSignedIn\(\) && isLinkedParent\(childUid\);/);
  assert.match(linkedParentMarksWriteBlock, /allow write:\s*if isSignedIn\(\) && isLinkedParent\(childUid\);/);
});

test("rules end with deny-all fallback", () => {
  const fallbackBlock = blockFor("match /{document=**}");
  assert.match(fallbackBlock, /allow read,\s*write:\s*if false;/);
});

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
