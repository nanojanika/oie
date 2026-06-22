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

http_status() {
  method="$1"
  document_path="$2"
  body="${3:-}"

  if [ -n "$body" ]; then
    curl -sS -o "$tmp_file" -w '%{http_code}' \
      -X "$method" \
      -H 'Content-Type: application/json' \
      --data "$body" \
      "$base_url/$document_path"
  else
    curl -sS -o "$tmp_file" -w '%{http_code}' \
      -X "$method" \
      "$base_url/$document_path"
  fi
}

expect_status() {
  expected="$1"
  method="$2"
  document_path="$3"
  body="${4:-}"
  actual="$(http_status "$method" "$document_path" "$body")"

  if [ "$actual" != "$expected" ]; then
    echo "Expected $method $document_path to return $expected, got $actual" >&2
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

echo "Firestore emulator rule checks passed."
