#!/bin/sh
# Builds debug APKs on the build VM (ssh host "compute") and copies them to dist/.
# Signing uses this Mac's ~/.android/debug.keystore so updates install over earlier builds.
set -e
root=$(cd "$(dirname "$0")/.." && pwd)
ssh compute 'mkdir -p ~/.android ~/build/chin'
scp -q ~/.android/debug.keystore compute:.android/debug.keystore
rsync -a --delete --exclude .git --exclude build --exclude .gradle --exclude .claude --exclude dist "$root/" compute:build/chin/
ssh compute 'cd ~/build/chin && echo sdk.dir=$HOME/android-sdk > local.properties && ./gradlew -q --console=plain assembleDebug'
mkdir -p "$root/dist"
scp -q compute:build/chin/app/build/outputs/apk/debug/app-debug.apk "$root/dist/chin-debug.apk"
scp -q compute:build/chin/probe/build/outputs/apk/debug/probe-debug.apk "$root/dist/chin-probe-debug.apk"
[ "$1" = "--clean" ] && ssh compute 'rm -rf ~/build/chin'
ls -l "$root/dist"
