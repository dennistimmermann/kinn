#!/bin/sh
# Builds debug APKs (app's play and github flavors, probe, instrumentation test against github) on the build VM (ssh host "compute") and copies them to dist/; the VM folder is removed afterwards.
# Signing uses this Mac's ~/.android/debug.keystore so updates install over earlier builds.
set -e
root=$(cd "$(dirname "$0")/.." && pwd)
# One VM folder per checkout, so worktrees can build in parallel.
dir=build/$(basename "$root")
trap 'ssh compute "rm -rf ~/$dir"' EXIT
ssh compute "mkdir -p ~/.android ~/$dir"
scp -q ~/.android/debug.keystore compute:.android/debug.keystore
rsync -a --delete --exclude .git --exclude build --exclude .gradle --exclude .claude --exclude dist "$root/" "compute:$dir/"
ssh compute "cd ~/$dir && echo sdk.dir=\$HOME/android-sdk > local.properties && ./gradlew -q --console=plain assembleDebug assembleGithubDebugAndroidTest"
mkdir -p "$root/dist"
for store in play github; do
    scp -q "compute:$dir/app/build/outputs/apk/$store/debug/app-$store-debug.apk" "$root/dist/kinn-$store-debug.apk"
done
scp -q "compute:$dir/app/build/outputs/apk/androidTest/github/debug/app-github-debug-androidTest.apk" "$root/dist/kinn-test-debug.apk"
scp -q "compute:$dir/probe/build/outputs/apk/debug/probe-debug.apk" "$root/dist/kinn-probe-debug.apk"
ls -l "$root/dist"
