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
  actual="$(http_status "$method" "$document_path" "$body" "$uid")"

  if [ "$actual" != "$expected" ]; then
    echo "Expected $method $document_path as '${uid:-anonymous}' to return $expected, got $actual" >&2
    cat "$tmp_file" >&2
    exit 1
  fi
}

expect_allowed_read() {
  document_path="$1"
  actual="$(http_status GET "$document_path")"

  case "$actual" in
    200|404) ;;
    *)
      echo "Expected public read for $document_path to be allowed, got $actual" >&2
      cat "$tmp_file" >&2
      exit 1
      ;;
  esac
}

seed() {
  expect_status 200 PATCH "$1" "$2" admin
}

str() {
  printf '{"stringValue":"%s"}' "$1"
}

forecast_body='{"fields":{"schemaVersion":{"integerValue":"1"}}}'
private_body='{"fields":{"nickname":{"stringValue":"Test"}}}'

expect_allowed_read 'oieForecasts/tallinn'
expect_allowed_read 'oieForecastCatalog/locations'

expect_status 403 PATCH 'oieForecasts/tallinn' "$forecast_body"
expect_status 403 PATCH 'oieForecastCatalog/locations' "$forecast_body"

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

echo "Firestore emulator rule checks passed."
