#!/bin/bash
# Runs the first-run UI tests on a fresh iPhone 12 mini (the smallest screen it is made for) and a fresh iPad.
#   tools/ci/ios-walkthrough.sh DERIVED_DATA PICTURES
set -euo pipefail
derived="$1"
pictures="$(mkdir -p "$2" && cd "$2" && pwd)"
run="$(find "$derived/Build/Products" -name '*.xctestrun' | head -1)"
runtime="$(xcrun simctl list runtimes -j | python3 -c '
import json, sys
found = [r for r in json.load(sys.stdin)["runtimes"] if r["isAvailable"] and r["platform"] == "iOS"]
print(max(found, key=lambda r: [int(n) for n in r["version"].split(".")])["identifier"])')"
echo "Simulators run $runtime"

walk() { # name, device type
  local id
  id="$(xcrun simctl create "hafx-$1" "com.apple.CoreSimulator.SimDeviceType.$2" "$runtime")"
  xcrun simctl bootstatus "$id" -b > /dev/null
  mkdir -p "$pictures/$1"
  # TEST_RUNNER_ variables reach the test process without their prefix.
  # On a slow Mac the first simulator can be booted before its accessibility service is, and then the test runner
  # gives up without starting a single test. Only that is tried again: a test that ran and failed stays failed.
  local result tries=0
  while true; do
    result=0
    TEST_RUNNER_HAFX_PICTURES="$pictures/$1" xcodebuild test-without-building -xctestrun "$run" -destination "id=$id" \
      > "$pictures/$1/all.txt" 2>&1 || result=$?
    grep -vE '^\s*$|IDETestOperationsObserver' "$pictures/$1/all.txt" > "$pictures/$1/log.txt" || true
    rm "$pictures/$1/all.txt"
    tries=$((tries + 1))
    if [ "$result" = 0 ] || [ "$tries" -ge 3 ] || grep -qE "Test Case .* started" "$pictures/$1/log.txt" ||
      ! grep -q "failed to initialize for UI testing" "$pictures/$1/log.txt"; then break; fi
    echo "The test runner never started on $1; trying again"
    sleep 60
  done
  tail -40 "$pictures/$1/log.txt"
  # The end of the log is the last test; what failed may be the first.
  grep -E "error: |Test Case .* (passed|failed)" "$pictures/$1/log.txt" || true
  xcrun simctl shutdown "$id"
  xcrun simctl delete "$id"
  return "$result"
}

failed=0
walk iphone iPhone-12-mini || failed=1
walk ipad "${HAFX_IPAD:-iPad-Air-11-inch-M2}" || failed=1
exit "$failed"
