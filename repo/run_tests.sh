#!/usr/bin/env bash
# run_tests.sh — source of truth for every test suite.
# Runs entirely in Docker. No host dependencies other than Docker + Compose.
#
# Suites:
#   1. Backend unit + integration tests (JUnit 5 + Mockito + Testcontainers
#      + Spring Boot web-slice).                      JaCoCo >= 90%
#   2. Frontend component tests (Karma + Jasmine).    Karma >= 90%
#   3. API tests (JUnit 5 + RestAssured) against the packaged JAR.
#   4. Browser E2E (Playwright) driving the real SPA + API.
#
# Fails fast on the first suite failure. Prints a coverage summary at the
# end. The 90% coverage gates are enforced by `mvn verify` (JaCoCo check)
# and Karma's coverage check — the harness does NOT need to assert percent.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

COMPOSE="docker compose"
if ! $COMPOSE version >/dev/null 2>&1; then
  COMPOSE="docker-compose"
fi

teardown() {
  echo ""
  echo "=== Tearing down docker environment ==="
  $COMPOSE down -v --remove-orphans >/dev/null 2>&1 || true
}
trap teardown EXIT

BACKEND_COVERAGE="n/a"
FRONTEND_COVERAGE="n/a"
E2E_STATUS="n/a"
API_STATUS="n/a"

echo "=== [1/4] Backend unit + integration tests ==="
# mvn verify runs test + jacoco:report + jacoco:check, so the 90% gate fails
# the build if crossed. The `frontend` Maven profile is OFF here — Node/npm
# only run during packaging of the deployable JAR.
$COMPOSE run --rm backend-tests mvn -B -U verify
BACKEND_REPORT="backend/target/site/jacoco/jacoco.csv"
if [[ -f "$BACKEND_REPORT" ]]; then
  BACKEND_COVERAGE=$(awk -F',' 'NR>1 { miss += $4; cov += $5 } END { if (miss+cov == 0) print "n/a"; else printf "%.2f%%\n", (cov / (miss + cov)) * 100 }' "$BACKEND_REPORT")
  echo "  backend instruction coverage: $BACKEND_COVERAGE"
fi

echo ""
echo "=== [2/4] Frontend component tests (Karma + Jasmine) ==="
# Compose default: `sh -c "npm install && npm test"` — idempotent on the
# named node_modules volume.
$COMPOSE run --rm frontend-tests
FRONTEND_REPORT="frontend/coverage/lcov.info"
if [[ -f "$FRONTEND_REPORT" ]]; then
  FRONTEND_COVERAGE=$(awk '/^LF:/ { lf += $0+0 } /^LH:/ { lh += $0+0 } END { if (lf == 0) print "n/a"; else printf "%.2f%%\n", (lh / lf) * 100 }' FS=":" "$FRONTEND_REPORT")
  echo "  frontend line coverage: $FRONTEND_COVERAGE"
fi

echo ""
echo "=== [3/4] API tests (JUnit 5 + RestAssured) vs packaged JAR ==="
$COMPOSE up -d db
$COMPOSE up -d --build api
echo "  waiting for api health..."
for i in $(seq 1 60); do
  if $COMPOSE ps api | grep -q "healthy"; then
    echo "  api healthy."
    break
  fi
  sleep 2
done
if $COMPOSE run --rm api-tests mvn -B -U test; then
  API_STATUS="green"
else
  API_STATUS="red"
  echo "API suite failed."
  exit 1
fi
# Intentionally no coverage gate here — see COVERAGE.md. Real backend
# coverage lives in the backend module (90% JaCoCo enforced above).

echo ""
echo "=== [4/4] Browser E2E (Playwright) vs real SPA + API ==="
# The `api` service from the previous stage is still running and healthy.
# Playwright runs inside the official pinned image which bundles Chromium.
if $COMPOSE run --rm e2e-tests; then
  E2E_STATUS="green"
else
  E2E_STATUS="red"
  echo "Playwright E2E failed."
  exit 1
fi

echo ""
echo "=========================================="
echo "  COVERAGE & TEST SUMMARY"
echo "  backend coverage : $BACKEND_COVERAGE (gate: 90% enforced)"
echo "  frontend coverage: $FRONTEND_COVERAGE (gate: 90% enforced)"
echo "  api suite        : $API_STATUS  (pass/fail — real-HTTP against JAR)"
echo "  e2e ui suite     : $E2E_STATUS  (pass/fail — Playwright vs SPA)"
echo "=========================================="
echo "All suites green."
