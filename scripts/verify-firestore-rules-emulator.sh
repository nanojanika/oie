#!/usr/bin/env sh
set -eu

host="${FIRESTORE_EMULATOR_HOST:-}"
project="${GCLOUD_PROJECT:-pollen-local}"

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

seed 'pollenForecasts/tallinn' "$forecast_body"
for caller in '' reader; do
  expect_status 403 GET 'pollenForecasts/tallinn' '' "$caller"
  expect_status 403 GET 'pollenForecasts' '' "$caller"
  expect_status 403 PATCH 'pollenForecasts/tallinn' "$forecast_body" "$caller"
  expect_status 403 PATCH 'pollenForecasts/tartu' "$forecast_body" "$caller"
done

expect_status 403 GET 'users/public-user/profile/default'
expect_status 403 PATCH 'users/public-user/profile/default' "$private_body"
expect_status 403 GET 'marks/public-user/symptomMarks/example'
expect_status 403 PATCH 'marks/public-user/symptomMarks/example' "$private_body"

utc_ago() {
  t=$(($(date +%s) - $1))
  date -u -d "@$t" +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || date -u -r "$t" +%Y-%m-%dT%H:%M:%SZ
}
code_body() {
  printf '{"fields":{"uid":%s,"nickname":%s,"avatar":%s,"createdAt":{"timestampValue":"%s"}}}' "$(str "$1")" "$(str "$2")" "$(str fox)" "$3"
}
fresh="$(utc_ago -1800)"

seed 'pairingCodes/CHILDCODE' "$(code_body child Kid "$fresh")"
seed 'pairingCodes/OTHERCODE' "$(code_body other Other "$fresh")"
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

seed 'users/child2/profile/data' "{\"fields\":{\"nickname\":$(str Kid2)}}"
seed 'pairingCodes/STALECODE' "$(code_body child2 Kid2 "$(utc_ago 660)")"
seed 'pairingCodes/OLDFORMAT' "{\"fields\":{\"uid\":$(str child2),\"nickname\":$(str Kid2),\"avatar\":$(str fox)}}"
for stale in STALECODE OLDFORMAT; do
  expect_status 403 GET "pairingCodes/$stale" '' parent
  expect_status 403 PATCH 'users/child2/linkedParents/parent' "$(link_body "$stale")" parent
  expect_status 200 GET "pairingCodes/$stale" '' child2
done
expect_status 200 DELETE 'pairingCodes/OLDFORMAT' '' child2
expect_status 404 GET 'pairingCodes/NOSUCHCODE' '' parent

seed 'pairingCodes/LATECODE' "$(code_body child2 Kid2 "$(utc_ago 540)")"
expect_status 200 GET 'pairingCodes/LATECODE' '' parent
expect_status 200 PATCH 'users/child2/linkedParents/parent' "$(link_body LATECODE)" parent

new_code_write() {
  printf '{"writes":[{"update":{"name":%s,"fields":{"uid":%s,"nickname":%s,"avatar":%s%s}},"currentDocument":{"exists":false}%s}]}' \
    "$(doc_name "pairingCodes/$1")" "$(str child2)" "$(str Kid2)" "$(str fox)" "$2" "$3"
}
expect_commit 200 child2 "$(new_code_write NEWCODE01 '' ',"updateTransforms":[{"fieldPath":"createdAt","setToServerValue":"REQUEST_TIME"}]')"
expect_commit 403 child2 "$(new_code_write NEWCODE02 ",\"createdAt\":{\"timestampValue\":\"$(utc_ago -3600)\"}" '')"
expect_commit 403 child2 "$(new_code_write NEWCODE03 '' '')"
expect_commit 403 child2 "$(new_code_write NEWCODE04 ",\"extra\":$(str x)" ',"updateTransforms":[{"fieldPath":"createdAt","setToServerValue":"REQUEST_TIME"}]')"
expect_status 200 GET 'pairingCodes/NEWCODE01' '' parent

long_text="$(printf 'x%.0s' $(seq 1 101))"
fit_text="$(printf 'x%.0s' $(seq 1 100))"
code_card_write() {
  printf '{"writes":[{"update":{"name":%s,"fields":{"uid":%s,"nickname":%s,"avatar":%s}},"currentDocument":{"exists":false},"updateTransforms":[{"fieldPath":"createdAt","setToServerValue":"REQUEST_TIME"}]}]}' \
    "$(doc_name "pairingCodes/$1")" "$(str child2)" "$2" "$3"
}
expect_commit 200 child2 "$(code_card_write CARDCODE1 "$(str "$fit_text")" "$(str fox)")"
expect_commit 403 child2 "$(code_card_write CARDCODE2 "$(str "$long_text")" "$(str fox)")"
expect_commit 403 child2 "$(code_card_write CARDCODE3 "$(str Kid2)" "$(str "$long_text")")"
expect_commit 403 child2 "$(code_card_write CARDCODE4 '{"integerValue":"7"}' "$(str fox)")"
expect_status 403 PATCH 'users/child2/linkedParents/newparent' "{\"fields\":{\"nickname\":{\"integerValue\":\"7\"},\"avatar\":$(str fox),\"pairingCode\":$(str LATECODE)}}" newparent
expect_status 403 PATCH 'users/child2/linkedParents/newparent' "{\"fields\":{\"nickname\":$(str "$long_text"),\"avatar\":$(str fox),\"pairingCode\":$(str LATECODE)}}" newparent
name_mask='?updateMask.fieldPaths=nickname'
expect_status 200 PATCH "users/child2/linkedParents/parent$name_mask" "{\"fields\":{\"nickname\":$(str "$fit_text")}}" parent
expect_status 403 PATCH "users/child2/linkedParents/parent$name_mask" "{\"fields\":{\"nickname\":$(str "$long_text")}}" parent
expect_status 403 PATCH "users/child2/linkedParents/parent$name_mask" '{"fields":{"nickname":{"booleanValue":true}}}' parent
expect_status 403 PATCH 'users/child2/linkedParents/parent?updateMask.fieldPaths=pairingCode' "{\"fields\":{\"pairingCode\":$(str "$long_text")}}" parent

seed 'users/parent/linkedChildren/child' "{\"fields\":{\"nickname\":$(str Kid)}}"
seed 'users/coparent/linkedChildren/child' "{\"fields\":{\"nickname\":$(str Kid)}}"
seed 'users/child/linkedParents/coparent' "$(link_body)"

expect_status 200 GET 'users/child/linkedParents/coparent' '' parent
expect_status 200 GET 'users/child/linkedParents' '' parent
expect_status 200 GET 'users/child/linkedParents/parent' '' coparent
expect_status 200 GET 'users/child/linkedParents' '' child
expect_status 403 GET 'users/child/linkedParents/coparent' '' attacker
expect_status 403 GET 'users/child/linkedParents' '' attacker
expect_status 403 GET 'users/child/linkedParents/coparent'
expect_status 403 GET 'users/child/linkedParents'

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

int() {
  printf '{"integerValue":"%s"}' "$1"
}

ts='{"timestampValue":"2026-10-07T08:00:00Z"}'
null='{"nullValue":null}'

valid_mark() {
  case "$1" in
    symptomMarks) printf '{"fields":{"date":%s,"notes":%s,"stationId":%s,"createdAt":%s,"updatedAt":%s}}' \
      "$(str 2026-10-07)" "$(str itchy)" "$(int 23)" "$ts" "$(int 1791360000000)" ;;
    quickMarks) printf '{"fields":{"date":%s,"timeSlot":%s,"hour":%s,"icon":%s,"stationId":%s,"createdAt":%s}}' \
      "$(str 2026-10-07)" "$(str MORNING)" "$null" "$(str sneeze)" "$(int 23)" "$ts" ;;
    diaryEntries) printf '{"fields":{"date":%s,"timeSlot":%s,"hour":%s,"overallSeverity":%s,"notes":%s,"stationId":%s,"createdAt":%s,"symptoms":{"arrayValue":{"values":[{"mapValue":{"fields":{"symptomId":%s,"severity":%s}}}]}},"allergens":{"arrayValue":{}}}}' \
      "$(str 2026-10-07)" "$(str HOURLY)" "$(int 9)" "$(int 5)" "$(str "")" "$(int 23)" "$ts" "$(int 1)" "$(int 3)" ;;
    medicationEntries) printf '{"fields":{"medicationId":%s,"startDate":%s,"endDate":%s,"status":%s,"notes":%s,"createdAt":%s,"reminderEnabled":{"booleanValue":true},"reminderIntervalDays":%s,"reminderTime":%s,"targetUid":%s,"reminderType":%s,"reminderWeekdays":%s}}' \
      "$(int 42)" "$(str 2026-10-01)" "$null" "$(str ACTIVE)" "$(str "1 tablet")" "$ts" "$(int 1)" "$(str 08:00)" "$(str child)" "$(str WEEKDAYS)" "$(str 1,3,5)" ;;
    medicationRecords) printf '{"fields":{"name":%s,"dosage":%s,"category":%s,"icon":%s,"isCustom":{"booleanValue":true},"targetUid":%s,"createdAt":%s}}' \
      "$(str Zyrtec)" "$(str "10 mg")" "$(str ANTIHISTAMINE)" "$(str pill)" "$null" "$ts" ;;
    medicationTakenLogs) printf '{"fields":{"medicationEntryId":%s,"date":%s,"takenAt":%s,"takenByUid":%s}}' \
      "$(int 42)" "$(str 2026-10-07)" "$ts" "$(str parent)" ;;
  esac
}

for collection in $mark_collections; do
  expect_status 200 PATCH "marks/child/$collection/by-child" "$mark_body" child
  expect_status 200 GET "marks/child/$collection/by-child" '' child
  expect_status 200 GET "marks/child/$collection/by-child" '' parent
  expect_status 200 PATCH "marks/child/$collection/by-parent" "$(valid_mark "$collection")" parent
  expect_status 200 PATCH "marks/child/$collection/by-child" "$(valid_mark "$collection")" parent
  with_extra="$(valid_mark "$collection" | sed 's/}}$/,"extra":{"stringValue":"x"}}}/')"
  expect_status 403 PATCH "marks/child/$collection/by-parent" "$with_extra" parent
  own_extra="$(printf '%s' "$with_extra" | sed "s/\"takenByUid\":$(str parent)/\"takenByUid\":$(str child)/")"
  expect_status 200 PATCH "marks/child/$collection/own-extra" "$own_extra" child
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
  expect_status 403 PATCH "marks/child/$collection/by-parent" "$(valid_mark "$collection")" parent
  expect_status 403 DELETE "marks/child/$collection/by-child" '' parent
  expect_status 403 PATCH "marks/child/$collection/by-attacker" "$mark_body" attacker
  expect_status 200 GET "marks/child/$collection/by-child" '' parent
  expect_status 200 PATCH "marks/child/$collection/by-child" "$mark_body" child
done

seed 'users/child/profile/data' "{\"fields\":{\"nickname\":$(str Kid),\"isInactive\":$(str true)}}"
expect_status 403 PATCH 'marks/child/quickMarks/by-parent' "$(valid_mark quickMarks)" parent

seed 'users/child/profile/data' "{\"fields\":{\"nickname\":$(str Kid),\"isInactive\":{\"booleanValue\":false}}}"
for collection in $mark_collections; do
  expect_status 200 PATCH "marks/child/$collection/by-parent" "$(valid_mark "$collection")" parent
done

long_text="$(head -c 50001 /dev/zero | tr '\0' 'x')"
expect_status 403 PATCH 'marks/child/symptomMarks/bad1' "{\"fields\":{\"date\":$(str banana)}}" parent
expect_status 403 PATCH 'marks/child/symptomMarks/bad2' "{\"fields\":{\"notes\":$(str no-date)}}" parent
expect_status 403 PATCH 'marks/child/symptomMarks/bad3' "{\"fields\":{\"date\":$(str 2026-10-07),\"notes\":$(str "$long_text")}}" parent
expect_status 200 PATCH 'marks/child/symptomMarks/legacy' "{\"fields\":{\"date\":$(str 2026-10-07),\"notes\":$(str ""),\"createdAt\":$(int 1791360000000)}}" parent
expect_status 200 PATCH 'marks/child/symptomMarks/note-only' "{\"fields\":{\"date\":$(str 2026-10-07),\"notes\":$(str kohib),\"marked\":{\"booleanValue\":false}}}" parent
expect_status 200 PATCH 'marks/child/symptomMarks/note-only?updateMask.fieldPaths=marked' '{"fields":{"marked":{"booleanValue":true}}}' parent
expect_status 403 PATCH 'marks/child/symptomMarks/bad4' "{\"fields\":{\"date\":$(str 2026-10-07),\"marked\":$(str yes)}}" parent
expect_status 403 PATCH 'marks/child/quickMarks/bad3' "{\"fields\":{\"date\":$(str 2026-10-07),\"icon\":$(str x),\"marked\":{\"booleanValue\":true}}}" parent
expect_status 403 PATCH 'marks/child/quickMarks/bad1' "{\"fields\":{\"date\":$(str 2026-10-07),\"icon\":$(str "")}}" parent
expect_status 403 PATCH 'marks/child/quickMarks/bad2' "{\"fields\":{\"date\":$(str 2026-10-07),\"icon\":$(str x),\"hour\":$(int 24)}}" parent
expect_status 200 PATCH 'marks/child/quickMarks/q1' "$(valid_mark quickMarks)" parent
expect_status 200 PATCH 'marks/child/quickMarks/q1?updateMask.fieldPaths=date&updateMask.fieldPaths=timeSlot&updateMask.fieldPaths=hour&updateMask.fieldPaths=icon&updateMask.fieldPaths=stationId' "{\"fields\":{\"date\":$(str 2026-10-08),\"timeSlot\":$(str DAY),\"hour\":$null,\"icon\":$(str cough),\"stationId\":$(int 25)}}" parent
expect_status 403 PATCH 'marks/child/diaryEntries/bad1' "{\"fields\":{\"date\":$(str 2026-10-07),\"overallSeverity\":$(int 999)}}" parent
expect_status 403 PATCH 'marks/child/diaryEntries/bad2' "{\"fields\":{\"date\":$(str 2026-10-07),\"symptoms\":$(str not-a-list)}}" parent
expect_status 403 PATCH 'marks/child/medicationEntries/bad1' "{\"fields\":{\"medicationId\":$(int 42),\"startDate\":$(str 2026-10-01),\"reminderTime\":$(str 25:00)}}" parent
expect_status 403 PATCH 'marks/child/medicationEntries/bad2' "{\"fields\":{\"medicationId\":$(str 42),\"startDate\":$(str 2026-10-01)}}" parent
expect_status 403 PATCH 'marks/child/medicationEntries/bad3' "{\"fields\":{\"medicationId\":$(int 42),\"startDate\":$(str 2026-10-01),\"reminderWeekdays\":$(str "$(head -c 33 /dev/zero | tr '\0' '1')")}}" parent
expect_status 403 PATCH 'marks/child/medicationRecords/bad1' "{\"fields\":{\"name\":$(str "")}}" parent
expect_status 403 PATCH 'marks/child/medicationTakenLogs/bad1' "{\"fields\":{\"medicationEntryId\":$(int 42),\"date\":$(str 2026-10-07),\"takenAt\":$(str now)}}" parent
expect_status 200 PATCH 'marks/child/medicationTakenLogs/legacy' "{\"fields\":{\"medicationEntryId\":$(int 42),\"date\":$(str 2026-10-07),\"takenAt\":$(int 1791360000000),\"takenByUid\":$null}}" parent
expect_status 403 PATCH 'marks/child/symptomMarks/bad4' "{\"fields\":{\"date\":$(str 2026-10-07),\"stationId\":$(str 23)}}" parent
expect_status 403 PATCH 'marks/child/symptomMarks/bad5' "{\"fields\":{\"date\":$(str 2026-10-07),\"createdAt\":$(str yesterday)}}" parent
expect_status 403 PATCH 'marks/child/symptomMarks/bad6' "{\"fields\":{\"date\":$(str 2026-10-07),\"updatedAt\":$(int -1)}}" parent
expect_status 403 PATCH 'marks/child/symptomMarks/bad7' "{\"fields\":{\"date\":$(str 2026-10-07),\"stationId\":{\"doubleValue\":23.0}}}" parent
expect_status 403 PATCH 'marks/child/quickMarks/bad3' "{\"fields\":{\"date\":$(str 2026-10-07),\"icon\":$(str x),\"timeSlot\":$(str "$(head -c 33 /dev/zero | tr '\0' 'x')")}}" parent
expect_status 403 PATCH 'marks/child/diaryEntries/bad3' "{\"fields\":{\"date\":$(str 2026-10-07),\"allergens\":$(str none)}}" parent
expect_status 403 PATCH 'marks/child/medicationEntries/bad4' "{\"fields\":{\"medicationId\":$(int 42),\"startDate\":$(str 2026-10-01),\"endDate\":$(str soon)}}" parent
expect_status 403 PATCH 'marks/child/medicationEntries/bad5' "{\"fields\":{\"medicationId\":$(int 42),\"startDate\":$(str 2026-10-01),\"reminderEnabled\":$(str yes)}}" parent
expect_status 403 PATCH 'marks/child/medicationEntries/bad6' "{\"fields\":{\"medicationId\":$(int 42),\"startDate\":$(str 2026-10-01),\"reminderIntervalDays\":$(int 5000)}}" parent
expect_status 403 PATCH 'marks/child/medicationEntries/bad7' "{\"fields\":{\"medicationId\":$(int 42),\"startDate\":$(str 1st)}}" parent
expect_status 403 PATCH 'marks/child/medicationEntries/bad8' "{\"fields\":{\"medicationId\":$(int 42),\"startDate\":$(str 2026-10-01),\"targetUid\":$(str "$(head -c 129 /dev/zero | tr '\0' 'x')")}}" parent
expect_status 403 PATCH 'marks/child/medicationRecords/bad2' "{\"fields\":{\"name\":$(str Zyrtec),\"isCustom\":$(str yes)}}" parent
expect_status 403 PATCH 'marks/child/medicationRecords/bad3' "{\"fields\":{\"name\":$(str Zyrtec),\"dosage\":$(str "$(head -c 2001 /dev/zero | tr '\0' 'x')")}}" parent
expect_status 403 PATCH 'marks/child/medicationTakenLogs/bad2' "{\"fields\":{\"medicationEntryId\":$(str 42),\"date\":$(str 2026-10-07)}}" parent
expect_status 403 PATCH 'marks/child/medicationTakenLogs/bad3' "{\"fields\":{\"medicationEntryId\":$(int 42),\"date\":$(str today)}}" parent
expect_status 200 PATCH 'marks/child/medicationEntries/nulls' "{\"fields\":{\"medicationId\":$(int 42),\"startDate\":$(str 2026-10-01),\"notes\":$null,\"reminderTime\":$(str 9:30),\"reminderWeekdays\":$null,\"status\":$null}}" parent
expect_status 200 PATCH 'marks/child/medicationTakenLogs/updated' "{\"fields\":{\"medicationEntryId\":$(int 42),\"date\":$(str 2026-10-07),\"takenAt\":$ts,\"takenByUid\":$(str parent),\"updatedAt\":$(int 1791360000000)}}" parent
seed 'marks/child/quickMarks/legacy' "{\"fields\":{\"date\":$(str 2026-10-01),\"icon\":$(str sneeze),\"symptomId\":$(int 3)}}"
expect_status 200 PATCH 'marks/child/quickMarks/legacy?updateMask.fieldPaths=icon&updateMask.fieldPaths=timeSlot' "{\"fields\":{\"icon\":$(str cough),\"timeSlot\":$(str DAY)}}" parent
expect_status 403 PATCH 'marks/child/quickMarks/legacy?updateMask.fieldPaths=other' "{\"fields\":{\"other\":$(str x)}}" parent
expect_status 403 PATCH 'marks/child/quickMarks/legacy?updateMask.fieldPaths=date' "{\"fields\":{\"date\":$(str banana)}}" parent
expect_status 403 PATCH 'marks/child/quickMarks/legacy?updateMask.fieldPaths=icon' '{"fields":{}}' parent
expect_status 200 PATCH 'marks/child/quickMarks/legacy' "$(valid_mark quickMarks)" parent
expect_status 200 PATCH 'marks/child/symptomMarks/own-free' "{\"fields\":{\"date\":$(str banana)}}" child

authored() {
  printf '{"fields":{"date":%s,"notes":%s,"authorUid":%s}}' "$(str 2026-10-08)" "$(str "$2")" "$(str "$1")"
}
authored_course() {
  printf '{"fields":{"medicationId":%s,"startDate":%s,"authorUid":%s}}' "$(int 42)" "$(str 2026-10-01)" "$(str "$1")"
}
for collection in symptomMarks diaryEntries; do
  expect_status 200 PATCH "marks/child/$collection/author-parent" "$(authored parent first)" parent
  expect_status 403 PATCH "marks/child/$collection/author-forged" "$(authored child first)" parent
  expect_status 403 PATCH "marks/child/$collection/author-forged" "$(authored attacker first)" parent
  expect_status 200 PATCH "marks/child/$collection/author-child" "$(authored child first)" child
  expect_status 403 PATCH "marks/child/$collection/author-own-forged" "$(authored parent first)" child
  expect_status 200 PATCH "marks/child/$collection/author-child" "$(authored child edited)" parent
  expect_status 403 PATCH "marks/child/$collection/author-child" "$(authored parent edited)" child
  expect_status 200 PATCH "marks/child/$collection/author-parent" "$(authored parent edited)" child
  expect_status 403 PATCH "marks/child/$collection/author-parent" "$(authored attacker edited)" child
  expect_status 200 PATCH "marks/child/$collection/author-parent" "{\"fields\":{\"date\":$(str 2026-10-08),\"notes\":$(str legacy)}}" child
  expect_status 403 PATCH "marks/child/$collection/author-number" "{\"fields\":{\"date\":$(str 2026-10-08),\"authorUid\":$(int 7)}}" parent
done
expect_status 200 PATCH 'marks/child/medicationEntries/author-parent' "$(authored_course parent)" parent
expect_status 403 PATCH 'marks/child/medicationEntries/author-forged' "$(authored_course child)" parent
expect_status 200 PATCH 'marks/child/medicationEntries/author-child' "$(authored_course child)" child
expect_status 403 PATCH 'marks/child/medicationEntries/author-own-forged' "$(authored_course parent)" child
expect_status 403 PATCH 'marks/child/quickMarks/author-extra' "{\"fields\":{\"date\":$(str 2026-10-08),\"icon\":$(str sneeze),\"authorUid\":$(str parent)}}" parent
expect_status 200 PATCH 'marks/parent/dependents/dep1/symptomMarks/author-parent' "$(authored parent first)" parent
expect_status 403 PATCH 'marks/parent/dependents/dep1/symptomMarks/author-forged' "$(authored child first)" parent
expect_status 403 PATCH 'marks/child/medicationTakenLogs/taker-forged' "{\"fields\":{\"medicationEntryId\":$(int 42),\"date\":$(str 2026-10-08),\"takenByUid\":$(str child)}}" parent
expect_status 403 PATCH 'marks/child/medicationTakenLogs/taker-own-forged' "{\"fields\":{\"medicationEntryId\":$(int 42),\"date\":$(str 2026-10-08),\"takenByUid\":$(str parent)}}" child
expect_status 200 PATCH 'marks/child/medicationTakenLogs/taker-child' "{\"fields\":{\"medicationEntryId\":$(int 42),\"date\":$(str 2026-10-08),\"takenByUid\":$(str child)}}" child

marker_mask='?updateMask.fieldPaths=status&updateMask.fieldPaths=statusBase'
course() {
  printf '{"fields":{"medicationId":%s,"startDate":%s,"endDate":%s,"status":%s,"notes":%s,"updatedAt":%s}}' \
    "$(int 42)" "$(str 2026-10-01)" "$(str 2026-10-10)" "$(str "$1")" "$(str "")" "$(int "$2")"
}
status_marker() {
  printf '{"fields":{"status":%s,"statusBase":%s}}' "$(str "$1")" "$(int "$2")"
}

for path in 'marks/owner26/medicationEntries/c1:owner26' 'marks/owner26/dependents/dep1/medicationEntries/c2:owner26' 'marks/child/medicationEntries/c3:parent'; do
  course_doc="${path%%:*}"
  writer="${path##*:}"
  seed "$course_doc" "$(course ACTIVE 100)"
  expect_status 200 PATCH "$course_doc$marker_mask" "$(status_marker COMPLETED 100)" "$writer"
  seed "$course_doc" "$(course ACTIVE 200)"
  expect_status 403 PATCH "$course_doc$marker_mask" "$(status_marker COMPLETED 100)" "$writer"
  seed "$course_doc" "$(course COMPLETED 300)"
  expect_status 403 PATCH "$course_doc$marker_mask" "$(status_marker ACTIVE 300)" "$writer"
  seed "$course_doc" "$(course ACTIVE 500)"
  expect_status 403 PATCH "$course_doc" "$(course COMPLETED 400)" "$writer"
  expect_status 403 PATCH "$course_doc?updateMask.fieldPaths=status&updateMask.fieldPaths=updatedAt" \
    "{\"fields\":{\"status\":$(str ACTIVE),\"updatedAt\":$(int 300)}}" "$writer"
  expect_status 200 PATCH "$course_doc?updateMask.fieldPaths=status&updateMask.fieldPaths=updatedAt" \
    "{\"fields\":{\"status\":$(str ACTIVE),\"updatedAt\":$(int 550)}}" "$writer"
  expect_status 200 PATCH "$course_doc$marker_mask" "$(status_marker COMPLETED 550)" "$writer"
  expect_status 200 PATCH "$course_doc" "$(course ACTIVE 600)" "$writer"
done
stamped() {
  case "$1" in
    quickMarks) field=icon ;;
    medicationRecords) field=name ;;
    *) field=notes ;;
  esac
  if [ "$1" = medicationRecords ]; then day=''; else day="\"date\":$(str 2026-10-09),"; fi
  printf '{"fields":{%s"%s":%s,"updatedAt":%s}}' "$day" "$field" "$(str "$3")" "$(int "$2")"
}
for collection in symptomMarks quickMarks diaryEntries medicationRecords; do
  newest="marks/child/$collection/newest"
  expect_status 200 PATCH "$newest" "$(stamped "$collection" 1000 parent)" parent
  expect_status 403 PATCH "$newest" "$(stamped "$collection" 900 child)" child
  expect_status 200 PATCH "$newest" "$(stamped "$collection" 1100 child)" child
  expect_status 403 PATCH "$newest" "$(stamped "$collection" 1000 parent)" parent
  expect_status 200 PATCH "$newest" "$(stamped "$collection" 1100 child)" child
  expect_status 200 PATCH "$newest" "$(stamped "$collection" 1200 parent)" parent
done
unstamped="{\"fields\":{\"date\":$(str 2026-10-09)}}"
seed 'marks/child/symptomMarks/newest-unstamped' "$unstamped"
expect_status 200 PATCH 'marks/child/symptomMarks/newest-unstamped' "$(stamped symptomMarks 5 parent)" parent
expect_status 200 PATCH 'marks/child/symptomMarks/newest-unstamped' "$unstamped" child
dose() {
  printf '{"fields":{"medicationEntryId":%s,"date":%s,"takenByUid":%s,"updatedAt":%s}}' "$(int 42)" "$(str 2026-10-09)" "$(str "$1")" "$(int "$2")"
}
expect_status 200 PATCH 'marks/child/medicationTakenLogs/newest' "$(dose parent 1000)" parent
expect_status 200 PATCH 'marks/child/medicationTakenLogs/newest' "$(dose child 900)" child

expect_status 403 PATCH "marks/owner26/medicationEntries/c1$marker_mask" "$(status_marker COMPLETED 600)" attacker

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

request_write() {
  printf '{"writes":[{"update":{"name":%s,"fields":{%s}},"currentDocument":{"exists":false}%s}]}' "$(doc_name "$1")" "$2" "${3:-}"
}
request_time=',"updateTransforms":[{"fieldPath":"timestamp","setToServerValue":"REQUEST_TIME"}]'
for requests in roleChangeRequests accountDeletionRequests; do
  expect_commit 403 asker "$(request_write "$requests/asker" "\"nickname\":$(str "$long_text")" "$request_time")"
  expect_commit 403 asker "$(request_write "$requests/asker" '"nickname":{"integerValue":"7"}' "$request_time")"
  expect_commit 403 asker "$(request_write "$requests/asker" "\"nickname\":$(str Asker),\"extra\":$(str x)" "$request_time")"
  expect_commit 403 asker "$(request_write "$requests/asker" "\"nickname\":$(str Asker),\"timestamp\":{\"timestampValue\":\"$(utc_ago 3600)\"}")"
  expect_commit 200 asker "$(request_write "$requests/asker" "\"nickname\":$(str Asker),\"avatar\":$(str fox)" "$request_time")"
done

expect_status 200 GET 'roleChangeRequests/child' '' parent
expect_status 403 PATCH 'roleChangeRequests/child' "$request_body" parent
expect_status 403 GET 'roleChangeRequests/child' '' attacker
expect_status 200 DELETE 'roleChangeRequests/child' '' parent

server_time=',"updateTransforms":[{"fieldPath":"timestamp","setToServerValue":"REQUEST_TIME"}]'
request_message_write() {
  rmw_transform="$server_time"
  if [ -n "${5:-}" ]; then rmw_transform=''; fi
  printf '{"update":{"name":%s,"fields":{"type":%s,"childUid":%s%s}}%s}' \
    "$(doc_name "$1")" "$(str "$2")" "$(str "$3")" "${4:-}" "$rmw_transform"
}
role_request_write="$(request_message_write users/parent/messages/role_request_child role_request child ",\"childNickname\":$(str Mari)")"

message_body="{\"fields\":{\"type\":$(str role_request),\"childUid\":$(str child)}}"
seed 'users/child/linkedParents/coparent' "$(link_body)"
expect_status 404 GET 'users/parent/messages/role_request_child' '' parent
expect_status 200 DELETE 'users/parent/messages/role_request_child' '' child
expect_commit 200 child "{\"writes\":[$role_request_write]}"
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
expect_commit 200 child "{\"writes\":[$role_request_write]}"
expect_commit 403 child "{\"writes\":[$role_request_write]}"

expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/fake1 removal child)]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/fake2 role_request child)]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/stranger/messages/role_request_child role_request child)]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/role_request_sibling role_request sibling)]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/del1 delete_request child)]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/delete_request_sibling delete_request sibling)]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/role_request_child2 delete_request child)]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/role_request_sibling role_request child ",\"text\":$(str x)")]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/delete_request_child delete_request child ",\"text\":$(str x)")]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/delete_request_child delete_request child ",\"childNickname\":$(str "$(head -c 101 /dev/zero | tr '\0' 'a')")")]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/delete_request_child delete_request child ',"childNickname":{"integerValue":"1"}')]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/delete_request_child delete_request child ",\"timestamp\":{\"timestampValue\":\"$(utc_ago 60)\"}" no-server-time)]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/delete_request_child delete_request child '' no-server-time)]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/delete_request_child delete_request child ",\"timestamp\":$(str now)" no-server-time)]}"
expect_commit 403 child "{\"writes\":[$(request_message_write users/parent/messages/delete_request_child delete_request child ',"childNickname":{"nullValue":null}')]}"
expect_commit 200 child "{\"writes\":[$(request_message_write users/parent/messages/delete_request_child delete_request child)]}"
expect_status 200 DELETE 'users/parent/messages/delete_request_child' '' child
expect_commit 200 child "{\"writes\":[$(request_message_write users/parent/messages/delete_request_child delete_request child ",\"childNickname\":$(str '')")]}"
expect_status 200 DELETE 'users/parent/messages/delete_request_child' '' child
expect_commit 200 child "{\"writes\":[$(request_message_write users/parent/messages/delete_request_child delete_request child ",\"childNickname\":$(str "$(head -c 100 /dev/zero | tr '\0' 'a')")")]}"

child_message_write() {
  cmw_transform="$server_time"
  if [ -n "${4:-}" ]; then cmw_transform=''; fi
  printf '{"update":{"name":%s,"fields":{"type":%s%s}}%s}' "$(doc_name "$1")" "$(str "$2")" "${3:-}" "$cmw_transform"
}
expect_commit 200 parent "{\"writes\":[$(child_message_write users/child/messages/RoleDenied0000000001 role_denied)]}"
expect_status 403 PATCH 'users/child/messages/fake3' "$message_body" parent
expect_commit 403 attacker "{\"writes\":[$(child_message_write users/child/messages/RoleDenied0000000002 role_denied)]}"
expect_commit 403 parent "{\"writes\":[$(child_message_write users/child/messages/RoleDenied0000000008 child_deletion_approved)]}"
expect_commit 403 parent "{\"writes\":[$(child_message_write users/child/messages/RoleDenied0000000009 role_request)]}"
expect_commit 403 parent "{\"writes\":[$(child_message_write users/child/messages/RoleDenied0000000010 role_denied ",\"timestamp\":$(str now)" no-server-time)]}"
expect_commit 403 parent "{\"writes\":[$(child_message_write users/child/messages/RoleDenied0000000003 role_denied ",\"text\":$(str x)")]}"
expect_commit 403 parent "{\"writes\":[$(child_message_write users/child/messages/RoleDenied0000000004 role_denied ",\"timestamp\":{\"timestampValue\":\"$(utc_ago 60)\"}" no-server-time)]}"
expect_commit 403 parent "{\"writes\":[$(child_message_write users/child/messages/RoleDenied0000000005 role_denied '' no-server-time)]}"
expect_commit 403 parent "{\"writes\":[$(child_message_write "users/child/messages/$(head -c 200 /dev/zero | tr '\0' 'a')" role_denied)]}"
expect_commit 403 parent "{\"writes\":[$(child_message_write users/child/messages/RoleDenied000000006 role_denied)]}"
expect_commit 403 parent "{\"writes\":[$(child_message_write users/child/messages/RoleDenied_000000007 role_denied)]}"
expect_commit 403 parent "{\"writes\":[$(child_message_write users/child/messages/removal_coparent removal)]}"
expect_commit 403 parent "{\"writes\":[$(child_message_write users/child/messages/removal_parent role_denied)]}"

seed 'roleChangeRequests/child' "{\"fields\":{\"nickname\":$(str Kid)}}"
seed 'users/coparent/messages/role_request_child' "$message_body"
expect_commit 200 parent "{\"writes\":[{\"delete\":$(doc_name users/child/linkedParents/coparent)},{\"delete\":$(doc_name roleChangeRequests/child)},{\"delete\":$(doc_name users/coparent/messages/role_request_child)}]}"
expect_status 404 GET 'users/coparent/messages/role_request_child' '' coparent

seed 'users/kid9/profile/data' "{\"fields\":{\"nickname\":$(str Kid9)}}"
seed 'users/kid9/linkedParents/pa' "{\"fields\":{\"nickname\":$(str Pa)}}"
seed 'users/kid9/linkedParents/pb' "{\"fields\":{\"nickname\":$(str Pb)}}"
seed 'users/pa/linkedChildren/kid9' "{\"fields\":{\"nickname\":$(str Kid9)}}"
seed 'users/pb/linkedChildren/kid9' "{\"fields\":{\"nickname\":$(str Kid9)}}"

approved_write() {
  request_message_write "$1" child_deletion_approved "$2" ",\"childNickname\":$(str Kid9)${3:-}" "${4:-}"
}
approved_commit() {
  printf '{"writes":[%s]}' "$(approved_write "$@")"
}

expect_commit 200 kid9 "{\"writes\":[$(request_message_write users/pa/messages/delete_request_kid9 delete_request kid9 ",\"childNickname\":$(str Kid9)")]}"
expect_commit 200 kid9 "{\"writes\":[$(request_message_write users/pb/messages/delete_request_kid9 delete_request kid9 ",\"childNickname\":$(str Kid9)")]}"

expect_commit 403 pa "$(approved_commit users/pb/messages/child_deletion_approved_kid9 kid9)"

seed 'accountDeletionRequests/kid9' "{\"fields\":{\"nickname\":$(str Kid9)}}"
expect_commit 403 attacker "$(approved_commit users/pb/messages/child_deletion_approved_kid9 kid9)"
expect_commit 403 pa "$(approved_commit users/stranger/messages/child_deletion_approved_kid9 kid9)"
expect_commit 403 pa "$(approved_commit users/pb/messages/other kid9)"
expect_commit 403 pa "$(approved_commit users/pb/messages/child_deletion_approved_child child)"
expect_commit 403 pa "$(approved_commit users/pb/messages/child_deletion_approved_kid9 kid9 ",\"extra\":$(str x)")"
expect_commit 403 pa "{\"writes\":[$(request_message_write users/pb/messages/child_deletion_approved_kid9 child_deletion_approved kid9 ',"childNickname":{"integerValue":"1"}')]}"
expect_commit 403 pa "$(approved_commit users/pb/messages/child_deletion_approved_kid9 kid9 ",\"timestamp\":{\"timestampValue\":\"$(utc_ago 60)\"}" no-server-time)"
expect_commit 403 pa "$(approved_commit users/pb/messages/child_deletion_approved_kid9 kid9 ",\"timestamp\":$(str now)" no-server-time)"
expect_commit 403 pa "$(approved_commit users/pb/messages/child_deletion_approved_kid9 kid9 '' no-server-time)"
expect_commit 403 kid9 "$(approved_commit users/pa/messages/child_deletion_approved_kid9 kid9)"
expect_commit 200 pa "{\"writes\":[$(request_message_write users/pb/messages/child_deletion_approved_kid9 child_deletion_approved kid9)]}"
expect_status 200 DELETE 'users/pb/messages/child_deletion_approved_kid9' '' pa
seed 'users/stranger/messages/delete_request_kid9' "{\"fields\":{\"type\":$(str delete_request),\"childUid\":$(str kid9)}}"
expect_status 403 DELETE 'users/pb/messages/delete_request_kid9' '' attacker
expect_status 403 DELETE 'users/stranger/messages/delete_request_kid9' '' pa
expect_status 403 DELETE 'users/stranger/messages/delete_request_kid9' '' kid9

inactive_update() {
  printf '{"update":{"name":%s,"fields":{"isInactive":{"booleanValue":true}}},"updateMask":{"fieldPaths":["isInactive"]},"currentDocument":{"exists":true}}' "$(doc_name "$1")"
}
approval() {
  printf '%s' "{\"writes\":[
{\"update\":{\"name\":$(doc_name users/kid9/profile/data),\"fields\":{\"isInactive\":{\"booleanValue\":true},\"pendingDeletion\":{\"booleanValue\":true}}},\"updateMask\":{\"fieldPaths\":[\"isInactive\",\"pendingDeletion\"]},\"currentDocument\":{\"exists\":true}},
$(inactive_update users/pa/linkedChildren/kid9),
$(inactive_update users/pb/linkedChildren/kid9),
{\"delete\":$(doc_name accountDeletionRequests/kid9)},
$(child_message_write users/kid9/messages/Approved000000000001 delete_approved),
$1,
{\"delete\":$(doc_name users/pa/messages/delete_request_kid9)},
{\"delete\":$(doc_name users/pb/messages/delete_request_kid9)}]}"
}
expect_commit 403 pa "$(approval "$(approved_write users/pb/messages/child_deletion_approved_kid9 kid9 ",\"timestamp\":{\"timestampValue\":\"$(utc_ago 60)\"}" no-server-time)")"
expect_commit 403 pa "$(approval "$(approved_write users/pb/messages/child_deletion_approved_kid9 kid9 '' no-server-time)")"
expect_status 200 GET 'accountDeletionRequests/kid9' '' pa
expect_commit 200 pa "$(approval "$(approved_write users/pb/messages/child_deletion_approved_kid9 kid9)")"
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

seed 'users/own4/profile/data' "{\"fields\":{\"nickname\":$(str Own4),\"role\":$(str child),\"pendingDeletion\":{\"booleanValue\":true}}}"
seed 'accountDeletionRequests/own4' "{\"fields\":{\"nickname\":$(str Own4)}}"
expect_commit 403 stranger "{\"writes\":[
{\"update\":{\"name\":$(doc_name users/own4/profile/data),\"fields\":{\"pendingDeletion\":{\"booleanValue\":false}}},\"updateMask\":{\"fieldPaths\":[\"pendingDeletion\"]},\"currentDocument\":{\"exists\":true}},
{\"delete\":$(doc_name accountDeletionRequests/own4)}]}"
expect_commit 200 own4 "{\"writes\":[
{\"update\":{\"name\":$(doc_name users/own4/profile/data),\"fields\":{\"pendingDeletion\":{\"booleanValue\":false}}},\"updateMask\":{\"fieldPaths\":[\"pendingDeletion\"]},\"currentDocument\":{\"exists\":true}},
{\"delete\":$(doc_name accountDeletionRequests/own4)}]}"
expect_status 404 GET 'accountDeletionRequests/own4' '' admin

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
$(child_message_write users/kid5/messages/Approved000000000005 delete_approved),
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
unlink_batch() {
  printf '%s' "{\"writes\":[
{\"delete\":$(doc_name users/p8/linkedChildren/kid8)},
{\"delete\":$(doc_name users/kid8/linkedParents/p8)},
$(child_message_write "users/kid8/messages/$1" removal)]}"
}
expect_commit 200 p8 "$(unlink_batch Removal0000000000008)"
expect_status 404 GET 'users/kid8/linkedParents/p8' '' kid8
seed 'users/p8/linkedChildren/kid8' "{\"fields\":{\"nickname\":$(str Kid8)}}"
expect_commit 403 p8 "$(unlink_batch Removal0000000000009)"
expect_commit 200 p8 "{\"writes\":[
{\"delete\":$(doc_name users/p8/linkedChildren/kid8)},
{\"delete\":$(doc_name users/kid8/linkedParents/p8)}]}"
seed 'accountDeletionRequests/kid8' "{\"fields\":{\"nickname\":$(str Kid8)}}"
expect_status 403 GET 'users/p8/linkedChildren/kid8' '' p8x
expect_status 403 GET 'users/q1/linkedChildren/kid8' '' p8

for k in kid9 kid10 kid11; do
  seed "users/$k/profile/data" "{\"fields\":{\"nickname\":$(str "$k")}}"
  seed "users/$k/linkedParents/p9" "{\"fields\":{\"nickname\":$(str P9)}}"
  seed "users/p9/linkedChildren/$k" "{\"fields\":{\"nickname\":$(str "$k")}}"
done
deletion_batch() {
  printf '%s' "{\"writes\":[
{\"delete\":$(doc_name "users/p9/linkedChildren/$1")},
{\"delete\":$(doc_name "users/$1/linkedParents/p9")}$2]}"
}
removal_write() {
  printf '%s' ",
$(child_message_write "users/$1/messages/removal_p9" removal)"
}
expect_commit 200 p9 "$(deletion_batch kid9 "$(removal_write kid9)")"
expect_commit 200 p9 "$(deletion_batch kid10 "$(removal_write kid10)")"
expect_status 404 GET 'users/kid9/linkedParents/p9' '' kid9
expect_status 200 GET 'users/kid10/messages/removal_p9' '' kid10
seed 'users/kid11/messages/removal_p9' "{\"fields\":{\"type\":$(str removal)}}"
expect_commit 403 p9 "$(deletion_batch kid11 "$(removal_write kid11)")"
expect_commit 200 p9 "$(deletion_batch kid11 '')"

echo "Firestore emulator rule checks passed."
