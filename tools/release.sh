#!/bin/sh
# Builds the signed release bundle for Google Play and the signed GitHub APK on the build VM (ssh host "compute") into dist/.
# The upload key (ARCHITECTURE.md, Release signing) is copied to the VM only for the build and removed afterwards with the VM folder.
set -e
root=$(cd "$(dirname "$0")/.." && pwd)
props=${KINN_UPLOAD_PROPERTIES:-$HOME/.android/kinn-upload.properties}
if [ ! -f "$props" ]; then
    echo "No upload key settings at $props. Create the upload key first: ARCHITECTURE.md, Release signing." >&2
    exit 1
fi
store=$(sed -n 's/^storeFile=//p' "$props")
case $store in /*) ;; *) store=$(dirname "$props")/$store ;; esac
if [ ! -f "$store" ]; then
    echo "Upload keystore $store (storeFile in $props) not found." >&2
    exit 1
fi

dir=build/$(basename "$root")
key=$dir-key
trap 'ssh compute "rm -rf ~/$dir ~/$key"' EXIT
ssh compute "mkdir -p ~/$dir && rm -rf ~/$key && mkdir -m 700 ~/$key"
# Secrets go through stdin, so they never appear in a command line or the output.
ssh compute "umask 077 && cat > ~/$key/upload.jks" < "$store"
sed 's/^storeFile=.*/storeFile=upload.jks/' "$props" | ssh compute "umask 077 && cat > ~/$key/upload.properties"
rsync -a --delete --exclude .git --exclude build --exclude .gradle --exclude .claude --exclude dist "$root/" "compute:$dir/"
ssh compute "cd ~/$dir && echo sdk.dir=\$HOME/android-sdk > local.properties && KINN_UPLOAD_PROPERTIES=\$HOME/$key/upload.properties ./gradlew -q --console=plain bundlePlayRelease assembleGithubRelease"

# Fails on a missing or broken signature, so an unsigned build never reaches dist/.
ssh compute "cd ~/$dir/app/build/outputs && jarsigner -verify bundle/playRelease/app-play-release.aab > /dev/null && ~/android-sdk/build-tools/*/apksigner -J-enable-native-access=ALL-UNNAMED verify apk/github/release/app-github-release.apk && echo 'Upload certificate (Play Console, App integrity, should show the same SHA-256):' && keytool -printcert -jarfile bundle/playRelease/app-play-release.aab | grep SHA256"
mkdir -p "$root/dist"
scp -q "compute:$dir/app/build/outputs/bundle/playRelease/app-play-release.aab" "$root/dist/kinn-play-release.aab"
scp -q "compute:$dir/app/build/outputs/apk/github/release/app-github-release.apk" "$root/dist/kinn-github-release.apk"
ls -l "$root/dist"/kinn-*-release.*
