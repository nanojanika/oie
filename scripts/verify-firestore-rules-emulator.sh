#!/usr/bin/env sh
set -eu

host="${FIRESTORE_EMULATOR_HOST:-}"
project="${GCLOUD_PROJECT:-oie-local}"

if [ -z "$host" ]; then
  echo "FIRESTORE_EMULATOR_HOST must be set by firebase emulators:exec." >&2
  exit 1
fi

base_url="http://$host/v1/projects/$project/databases/(default)/documents"
tmp_file="$(mktemp)"
trap 'rm -f "$tmp_file"' EXIT

b64url() {
  printf '%s' "$1" | base64 | tr '+/' '-_' | tr -d '=\n'
}

token_for() {
  uid="$1"
  if [ "$uid" = "admin" ]; then
    printf 'owner'
    return
  fi
  now="$(date +%s)"
  header="$(b64url '{"alg":"none","typ":"JWT"}')"
  payload="$(b64url "{\"iss\":\"https://securetoken.google.com/$project\",\"aud\":\"$project\",\"auth_time\":$now,\"iat\":$now,\"exp\":$((now + 3600)),\"sub\":\"$uid\",\"user_id\":\"$uid\",\"firebase\":{\"sign_in_provider\":\"anonymous\",\"identities\":{}}}")"
  printf '%s.%s.' "$header" "$payload"
}

http_status() {
  method="$1"
  document_path="$2"
  body="${3:-}"
  uid="${4:-}"

  set -- -sS -o "$tmp_file" -w '%{http_code}' -X "$method"
  if [ -n "$uid" ]; then
    set -- "$@" -H "Authorization: Bearer $(token_for "$uid")"
  fi
  if [ -n "$body" ]; then
    set -- "$@" -H 'Content-Type: application/json' --data "$body"
  fi
  curl "$@" "$base_url/$document_path"
}

expect_status() {
  expected="$1"
  method="$2"
  document_path="$3"
  body="${4:-}"
  uid="${5:-}"
  caller="${uid:-unauthenticated}"
  rc=0
  actual="$(http_status "$method" "$document_path" "$body" "$uid")" || rc=$?
  if [ "$actual" = "000" ]; then
    echo "Request failed: $method $document_path as '$caller' got no HTTP response from $host (curl exit $rc)" >&2
    exit 1
  fi
  if [ "$rc" -ne 0 ]; then
    echo "Request failed: $method $document_path as '$caller': curl exit $rc after HTTP $actual" >&2
    cat "$tmp_file" >&2
    exit 1
  fi

  if [ "$actual" != "$expected" ]; then
    echo "Expected $method $document_path as '$caller' to return $expected, got $actual" >&2
    cat "$tmp_file" >&2
    exit 1
  fi
}

seed() {
  expect_status 200 PATCH "$1" "$2" admin
}

expect_commit() {
  expected="$1"
  uid="$2"
  rc=0
  actual="$(curl -sS -o "$tmp_file" -w '%{http_code}' -X POST \
    -H "Authorization: Bearer $(token_for "$uid")" -H 'Content-Type: application/json' \
    --data "$3" "http://$host/v1/projects/$project/databases/(default)/documents:commit")" || rc=$?
  if [ "$actual" = "000" ] || [ "$rc" -ne 0 ]; then
    echo "Request failed: commit as '$uid' (curl exit $rc, HTTP $actual)" >&2
    exit 1
  fi
  if [ "$actual" != "$expected" ]; then
    echo "Expected commit as '$uid' to return $expected, got $actual" >&2
    cat "$tmp_file" >&2
    exit 1
  fi
}

doc_name() {
  printf '"projects/%s/databases/(default)/documents/%s"' "$project" "$1"
}

str() {
  printf '{"stringValue":"%s"}' "$1"
}

forecast_body='{"fields":{"schemaVersion":{"integerValue":"1"}}}'
private_body='{"fields":{"nickname":{"stringValue":"Test"}}}'

seed 'oieForecasts/tallinn' "$forecast_body"
for caller in '' reader; do
  expect_status 403 GET 'oieForecasts/tallinn' '' "$caller"
  expect_status 403 GET 'oieForecasts' '' "$caller"
  expect_status 403 PATCH 'oieForecasts/tallinn' "$forecast_body" "$caller"
  expect_status 403 PATCH 'oieForecasts/tartu' "$forecast_body" "$caller"
done

expect_status 403 GET 'users/public-user/profile/default'
expect_status 403 PATCH 'users/public-user/profile/default' "$private_body"
expect_status 403 GET 'marks/public-user/symptomMarks/example'
expect_status 403 PATCH 'marks/public-user/symptomMarks/example' "$private_body"

seed 'pairingCodes/CHILDCODE' "{\"fields\":{\"uid\":$(str child),\"nickname\":$(str Kid),\"avatar\":$(str fox)}}"
seed 'pairingCodes/OTHERCODE' "{\"fields\":{\"uid\":$(str other),\"nickname\":$(str Other),\"avatar\":$(str owl)}}"
seed 'users/child/profile/data' "{\"fields\":{\"nickname\":$(str Kid)}}"
seed 'marks/child/quickMarks/m1' "{\"fields\":{\"icon\":$(str sneeze)}}"

link_body() {
  if [ -n "${1:-}" ]; then
    printf '{"fields":{"nickname":%s,"avatar":%s,"pairingCode":%s}}' "$(str Parent)" "$(str bear)" "$(str "$1")"
  else
    printf '{"fields":{"nickname":%s,"avatar":%s}}' "$(str Parent)" "$(str bear)"
  fi
}

expect_status 403 GET 'pairingCodes' '' attacker
expect_status 403 DELETE 'pairingCodes/CHILDCODE' '' attacker

expect_status 403 PATCH 'users/child/linkedParents/attacker' "$(link_body)" attacker
expect_status 403 PATCH 'users/child/linkedParents/attacker' "$(link_body OTHERCODE)" attacker
expect_status 403 PATCH 'users/child/linkedParents/attacker' "$(link_body NOSUCHCODE)" attacker
expect_status 403 PATCH 'users/child/linkedParents/parent' "$(link_body CHILDCODE)" attacker
expect_status 403 GET 'marks/child/quickMarks/m1' '' attacker
expect_status 403 GET 'users/child/profile/data' '' attacker

expect_status 200 GET 'pairingCodes/CHILDCODE' '' parent
expect_status 200 PATCH 'users/child/linkedParents/parent' "$(link_body CHILDCODE)" parent
expect_status 200 GET 'marks/child/quickMarks/m1' '' parent
expect_status 200 GET 'users/child/profile/data' '' parent
expect_status 200 DELETE 'pairingCodes/CHILDCODE' '' parent
expect_status 200 PATCH 'users/child/linkedParents/parent' "$(link_body)" parent

expect_status 403 PATCH 'users/child/linkedParents/attacker' "$(link_body CHILDCODE)" attacker

expect_status 200 DELETE 'pairingCodes/OTHERCODE' '' other

seed 'users/parent/linkedChildren/child' "{\"fields\":{\"nickname\":$(str Kid)}}"
seed 'users/coparent/linkedChildren/child' "{\"fields\":{\"nickname\":$(str Kid)}}"
seed 'users/child/linkedParents/coparent' "$(link_body)"

expect_status 403 DELETE 'users/parent/linkedChildren/child' '' attacker
expect_status 403 DELETE 'users/child/linkedParents/coparent' '' attacker

expect_status 403 DELETE 'users/child/linkedParents/coparent' '' parent
expect_status 403 DELETE 'users/coparent/linkedChildren/child' '' parent
expect_status 403 PATCH 'users/coparent/linkedChildren/child?updateMask.fieldPaths=isInactive' \
  '{"fields":{"isInactive":{"booleanValue":true}}}' parent

seed 'accountDeletionRequests/child' "{\"fields\":{\"nickname\":$(str Kid)}}"
expect_status 200 PATCH 'users/coparent/linkedChildren/child?updateMask.fieldPaths=isInactive' \
  '{"fields":{"isInactive":{"booleanValue":true}}}' parent
expect_status 403 PATCH 'users/coparent/linkedChildren/child?updateMask.fieldPaths=nickname' \
  "{\"fields\":{\"nickname\":$(str Renamed)}}" parent

seed 'roleChangeRequests/child' "{\"fields\":{\"nickname\":$(str Kid)}}"
expect_status 200 DELETE 'users/child/linkedParents/coparent' '' parent
expect_status 200 DELETE 'users/coparent/linkedChildren/child' '' parent

expect_status 200 DELETE 'users/parent/linkedChildren/child' '' child

mark_body="{\"fields\":{\"note\":$(str mark)}}"
mark_collections='symptomMarks quickMarks diaryEntries medicationEntries medicationRecords medicationTakenLogs'

for collection in $mark_collections; do
  expect_status 200 PATCH "marks/child/$collection/by-child" "$mark_body" child
  expect_status 200 GET "marks/child/$collection/by-child" '' child
  expect_status 200 GET "marks/child/$collection/by-child" '' parent
  expect_status 200 PATCH "marks/child/$collection/by-parent" "$mark_body" parent
  expect_status 200 PATCH "marks/child/$collection/by-child" "$mark_body" parent
  expect_status 200 DELETE "marks/child/$collection/by-parent" '' parent
  expect_status 403 GET "marks/child/$collection/by-child" '' attacker
  expect_status 403 PATCH "marks/child/$collection/by-attacker" "$mark_body" attacker
  expect_status 403 GET "marks/child/$collection/by-child"
  expect_status 403 PATCH "marks/child/$collection/by-anonymous" "$mark_body"
done

expect_status 403 PATCH 'marks/child/otherMarks/by-parent' "$mark_body" parent
expect_status 403 PATCH 'marks/child/dependents/dep1/symptomMarks/by-parent' "$mark_body" parent

seed 'users/noprofile/linkedParents/parent' "$(link_body)"
seed 'marks/noprofile/quickMarks/m1' "$mark_body"
expect_status 200 GET 'marks/noprofile/quickMarks/m1' '' parent
expect_status 403 PATCH 'marks/noprofile/quickMarks/by-parent' "$mark_body" parent

expect_status 200 PATCH 'marks/parent/dependents/dep1/symptomMarks/s1' "$mark_body" parent
expect_status 200 GET 'marks/parent/dependents/dep1/symptomMarks/s1' '' parent
expect_status 403 GET 'marks/parent/dependents/dep1/symptomMarks/s1' '' attacker
expect_status 403 PATCH 'marks/parent/dependents/dep1/symptomMarks/s1' "$mark_body" attacker

seed 'users/child/profile/data' "{\"fields\":{\"nickname\":$(str Kid),\"isInactive\":{\"booleanValue\":true}}}"
for collection in $mark_collections; do
  expect_status 403 PATCH "marks/child/$collection/by-parent" "$mark_body" parent
  expect_status 403 DELETE "marks/child/$collection/by-child" '' parent
  expect_status 403 PATCH "marks/child/$collection/by-attacker" "$mark_body" attacker
  expect_status 200 GET "marks/child/$collection/by-child" '' parent
  expect_status 200 PATCH "marks/child/$collection/by-child" "$mark_body" child
done

seed 'users/child/profile/data' "{\"fields\":{\"nickname\":$(str Kid),\"isInactive\":$(str true)}}"
expect_status 403 PATCH 'marks/child/quickMarks/by-parent' "$mark_body" parent

seed 'users/child/profile/data' "{\"fields\":{\"nickname\":$(str Kid),\"isInactive\":{\"booleanValue\":false}}}"
for collection in $mark_collections; do
  expect_status 200 PATCH "marks/child/$collection/by-parent" "$mark_body" parent
done

request_body="{\"fields\":{\"nickname\":$(str Teen)}}"
expect_status 403 PATCH 'roleChangeRequests/teen' "$request_body" attacker
expect_status 200 PATCH 'roleChangeRequests/teen' "$request_body" teen
expect_status 403 PATCH 'roleChangeRequests/teen' "$request_body" teen
expect_status 403 PATCH 'roleChangeRequests/teen' "$request_body" attacker
expect_status 403 DELETE 'roleChangeRequests/teen' '' attacker
expect_status 200 DELETE 'roleChangeRequests/teen' '' teen
expect_status 404 GET 'roleChangeRequests/teen' '' teen
expect_status 200 PATCH 'roleChangeRequests/teen' "$request_body" teen
expect_status 200 GET 'roleChangeRequests/teen' '' teen
expect_status 403 GET 'roleChangeRequests/teen' '' attacker

expect_status 200 GET 'roleChangeRequests/child' '' parent
expect_status 403 PATCH 'roleChangeRequests/child' "$request_body" parent
expect_status 403 GET 'roleChangeRequests/child' '' attacker
expect_status 200 DELETE 'roleChangeRequests/child' '' parent

message_body="{\"fields\":{\"type\":$(str role_request),\"childUid\":$(str child)}}"
seed 'users/child/linkedParents/coparent' "$(link_body)"
expect_status 404 GET 'users/parent/messages/role_request_child' '' parent
expect_status 200 DELETE 'users/parent/messages/role_request_child' '' child
expect_status 200 PATCH 'users/parent/messages/role_request_child' "$message_body" child
seed 'users/coparent/messages/role_request_child' "$message_body"
seed 'users/coparent/messages/other' "$message_body"
seed 'users/stranger/messages/role_request_child' "$message_body"
expect_status 403 DELETE 'users/coparent/messages/role_request_child' '' attacker
expect_status 403 DELETE 'users/parent/messages/role_request_attacker' '' child
expect_status 403 DELETE 'users/coparent/messages/other' '' parent
expect_status 403 DELETE 'users/stranger/messages/role_request_child' '' parent
expect_status 403 DELETE 'users/stranger/messages/role_request_child' '' child
expect_status 200 DELETE 'users/coparent/messages/role_request_child' '' parent
expect_status 200 DELETE 'users/parent/messages/role_request_child' '' child
expect_status 200 PATCH 'users/parent/messages/role_request_child' "$message_body" child
expect_status 403 PATCH 'users/parent/messages/role_request_child' "$message_body" child

expect_status 403 PATCH 'users/parent/messages/fake1' "{\"fields\":{\"type\":$(str removal),\"childUid\":$(str child)}}" child
expect_status 403 PATCH 'users/parent/messages/fake2' "$message_body" child
expect_status 403 PATCH 'users/parent/messages/role_request_sibling' "{\"fields\":{\"type\":$(str role_request),\"childUid\":$(str sibling)}}" child
expect_status 403 PATCH 'users/parent/messages/del1' "{\"fields\":{\"type\":$(str delete_request),\"childUid\":$(str child)}}" child
expect_status 200 PATCH 'users/parent/messages/delete_request_child' "{\"fields\":{\"type\":$(str delete_request),\"childUid\":$(str child)}}" child
expect_status 403 PATCH 'users/parent/messages/delete_request_sibling' "{\"fields\":{\"type\":$(str delete_request),\"childUid\":$(str sibling)}}" child
expect_status 403 PATCH 'users/parent/messages/role_request_child2' "{\"fields\":{\"type\":$(str delete_request),\"childUid\":$(str child)}}" child

expect_status 200 PATCH 'users/child/messages/denied1' "{\"fields\":{\"type\":$(str role_denied)}}" parent
expect_status 403 PATCH 'users/child/messages/fake3' "$message_body" parent
expect_status 403 PATCH 'users/child/messages/denied2' "{\"fields\":{\"type\":$(str role_denied)}}" attacker

seed 'roleChangeRequests/child' "{\"fields\":{\"nickname\":$(str Kid)}}"
seed 'users/coparent/messages/role_request_child' "$message_body"
expect_commit 200 parent "{\"writes\":[{\"delete\":$(doc_name users/child/linkedParents/coparent)},{\"delete\":$(doc_name roleChangeRequests/child)},{\"delete\":$(doc_name users/coparent/messages/role_request_child)}]}"
expect_status 404 GET 'users/coparent/messages/role_request_child' '' coparent

seed 'users/kid9/profile/data' "{\"fields\":{\"nickname\":$(str Kid9)}}"
seed 'users/kid9/linkedParents/pa' "{\"fields\":{\"nickname\":$(str Pa)}}"
seed 'users/kid9/linkedParents/pb' "{\"fields\":{\"nickname\":$(str Pb)}}"
seed 'users/pa/linkedChildren/kid9' "{\"fields\":{\"nickname\":$(str Kid9)}}"
seed 'users/pb/linkedChildren/kid9' "{\"fields\":{\"nickname\":$(str Kid9)}}"

approved_body() {
  printf '{"fields":{"type":%s,"childUid":%s,"childNickname":%s%s}}' \
    "$(str child_deletion_approved)" "$(str "$1")" "$(str Kid9)" "${2:-}"
}

expect_status 200 PATCH 'users/pa/messages/delete_request_kid9' "{\"fields\":{\"type\":$(str delete_request),\"childUid\":$(str kid9)}}" kid9
expect_status 200 PATCH 'users/pb/messages/delete_request_kid9' "{\"fields\":{\"type\":$(str delete_request),\"childUid\":$(str kid9)}}" kid9

expect_status 403 PATCH 'users/pb/messages/child_deletion_approved_kid9' "$(approved_body kid9)" pa

seed 'accountDeletionRequests/kid9' "{\"fields\":{\"nickname\":$(str Kid9)}}"
expect_status 403 PATCH 'users/pb/messages/child_deletion_approved_kid9' "$(approved_body kid9)" attacker
expect_status 403 PATCH 'users/stranger/messages/child_deletion_approved_kid9' "$(approved_body kid9)" pa
expect_status 403 PATCH 'users/pb/messages/other' "$(approved_body kid9)" pa
expect_status 403 PATCH 'users/pb/messages/child_deletion_approved_child' "$(approved_body child)" pa
expect_status 403 PATCH 'users/pb/messages/child_deletion_approved_kid9' "$(approved_body kid9 ",\"extra\":$(str x)")" pa
expect_status 403 PATCH 'users/pb/messages/child_deletion_approved_kid9' \
  "{\"fields\":{\"type\":$(str child_deletion_approved),\"childUid\":$(str kid9),\"childNickname\":{\"integerValue\":\"1\"}}}" pa
expect_status 403 PATCH 'users/pa/messages/child_deletion_approved_kid9' "$(approved_body kid9)" kid9
seed 'users/stranger/messages/delete_request_kid9' "{\"fields\":{\"type\":$(str delete_request),\"childUid\":$(str kid9)}}"
expect_status 403 DELETE 'users/pb/messages/delete_request_kid9' '' attacker
expect_status 403 DELETE 'users/stranger/messages/delete_request_kid9' '' pa
expect_status 403 DELETE 'users/stranger/messages/delete_request_kid9' '' kid9

inactive_update() {
  printf '{"update":{"name":%s,"fields":{"isInactive":{"booleanValue":true}}},"updateMask":{"fieldPaths":["isInactive"]},"currentDocument":{"exists":true}}' "$(doc_name "$1")"
}
approval="{\"writes\":[
{\"update\":{\"name\":$(doc_name users/kid9/profile/data),\"fields\":{\"isInactive\":{\"booleanValue\":true},\"pendingDeletion\":{\"booleanValue\":true}}},\"updateMask\":{\"fieldPaths\":[\"isInactive\",\"pendingDeletion\"]},\"currentDocument\":{\"exists\":true}},
$(inactive_update users/pa/linkedChildren/kid9),
$(inactive_update users/pb/linkedChildren/kid9),
{\"delete\":$(doc_name accountDeletionRequests/kid9)},
{\"update\":{\"name\":$(doc_name users/kid9/messages/approved1),\"fields\":{\"type\":$(str delete_approved)}}},
{\"update\":{\"name\":$(doc_name users/pb/messages/child_deletion_approved_kid9),\"fields\":{\"type\":$(str child_deletion_approved),\"childUid\":$(str kid9),\"childNickname\":$(str Kid9)}}},
{\"delete\":$(doc_name users/pa/messages/delete_request_kid9)},
{\"delete\":$(doc_name users/pb/messages/delete_request_kid9)}]}"
expect_commit 200 pa "$approval"
expect_status 200 GET 'users/pb/messages/child_deletion_approved_kid9' '' pb
expect_status 404 GET 'users/pb/messages/delete_request_kid9' '' pb

seed 'users/pb/messages/delete_request_kid9' "{\"fields\":{\"type\":$(str delete_request),\"childUid\":$(str kid9)}}"
expect_status 200 DELETE 'users/pb/messages/delete_request_kid9' '' pa

expect_status 200 DELETE 'users/pa/messages/role_request_kid9' '' kid9
expect_status 200 DELETE 'users/pa/messages/delete_request_kid9' '' kid9
expect_status 403 DELETE 'users/pb/messages/child_deletion_approved_kid9' '' kid9
expect_status 403 DELETE 'users/pb/messages/child_deletion_approved_kid9' '' attacker
expect_status 200 DELETE 'users/pb/messages/child_deletion_approved_kid9' '' pa

seed 'users/kid7/profile/data' "{\"fields\":{\"nickname\":$(str Kid7),\"role\":$(str child),\"pairingCode\":$(str KID7CODE)}}"
seed 'users/kid7/linkedParents/p7' "{\"fields\":{\"nickname\":$(str P7),\"pairingCode\":$(str OLDCODE)}}"
seed 'users/p7/linkedChildren/kid7' "{\"fields\":{\"nickname\":$(str Kid7)}}"

expect_status 403 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=nickname' "{\"fields\":{\"nickname\":$(str Renamed)}}" p7
expect_status 403 PATCH 'users/kid7/profile/data' "{\"fields\":{\"nickname\":$(str Renamed),\"role\":$(str child),\"pairingCode\":$(str KID7CODE)}}" p7
expect_status 403 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=pairingCode' '{"fields":{"pairingCode":{"nullValue":null}}}' attacker
expect_status 403 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=role' "{\"fields\":{\"role\":$(str parent)}}" p7
expect_status 403 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=isInactive' '{"fields":{"isInactive":{"booleanValue":true}}}' p7
expect_status 403 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=pendingDeletion' '{"fields":{"pendingDeletion":{"booleanValue":true}}}' p7
expect_status 403 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=pairingCode' "{\"fields\":{\"pairingCode\":$(str OTHER)}}" p7
expect_status 403 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=pairingCode' '{"fields":{"pairingCode":{"nullValue":null}}}' p7
seed 'users/kid7/linkedParents/p7' "{\"fields\":{\"nickname\":$(str P7),\"pairingCode\":$(str KID7CODE)}}"
expect_status 200 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=pairingCode' '{"fields":{"pairingCode":{"nullValue":null}}}' p7

seed 'roleChangeRequests/kid7' "{\"fields\":{\"nickname\":$(str Kid7)}}"
expect_status 403 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=role' "{\"fields\":{\"role\":$(str admin)}}" p7
expect_commit 200 p7 "{\"writes\":[
{\"update\":{\"name\":$(doc_name users/kid7/profile/data),\"fields\":{\"role\":$(str parent)}},\"updateMask\":{\"fieldPaths\":[\"role\"]},\"currentDocument\":{\"exists\":true}},
{\"delete\":$(doc_name roleChangeRequests/kid7)},
{\"delete\":$(doc_name users/p7/linkedChildren/kid7)},
{\"delete\":$(doc_name users/kid7/linkedParents/p7)}]}"
seed 'users/kid7/linkedParents/p7' "{\"fields\":{\"nickname\":$(str P7)}}"

seed 'accountDeletionRequests/kid7' "{\"fields\":{\"nickname\":$(str Kid7)}}"
expect_status 403 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=isInactive' '{"fields":{"isInactive":{"booleanValue":false}}}' p7
expect_commit 200 p7 "{\"writes\":[
{\"update\":{\"name\":$(doc_name users/kid7/profile/data),\"fields\":{\"pendingDeletion\":{\"booleanValue\":false}}},\"updateMask\":{\"fieldPaths\":[\"pendingDeletion\"]},\"currentDocument\":{\"exists\":true}},
{\"delete\":$(doc_name accountDeletionRequests/kid7)}]}"
seed 'accountDeletionRequests/kid7' "{\"fields\":{\"nickname\":$(str Kid7)}}"
expect_commit 200 p7 "{\"writes\":[
{\"update\":{\"name\":$(doc_name users/kid7/profile/data),\"fields\":{\"isInactive\":{\"booleanValue\":true},\"pendingDeletion\":{\"booleanValue\":true}}},\"updateMask\":{\"fieldPaths\":[\"isInactive\",\"pendingDeletion\"]},\"currentDocument\":{\"exists\":true}},
{\"delete\":$(doc_name accountDeletionRequests/kid7)}]}"

seed 'accountDeletionRequests/kid7' "{\"fields\":{\"nickname\":$(str Kid7)}}"
expect_status 403 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=isInactive' '{"fields":{"isInactive":{"booleanValue":false}}}' p7
expect_status 403 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=isInactive' '{"fields":{}}' p7
expect_status 403 PATCH 'users/kid7/profile/data' "{\"fields\":{\"nickname\":$(str Kid7),\"role\":$(str parent),\"pendingDeletion\":{\"booleanValue\":true}}}" p7
expect_status 403 PATCH 'users/kid7/profile/data?updateMask.fieldPaths=isInactive' "{\"fields\":{\"isInactive\":$(str true)}}" p7
expect_status 200 GET 'users/kid7/profile/data' '' p7

expect_status 200 PATCH 'users/own0/profile/data?updateMask.fieldPaths=nickname&updateMask.fieldPaths=avatar&updateMask.fieldPaths=role' "{\"fields\":{\"nickname\":$(str Own0),\"avatar\":$(str fox),\"role\":$(str child)}}" own0
expect_status 403 PATCH 'users/own4/profile/data' "{\"fields\":{\"nickname\":$(str Own4),\"role\":$(str admin)}}" own4
expect_status 200 PATCH 'users/own5/profile/data' "{\"fields\":{\"nickname\":$(str Own5)}}" own5
expect_status 200 PATCH 'users/own5/profile/data?updateMask.fieldPaths=role' "{\"fields\":{\"role\":$(str parent)}}" own5

expect_status 200 PATCH 'users/own1/profile/data?updateMask.fieldPaths=nickname&updateMask.fieldPaths=avatar' "{\"fields\":{\"nickname\":$(str Own1),\"avatar\":$(str fox)}}" own1
expect_status 403 PATCH 'users/own1/profile/data?updateMask.fieldPaths=role' "{\"fields\":{\"role\":$(str admin)}}" own1
expect_status 200 PATCH 'users/own1/profile/data?updateMask.fieldPaths=nickname&updateMask.fieldPaths=avatar&updateMask.fieldPaths=role' "{\"fields\":{\"nickname\":$(str Own1),\"avatar\":$(str fox),\"role\":$(str child)}}" own1
expect_status 200 PATCH 'users/own1/profile/data?updateMask.fieldPaths=pairingCode' "{\"fields\":{\"pairingCode\":$(str OWN1CODE)}}" own1
expect_status 200 PATCH 'users/own1/profile/data?updateMask.fieldPaths=nickname&updateMask.fieldPaths=avatar' "{\"fields\":{\"nickname\":$(str Renamed),\"avatar\":$(str owl)}}" own1

expect_status 403 PATCH 'users/own1/profile/data?updateMask.fieldPaths=nickname&updateMask.fieldPaths=avatar&updateMask.fieldPaths=role' "{\"fields\":{\"nickname\":$(str Late),\"avatar\":$(str owl),\"role\":$(str parent)}}" own1
expect_status 200 PATCH 'users/own1/profile/data?updateMask.fieldPaths=nickname&updateMask.fieldPaths=avatar' "{\"fields\":{\"nickname\":$(str Late),\"avatar\":$(str owl)}}" own1
expect_status 403 PATCH 'users/own1/profile/data?updateMask.fieldPaths=role' "{\"fields\":{\"role\":$(str parent)}}" own1
expect_status 403 PATCH 'users/own1/profile/data?updateMask.fieldPaths=role' '{"fields":{}}' own1
expect_status 403 PATCH 'users/own1/profile/data' "{\"fields\":{\"nickname\":$(str Renamed),\"role\":$(str parent)}}" own1

expect_status 403 PATCH 'users/own1/profile/data?updateMask.fieldPaths=isInactive' '{"fields":{"isInactive":{"booleanValue":true}}}' own1
seed 'users/own1/profile/data' "{\"fields\":{\"nickname\":$(str Own1),\"role\":$(str child),\"isInactive\":{\"booleanValue\":true}}}"
expect_status 403 PATCH 'users/own1/profile/data?updateMask.fieldPaths=isInactive' '{"fields":{"isInactive":{"booleanValue":false}}}' own1
expect_status 403 PATCH 'users/own1/profile/data?updateMask.fieldPaths=isInactive' '{"fields":{}}' own1
expect_status 403 PATCH 'users/own1/profile/data' "{\"fields\":{\"nickname\":$(str Own1),\"role\":$(str child)}}" own1
expect_status 200 PATCH 'users/own1/profile/data?updateMask.fieldPaths=nickname' "{\"fields\":{\"nickname\":$(str Closed)}}" own1

seed 'users/own2/profile/data' "{\"fields\":{\"nickname\":$(str Own2),\"role\":$(str child)}}"
expect_status 403 PATCH 'users/own2/profile/data?updateMask.fieldPaths=pendingDeletion' '{"fields":{"pendingDeletion":{"booleanValue":true}}}' own2
expect_commit 200 own2 "{\"writes\":[
{\"update\":{\"name\":$(doc_name users/own2/profile/data),\"fields\":{\"pendingDeletion\":{\"booleanValue\":true}}},\"updateMask\":{\"fieldPaths\":[\"pendingDeletion\"]},\"currentDocument\":{\"exists\":true}},
{\"update\":{\"name\":$(doc_name accountDeletionRequests/own2),\"fields\":{\"nickname\":$(str Own2)}},\"currentDocument\":{\"exists\":false}}]}"
expect_status 403 PATCH 'users/own2/profile/data?updateMask.fieldPaths=pendingDeletion' '{"fields":{"pendingDeletion":{"booleanValue":false}}}' own2
expect_commit 403 own2 "{\"writes\":[
{\"update\":{\"name\":$(doc_name users/own2/profile/data),\"fields\":{\"pendingDeletion\":{\"booleanValue\":true},\"isInactive\":{\"booleanValue\":true}}},\"updateMask\":{\"fieldPaths\":[\"pendingDeletion\",\"isInactive\"]},\"currentDocument\":{\"exists\":true}}]}"
expect_status 200 DELETE 'accountDeletionRequests/own2' '' own2
expect_status 403 PATCH 'users/own2/profile/data?updateMask.fieldPaths=pendingDeletion' "{\"fields\":{\"pendingDeletion\":$(str false)}}" own2
expect_status 200 PATCH 'users/own2/profile/data?updateMask.fieldPaths=pendingDeletion' '{"fields":{"pendingDeletion":{"booleanValue":false}}}' own2

expect_status 403 PATCH 'users/own3/profile/data' "{\"fields\":{\"nickname\":$(str Own3),\"isInactive\":{\"booleanValue\":false}}}" own3
expect_status 403 PATCH 'users/own3/profile/data' "{\"fields\":{\"nickname\":$(str Own3),\"pendingDeletion\":{\"booleanValue\":true}}}" own3
expect_status 200 DELETE 'users/own2/profile/data' '' own2

seed 'users/own6/profile/data' "{\"fields\":{\"nickname\":$(str Own6),\"role\":$(str child)}}"
expect_status 200 PATCH 'users/own6/linkedParents/own6' "{\"fields\":{\"nickname\":$(str Self)}}" own6
expect_status 200 PATCH 'roleChangeRequests/own6' "{\"fields\":{\"nickname\":$(str Own6)}}" own6
expect_status 403 PATCH 'users/own6/profile/data?updateMask.fieldPaths=role' "{\"fields\":{\"role\":$(str parent)}}" own6
expect_status 403 PATCH 'marks/own6x/symptomMarks/m1' "{\"fields\":{\"date\":$(str 2026-10-06)}}" own6

expect_status 200 PATCH 'users/own1' "{\"fields\":{\"note\":$(str root)}}" own1
expect_status 403 PATCH 'users/own1/profile/data?updateMask.fieldPaths=nickname' "{\"fields\":{\"nickname\":$(str Hacked)}}" attacker
expect_status 200 PATCH 'users/own1/dependents/dep1' "{\"fields\":{\"nickname\":$(str Dep)}}" own1
expect_status 200 PATCH 'users/own1/profile/other' "{\"fields\":{\"nickname\":$(str Other)}}" own1
expect_status 200 GET 'users/own1/profile/data' '' own1

seed 'users/kid5/profile/data' "{\"fields\":{\"nickname\":$(str Kid5)}}"
seed 'users/kid5/linkedParents/q1' "{\"fields\":{\"nickname\":$(str Q1)}}"
seed 'users/kid5/linkedParents/q2' "{\"fields\":{\"nickname\":$(str Q2)}}"
seed 'users/q1/linkedChildren/kid5' "{\"fields\":{\"nickname\":$(str Kid5)}}"
expect_status 403 GET 'users/q1/linkedChildren/kid5' '' q2
seed 'accountDeletionRequests/kid5' "{\"fields\":{\"nickname\":$(str Kid5)}}"
expect_status 404 GET 'users/q2/linkedChildren/kid5' '' q1
expect_status 200 GET 'users/q1/linkedChildren/kid5' '' q2
expect_status 403 GET 'users/q1/linkedChildren/kid5' '' attacker
expect_status 403 GET 'users/q1/linkedChildren' '' q2
expect_commit 200 q1 "{\"writes\":[
{\"update\":{\"name\":$(doc_name users/kid5/profile/data),\"fields\":{\"isInactive\":{\"booleanValue\":true},\"pendingDeletion\":{\"booleanValue\":true}}},\"updateMask\":{\"fieldPaths\":[\"isInactive\",\"pendingDeletion\"]},\"currentDocument\":{\"exists\":true}},
$(inactive_update users/q1/linkedChildren/kid5),
{\"delete\":$(doc_name accountDeletionRequests/kid5)},
{\"update\":{\"name\":$(doc_name users/kid5/messages/approved5),\"fields\":{\"type\":$(str delete_approved)}}},
{\"delete\":$(doc_name users/q1/messages/delete_request_kid5)},
{\"delete\":$(doc_name users/q2/messages/delete_request_kid5)}]}"

seed 'users/kid6/profile/data' "{\"fields\":{\"nickname\":$(str Kid6),\"role\":$(str child)}}"
seed 'users/kid6/linkedParents/r1' "{\"fields\":{\"nickname\":$(str R1)}}"
seed 'users/kid6/linkedParents/r2' "{\"fields\":{\"nickname\":$(str R2)}}"
seed 'users/r1/linkedChildren/kid6' "{\"fields\":{\"nickname\":$(str Kid6)}}"
seed 'roleChangeRequests/kid6' "{\"fields\":{\"nickname\":$(str Kid6)}}"
expect_commit 200 r1 "{\"writes\":[
{\"update\":{\"name\":$(doc_name users/kid6/profile/data),\"fields\":{\"role\":$(str parent)}},\"updateMask\":{\"fieldPaths\":[\"role\"]},\"currentDocument\":{\"exists\":true}},
{\"delete\":$(doc_name roleChangeRequests/kid6)},
{\"delete\":$(doc_name users/r1/linkedChildren/kid6)},
{\"delete\":$(doc_name users/kid6/linkedParents/r1)},
{\"delete\":$(doc_name users/kid6/linkedParents/r2)},
{\"delete\":$(doc_name users/r2/linkedChildren/kid6)},
{\"delete\":$(doc_name users/r2/messages/role_request_kid6)},
{\"delete\":$(doc_name users/r1/messages/role_request_kid6)}]}"

seed 'users/kid8/profile/data' "{\"fields\":{\"nickname\":$(str Kid8)}}"
seed 'users/kid8/linkedParents/p8' "{\"fields\":{\"nickname\":$(str P8)}}"
seed 'users/p8/linkedChildren/kid8' "{\"fields\":{\"nickname\":$(str Kid8)}}"
unlink_batch="{\"writes\":[
{\"delete\":$(doc_name users/p8/linkedChildren/kid8)},
{\"delete\":$(doc_name users/kid8/linkedParents/p8)},
{\"update\":{\"name\":$(doc_name users/kid8/messages/removal8),\"fields\":{\"type\":$(str removal)}}}]}"
expect_commit 200 p8 "$unlink_batch"
expect_status 404 GET 'users/kid8/linkedParents/p8' '' kid8
seed 'users/p8/linkedChildren/kid8' "{\"fields\":{\"nickname\":$(str Kid8)}}"
expect_commit 403 p8 "$unlink_batch"
expect_commit 200 p8 "{\"writes\":[
{\"delete\":$(doc_name users/p8/linkedChildren/kid8)},
{\"delete\":$(doc_name users/kid8/linkedParents/p8)}]}"
seed 'accountDeletionRequests/kid8' "{\"fields\":{\"nickname\":$(str Kid8)}}"
expect_status 403 GET 'users/p8/linkedChildren/kid8' '' p8x
expect_status 403 GET 'users/q1/linkedChildren/kid8' '' p8

echo "Firestore emulator rule checks passed."
