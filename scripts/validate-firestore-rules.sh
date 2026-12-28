#!/usr/bin/env sh
set -eu

rules_file="${1:-firestore.rules}"

if [ ! -f "$rules_file" ]; then
  echo "Missing Firestore rules file: $rules_file" >&2
  exit 1
fi

forbid_text() {
  pattern="$1"
  description="$2"

  if grep -Fq "$pattern" "$rules_file"; then
    echo "Forbidden: $description" >&2
    exit 1
  fi
}

require_text() {
  pattern="$1"
  description="$2"

  if ! grep -Fq "$pattern" "$rules_file"; then
    echo "Missing: $description" >&2
    exit 1
  fi
}

if grep -Eq '(if|\|\|)[[:space:]]+true([^[:alnum:]_]|$)|allow[[:space:]]+[a-z, ]+;' "$rules_file"; then
  echo "Forbidden: a rule that allows access unconditionally" >&2
  exit 1
fi
forbid_text 'match /pollenForecasts/' 'a rule block for the retired forecast cache'
if [ "$(grep -Ec '^[[:space:]]*match[[:space:]]+/\{' "$rules_file")" -ne 1 ] \
  || [ "$(grep -Fc 'match /{document=**} {' "$rules_file")" -ne 1 ]; then
  echo "Forbidden: a top-level wildcard match other than the final deny-all" >&2
  exit 1
fi

require_text 'match /pairingCodes/{code}' 'pairing code rules'
require_text 'match /users/{uid}/{document=**}' 'owner user data rules'
require_text 'allow write: if isSignedIn() && isOwner(uid) && !isOwnProfileDoc(uid);' 'owner wildcard leaving the own profile to its own rule'
require_text 'match /users/{uid}/profile/data' 'owner profile rule: role once, never isInactive'
require_text 'match /users/{childUid}/profile/{doc}' 'linked parent profile read rules'
require_text 'match /users/{childUid}/linkedParents/{parentUid}' 'linked parent relationship rules'
require_text 'presentsChildPairingCode(childUid)' 'pairing-code proof when creating a parent link'
require_text 'allow get: if isSignedIn() && (' 'pairing code lookup by exact code only'
require_text '|| isFreshPairingCode(resource.data)' 'pairing code lookup only while the code is fresh'
require_text "&& request.time < code.createdAt + duration.value(10, 'm');" 'pairing codes expire ten minutes after their server time'
require_text '&& request.resource.data.createdAt == request.time;' 'pairing codes stamped with the server time'
require_text "&& request.resource.data.keys().hasOnly(['uid', 'nickname', 'avatar', 'createdAt'])" 'pairing codes carry only their four fields'
require_text "return d.get(key, '') is string && d.get(key, '').size() <= 100;" 'names and avatars shared between people are short texts'
if [ "$(grep -Fc '&& hasShortProfileTexts(request.resource.data)' "$rules_file")" -ne 3 ]; then
  echo "Missing: the short-text check on a pairing code and on a parent link's create and update" >&2
  exit 1
fi
if [ "$(grep -Fc 'allow create: if isSignedIn() && isOwner(uid) && isValidRelationRequest(request.resource.data);' "$rules_file")" -ne 2 ]; then
  echo "Missing: the shape check of a role change and an account deletion request" >&2
  exit 1
fi
forbid_text 'allow write: if isSignedIn() && request.auth.uid == parentUid;' 'self-service parent link without a pairing code'
require_text 'match /marks/{uid}/{document=**}' 'owner and linked parent marks rules'
require_text 'match /marks/{childUid}/symptomMarks/{markId}' 'linked parent symptom mark write rules'
require_text 'match /marks/{childUid}/quickMarks/{markId}' 'linked parent delete of the retired quickMarks documents'
forbid_text 'isValidQuickMark' 'parent writes of the retired quickMarks documents'
require_text 'match /marks/{childUid}/diaryEntries/{entryId}' 'linked parent diary entry write rules'
require_text 'match /marks/{childUid}/medicationEntries/{entryId}' 'linked parent medication entry write rules'
require_text 'match /marks/{childUid}/medicationRecords/{recordId}' 'linked parent medication record write rules'
require_text 'match /marks/{childUid}/medicationTakenLogs/{logId}' 'linked parent medication taken log write rules'
require_text 'function isValidDiaryEntry(d, ks)' 'shape check of parent writes into a child diary'
require_text 'allow update: if isSignedIn() && isOwner(uid) && keepsNewerCourseCopy() && keepsNewerEdit() && namesNoOtherAuthor();' 'no stale automatic course status change by the owner'
require_text 'allow create: if isSignedIn() && isOwner(uid) && namesNoOtherAuthor();' "an owner's new record names no other user as its author"
require_text "return unsetOrNull(d, ks, key) || (d[key] is string && d[key] == request.auth.uid);" 'a written author is the signed-in user'
require_text "&& writtenByRequester(d, ks, 'authorUid')" "a parent's write names no other user as the author"
require_text "&& writtenByRequester(d, ks, 'takenByUid')" "a parent's dose log names no other user as the taker"
require_text '|| !(written is int) || !(stored is int) || written >= stored;' 'an edit older than the stored copy is refused'
if [ "$(grep -Fc '&& keepsNewerEdit()' "$rules_file")" -ne 5 ]; then
  echo "Missing: the newer-edit check on the owner's update and a parent's four" >&2
  exit 1
fi
require_text 'function keepsNewerCourseCopy()' 'the stale status-change guard'
require_text "optionalInt(d, ks, 'statusBase'" 'the status-change marker allowed in a parent course write'
forbid_text 'allow write: if isSignedIn() && isLinkedParent(childUid) && isChildActive(childUid);' 'an unchecked parent write into child marks'
require_text "&& request.resource.data.keys().hasOnly(['type', 'timestamp'])" "a parent's message to a child carries only type and timestamp"
if ! grep -F -A4 "request.resource.data.type in ['removal', 'delete_approved', 'role_denied']" "$rules_file" \
  | grep -Fq '&& request.resource.data.timestamp == request.time'; then
  echo "Missing: a parent's message to a child stamped with the server time" >&2
  exit 1
fi
require_text "&& isParentMessageId(messageId, request.resource.data.type)" "a parent's message to a child under an auto id or removal_{parentUid}"
forbid_text "&& request.resource.data.type in ['removal', 'delete_approved', 'role_denied'];" "a parent's message to a child checked only by its type"
if [ "$(grep -Fc "request.resource.data.type in ['removal', 'delete_approved', 'role_denied']" "$rules_file")" -ne 1 ]; then
  echo "Forbidden: a second rule for a parent's message to a child" >&2
  exit 1
fi
if [ "$(grep -Fc "request.resource.data.type in ['role_request', 'delete_request']" "$rules_file")" -ne 1 ]; then
  echo "Forbidden: a second rule for a child's message to a parent" >&2
  exit 1
fi
child_rule="$(grep -F -A5 "request.resource.data.type in ['role_request', 'delete_request']" "$rules_file")"
for check in "&& request.resource.data.keys().hasOnly(['type', 'childUid', 'childNickname', 'timestamp'])" \
  "&& request.resource.data.get('childNickname', '') is string" \
  "&& request.resource.data.get('childNickname', '').size() <= 100" \
  "&& request.resource.data.timestamp == request.time;"; do
  if ! printf '%s\n' "$child_rule" | grep -Fq "$check"; then
    echo "Missing: a child's message to a parent checks $check" >&2
    exit 1
  fi
done
if [ "$(grep -Ec "request\.resource\.data\.type .*'child_deletion_approved'" "$rules_file")" -ne 1 ]; then
  echo "Need exactly one rule for a co-parent's deletion-approved notice" >&2
  exit 1
fi
notice_rule="$(awk "/request\.resource\.data\.type == 'child_deletion_approved'/ { on = 1 } on { print } on && /;\$/ { exit }" "$rules_file")"
for check in "&& request.resource.data.keys().hasOnly(['type', 'childUid', 'childNickname', 'timestamp'])" \
  "&& request.resource.data.timestamp == request.time"; do
  if ! printf '%s\n' "$notice_rule" | grep -Fq "$check"; then
    echo "Missing: a co-parent's deletion-approved notice checks $check" >&2
    exit 1
  fi
done
forbid_text "request.resource.data.get('timestamp', request.time) is timestamp" "a co-parent's notice with a client time or none"
require_text 'match /{document=**}' 'final deny-all rule'

echo "Firestore rules static validation passed."
