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
  TEST_RUNNER_HAFX_PICTURES="$pictures/$1" xcodebuild test-without-building -xctestrun "$run" -destination "id=$id" \
    2>&1 | grep -vE '^\s*$|IDETestOperationsObserver' > "$pictures/$1/log.txt"
  local result=${PIPESTATUS[0]}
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
