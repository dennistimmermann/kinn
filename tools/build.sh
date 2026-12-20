#!/bin/sh
# Builds debug APKs (app, probe, instrumentation test) on the build VM (ssh host "compute") and copies them to dist/; the VM folder is removed afterwards.
# Signing uses this Mac's ~/.android/debug.keystore so updates install over earlier builds.
set -e
root=$(cd "$(dirname "$0")/.." && pwd)
# One VM folder per checkout, so worktrees can build in parallel.
dir=build/$(basename "$root")
trap 'ssh compute "rm -rf ~/$dir"' EXIT
ssh compute "mkdir -p ~/.android ~/$dir"
scp -q ~/.android/debug.keystore compute:.android/debug.keystore
rsync -a --delete --exclude .git --exclude build --exclude .gradle --exclude .claude --exclude dist "$root/" "compute:$dir/"
ssh compute "cd ~/$dir && echo sdk.dir=\$HOME/android-sdk > local.properties && ./gradlew -q --console=plain assembleDebug assembleDebugAndroidTest"
mkdir -p "$root/dist"
scp -q "compute:$dir/app/build/outputs/apk/debug/app-debug.apk" "$root/dist/chin-debug.apk"
scp -q "compute:$dir/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk" "$root/dist/chin-test-debug.apk"
scp -q "compute:$dir/probe/build/outputs/apk/debug/probe-debug.apk" "$root/dist/chin-probe-debug.apk"
ls -l "$root/dist"
