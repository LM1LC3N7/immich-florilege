#!/usr/bin/env bash
# Runs ./gradlew with the given arguments, and runs it again (up to 5 times, 30 s,
# 1, 2 then 4 minutes apart: shorter waits were not always enough) only when
# Maven Central refused to serve dependencies with "429 Too Many Requests": GitHub runners share IP addresses and get rate
# limited now and then. Any other failure (tests, lint, compilation) fails at
# once, never retried.
set -uo pipefail

log="$(mktemp)"
trap 'rm -f "$log"' EXIT

for attempt in 1 2 3 4 5; do
  if ./gradlew --no-daemon "$@" 2>&1 | tee "$log"; then
    exit 0
  fi
  if ! grep -q "Received status code 429" "$log" || [ "$attempt" -eq 5 ]; then
    exit 1
  fi
  delay=$((30 * 2 ** (attempt - 1)))
  echo "::warning::Maven repository rate limit (HTTP 429), attempt $attempt failed; retrying in ${delay} s"
  sleep "$delay"
done
