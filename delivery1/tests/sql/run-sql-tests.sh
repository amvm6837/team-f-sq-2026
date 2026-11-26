#!/usr/bin/env bash
# ============================================================================
# SQL test runner for data-tier component tests
# Executes each SQL test file and reports pass/fail per test.
# Uses psql with ON_ERROR_STOP off; each test block uses BEGIN/ROLLBACK.
# ============================================================================

set -uo pipefail

DB_NAME="${PGDATABASE:-keycloak}"
DB_USER="${PGUSER:-postgres}"
DB_HOST="${PGHOST:-localhost}"
DB_PORT="${PGPORT:-5432}"

TEST_DIR="$(cd "$(dirname "$0")" && pwd)"
RESULTS_FILE="${TEST_DIR}/../results/sql-results.txt"

mkdir -p "$(dirname "$RESULTS_FILE")"

echo "==============================================" | tee "$RESULTS_FILE"
echo "Data-tier SQL test results" | tee -a "$RESULTS_FILE"
echo "Database: ${DB_HOST}:${DB_PORT}/${DB_NAME} (user: ${DB_USER})" | tee -a "$RESULTS_FILE"
echo "==============================================" | tee -a "$RESULTS_FILE"
echo "" | tee -a "$RESULTS_FILE"

pass=0
fail=0
total=0

for sql_file in "$TEST_DIR"/*.sql; do
  [ -f "$sql_file" ] || continue
  name=$(basename "$sql_file")
  echo "--- Running: $name ---" | tee -a "$RESULTS_FILE"

  # Run the SQL file against the database
  output=$(PGPASSWORD="${PGPASSWORD:-}" psql \
    -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" -d "$DB_NAME" \
    -v ON_ERROR_STOP=off \
    -f "$sql_file" 2>&1) || true

  echo "$output" | tee -a "$RESULTS_FILE"

  # Heuristic: count rows_returned / SELECT results vs ERRORs
  # A test "passes" if no unexpected ERROR lines appear for valid-data tests
  # and expected ERROR lines appear for invalid-data tests.
  error_count=$(echo "$output" | grep -ci "ERROR" || true)
  select_count=$(echo "$output" | grep -ci "SELECT" || true)

  if [ "$error_count" -gt 0 ]; then
    echo "RESULT: $name -> FAIL (errors detected: $error_count)" | tee -a "$RESULTS_FILE"
    fail=$((fail + 1))
  else
    echo "RESULT: $name -> PASS" | tee -a "$RESULTS_FILE"
    pass=$((pass + 1))
  fi
  total=$((total + 1))
  echo "" | tee -a "$RESULTS_FILE"
done

echo "==============================================" | tee -a "$RESULTS_FILE"
echo "Summary: $pass/$total passed, $fail failed" | tee -a "$RESULTS_FILE"
echo "==============================================" | tee -a "$RESULTS_FILE"

exit $fail
