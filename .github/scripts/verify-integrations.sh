#!/usr/bin/env bash
set -euo pipefail

# Run from apps/integrations/calendar-integration-service.
# Maven -U also retries downloads previously cached as failed (.lastUpdated).
log=$(mktemp)
trap 'rm -f "$log"' EXIT
for attempt in 1 2 3; do
  status=0
  bash ./mvnw -B -ntp -U verify 2>&1 | tee "$log" || status=$?
  if [ "$status" -eq 0 ]; then
    exit 0
  fi
  # Compilation and test failures should fail immediately.
  if [ "$attempt" -eq 3 ] || ! grep -Eq '(^|[^0-9])429([^0-9]|$)' "$log"; then
    exit "$status"
  fi
  delay=$((attempt * 30))
  echo "Maven repository rate limit (429); retrying in ${delay}s (attempt $((attempt + 1))/3)."
  sleep "$delay"
done