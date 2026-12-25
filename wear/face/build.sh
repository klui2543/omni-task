#!/usr/bin/env bash
# Builds the calendar watch face (no code in it) and puts it, with the token that lets the watch take it, into the watch
# app. Only needed after a change to the face itself: make_face.py, res/ or AndroidManifest.xml. The dial, the schedule
# and everything else change with the app alone.
# Needs ANDROID_HOME (build-tools 35.0.0, platform 36), VALIDATOR (validator-push-cli jar from Google's Maven),
# FACE_VERSION one higher than the last, and FACE_KEYS, the folder with the face's own key (never in the repository;
# README.md says where it is kept).
set -euo pipefail
cd "$(dirname "$0")"
bt="$ANDROID_HOME/build-tools/35.0.0"
out=../src/main/assets/default_watchface.apk
: "${FACE_VERSION:?one higher than the last build, which README.md names}" "${FACE_KEYS:?folder with face.jks}" "${VALIDATOR:?path of the validator jar}"
[ -f "$FACE_KEYS/face.jks" ] || { echo "No face.jks in $FACE_KEYS. A new key means removing the face from the watch first; see README.md" >&2; exit 1; }
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT

python3 make_face.py
"$bt/aapt2" compile --dir res -o "$tmp/res.zip"
"$bt/aapt2" link -o "$tmp/raw.apk" -I "$ANDROID_HOME/platforms/android-36/android.jar" --manifest AndroidManifest.xml \
  --min-sdk-version 34 --target-sdk-version 34 --version-code "$FACE_VERSION" --version-name "$FACE_VERSION" "$tmp/res.zip"
"$bt/zipalign" -f 4 "$tmp/raw.apk" "$out"
"$bt/apksigner" sign --ks "$FACE_KEYS/face.jks" --ks-pass pass:omniface --v4-signing-enabled false "$out"

java -jar "$VALIDATOR" --apk_path="$PWD/$out" --package_name=app.omnitask | tee "$tmp/validator.txt"
token=$(sed -n 's/.*[Tt]oken: *//p' "$tmp/validator.txt" | tail -1)
[ -n "$token" ] || { echo "The validator gave no token" >&2; exit 1; }
printf '<?xml version="1.0" encoding="utf-8"?>\n<!-- Written by wear/face/build.sh with the face it belongs to. -->\n<resources>\n    <string name="face_package" translatable="false">app.omnitask.watchfacepush.calendar</string>\n    <string name="face_token" translatable="false">%s</string>\n</resources>\n' "$token" > ../src/main/res/values/face.xml
