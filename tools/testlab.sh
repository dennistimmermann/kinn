#!/bin/sh
# Runs the device probe (app/src/androidTest/…/DeviceProbe.kt) on one Firebase Test Lab device and downloads the results
# (probe files, video, logs) to dist/testlab/<results-dir>/. Build first with tools/build.sh.
# Usage: tools/testlab.sh <model> <version>, e.g. tools/testlab.sh a16x 36 (gcloud firebase test android models list).
set -e
root=$(cd "$(dirname "$0")/.." && pwd)
results=kinn-$(date +%Y%m%d-%H%M%S)
log=$(mktemp)
# A failed test still leaves results to fetch.
gcloud firebase test android run --type instrumentation --app "$root/dist/kinn-github-debug.apk" --test "$root/dist/chin-test-debug.apk" \
    --device "model=$1,version=$2,locale=en,orientation=portrait" --timeout 5m --record-video \
    --directories-to-pull /sdcard/Download/kinn --results-dir "$results" 2>&1 | tee "$log" || true
bucket=$(sed -n 's|.*storage/browser/\([^/]*\)/.*|\1|p' "$log" | head -1)
rm "$log"
mkdir -p "$root/dist/testlab"
gsutil -m cp -r "gs://$bucket/$results" "$root/dist/testlab/"
