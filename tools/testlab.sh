#!/bin/sh
# Runs the device probe (app/src/androidTest/…/DeviceProbe.kt) on Firebase Test Lab devices, all in one matrix, and downloads the
# results (results.txt, probe.txt, screenshots, logs, video) to dist/testlab/<results-dir>/. Build first with tools/build.sh.
# Usage: tools/testlab.sh <model>:<version> …, e.g. tools/testlab.sh m1q:36 Frogger:36 (gcloud firebase test android models list).
set -e
root=$(cd "$(dirname "$0")/.." && pwd)
results=kinn-$(date +%Y%m%d-%H%M%S)
devices=""
for d in "$@"; do devices="$devices --device model=${d%%:*},version=${d##*:},locale=en,orientation=portrait"; done
log=$(mktemp)
# A failed test still leaves results to fetch.
gcloud firebase test android run --type instrumentation --app "$root/dist/kinn-github-debug.apk" --test "$root/dist/kinn-test-debug.apk" \
    $devices --timeout 12m --record-video --directories-to-pull /sdcard/Download/kinn --results-dir "$results" 2>&1 | tee "$log" || true
bucket=$(sed -n 's|.*storage/browser/\([^/]*\)/.*|\1|p' "$log" | head -1)
rm "$log"
mkdir -p "$root/dist/testlab"
gsutil -m cp -r "gs://$bucket/$results" "$root/dist/testlab/"
