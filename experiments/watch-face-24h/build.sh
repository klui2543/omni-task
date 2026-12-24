#!/usr/bin/env bash
# Builds the test: the watch face APK (no code), its Watch Face Push token, then the app that carries it.
# Needs ANDROID_HOME with build-tools 35.0.0 and platform 36, and VALIDATOR (validator-push-cli jar from Google's Maven).
set -euo pipefail
cd "$(dirname "$0")"
bt="$ANDROID_HOME/build-tools/35.0.0"
face=app/src/main/assets/default_watchface.apk
app=app.omnitask.facetest
# The app replaces the face on the watch only when this number is higher.
export FACE_VERSION="${FACE_VERSION:?Set FACE_VERSION, one higher than the last build sent}"
mkdir -p build keys app/src/main/assets

# Watch Face Push wants the face signed with another key than the app. Both are throwaway test keys, never committed.
for k in face app; do
  [ -f "keys/$k.jks" ] || keytool -genkeypair -keystore "keys/$k.jks" -storepass facetest -keypass facetest -alias k \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Omni face test $k"
done

python3 make_face.py
"$bt/aapt2" compile --dir face/res -o build/face-res.zip
"$bt/aapt2" link -o build/face-raw.apk -I "$ANDROID_HOME/platforms/android-36/android.jar" --manifest face/AndroidManifest.xml \
  --min-sdk-version 34 --target-sdk-version 34 --version-code "$FACE_VERSION" --version-name "$FACE_VERSION" build/face-res.zip
"$bt/zipalign" -f 4 build/face-raw.apk "$face"
"$bt/apksigner" sign --ks keys/face.jks --ks-pass pass:facetest --v4-signing-enabled false "$face"

java -jar "$VALIDATOR" --apk_path="$PWD/$face" --package_name="$app" | tee build/validator.txt
token=$(sed -n 's/.*[Tt]oken: *//p' build/validator.txt | tail -1)
[ -n "$token" ] || { echo "The validator gave no token" >&2; exit 1; }
printf '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <string name="face_token" translatable="false">%s</string>\n</resources>\n' "$token" > app/src/main/res/values/token.xml

gradle :app:assembleRelease --console=plain -q
cp app/build/outputs/apk/release/app-release.apk build/omni-face-test.apk
echo "build/omni-face-test.apk"
