#!/usr/bin/env bash
# Runs ./gradlew with the given arguments. Maven Central sometimes answers the shared CI machines
# with "429 Too Many Requests" (during dependency resolution, or while Robolectric fetches its
# Android jars in the middle of the tests). Only such download failures are retried, after a pause;
# any other failure, such as a failing test or a compile error, ends the run at once.
set -uo pipefail
LOG="$(mktemp)"
for attempt in 1 2 3 4; do
  ./gradlew "$@" 2>&1 | tee "$LOG"
  status=${PIPESTATUS[0]}
  if [ "$status" -eq 0 ]; then exit 0; fi
  grep -E "Too Many Requests|status code 429|Could not (GET|download|resolve)|MavenArtifactFetcher" "$LOG" > "$LOG.net" || true
  if [ ! -s "$LOG.net" ] || [ "$attempt" -eq 4 ]; then exit "$status"; fi
  echo "::warning::Download failure on attempt $attempt, retrying in $((attempt * 60)) s"
  sleep $((attempt * 60))
done
