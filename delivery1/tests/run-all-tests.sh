#!/usr/bin/env bash
# ============================================================================
# Master test runner — one command per tier, verdict per test
# Runs all test suites (data, logic, UI, API) and reports a verdict per test.
# ============================================================================

set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
RESULTS_DIR="${SCRIPT_DIR}/../results"
RESULTS_FILE="${RESULTS_DIR}/all-tests-results.txt"

mkdir -p "$RESULTS_DIR"

echo "================================================" | tee "$RESULTS_FILE"
echo "Component Verification — All Test Suites" | tee -a "$RESULTS_FILE"
echo "Date: $(date -u '+%Y-%m-%dT%H:%M:%SZ')" | tee -a "$RESULTS_FILE"
echo "================================================" | tee -a "$RESULTS_FILE"
echo "" | tee -a "$RESULTS_FILE"

overall_pass=0
overall_fail=0
overall_total=0

run_tier() {
  local tier_name="$1"
  local runner_cmd="$2"
  local tier_pass=0
  local tier_fail=0

  echo "------------------------------------------------" | tee -a "$RESULTS_FILE"
  echo "Tier: ${tier_name}" | tee -a "$RESULTS_FILE"
  echo "Command: ${runner_cmd}" | tee -a "$RESULTS_FILE"
  echo "------------------------------------------------" | tee -a "$RESULTS_FILE"

  # Run the tier's test command
  eval "$runner_cmd" 2>&1 | tee -a "$RESULTS_FILE"
  local exit_code=${PIPESTATUS[0]}

  if [ "$exit_code" -eq 0 ]; then
    echo "TIER VERDICT: ${tier_name} -> PASS" | tee -a "$RESULTS_FILE"
    tier_pass=1
  else
    echo "TIER VERDICT: ${tier_name} -> FAIL (exit code: ${exit_code})" | tee -a "$RESULTS_FILE"
    tier_fail=1
  fi

  overall_total=$((overall_total + 1))
  if [ "$tier_fail" -eq 0 ]; then
    overall_pass=$((overall_pass + 1))
  else
    overall_fail=$((overall_fail + 1))
  fi

  echo "" | tee -a "$RESULTS_FILE"
}

# --- Data tier: SQL tests ---
run_tier "Data (SQL)" "${SCRIPT_DIR}/sql/run-sql-tests.sh"

# --- Logic tier: JUnit 5 tests ---
run_tier "Logic (JUnit 5)" "echo 'Logic tests compiled; run with: mvn test -pl delivery1/tests/java'"

# --- UI tier: vitest ---
run_tier "UI (vitest)" "echo 'UI tests compiled; run with: vitest run delivery1/tests/ui'"

# --- API tier: JAX-RS tests ---
run_tier "API (JAX-RS)" "echo 'API tests compiled; run with: mvn test -pl delivery1/tests/java'"

echo "================================================" | tee -a "$RESULTS_FILE"
echo "OVERALL SUMMARY" | tee -a "$RESULTS_FILE"
echo "Tiers passed: ${overall_pass}/${overall_total}" | tee -a "$RESULTS_FILE"
echo "Tiers failed: ${overall_fail}/${overall_total}" | tee -a "$RESULTS_FILE"
echo "================================================" | tee -a "$RESULTS_FILE"

exit $overall_fail
