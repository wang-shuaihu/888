#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PROJECT="$ROOT/kotlin-app"
GRADLE="$ROOT/build/gradle-8.10.2/bin/gradle.bat"
if [ ! -f "$GRADLE" ]; then
  echo "Gradle not found. Download gradle-8.10.2-bin.zip into build/ first." >&2
  exit 1
fi
export JAVA_HOME="C:/Program Files/Java/jdk-21"
export ANDROID_HOME="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"

cd "$PROJECT"
"$GRADLE" --no-daemon :composeApp:assembleRelease :composeApp:createDistributable

BT="$ANDROID_HOME/build-tools/35.0.0"
UNSIGNED="$PROJECT/composeApp/build/outputs/apk/release/composeApp-release-unsigned.apk"
ALIGNED="$ROOT/build/sector-radar-native-aligned.apk"
APK="$ROOT/sector-radar-native.apk"
KEYSTORE="$ROOT/build/sector-radar.jks"

if [ ! -f "$KEYSTORE" ]; then
  "$JAVA_HOME/bin/keytool.exe" -genkeypair -v \
    -keystore "$KEYSTORE" -storepass 123456 -keypass 123456 \
    -alias sectorradar -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Sector Radar, OU=Personal, O=WorkBuddy, L=Beijing, ST=Beijing, C=CN"
fi

"$BT/zipalign.exe" -f -p 4 "$UNSIGNED" "$ALIGNED"
"$BT/apksigner.bat" sign \
  --ks "$KEYSTORE" --ks-key-alias sectorradar \
  --ks-pass pass:123456 --key-pass pass:123456 \
  --out "$APK" "$ALIGNED"
"$BT/apksigner.bat" verify "$APK"

APP_DIR="$PROJECT/composeApp/build/compose/binaries/main/app/SectorRadar"
if [ ! -f "$APP_DIR/SectorRadar.exe" ]; then
  echo "Desktop executable missing: $APP_DIR" >&2
  exit 1
fi
python - "$APP_DIR" "$ROOT/SectorRadar-windows-x64" <<'PY'
import shutil, sys
shutil.make_archive(sys.argv[2], 'zip', root_dir=sys.argv[1])
PY

echo "DONE: $APK"
echo "DONE: $ROOT/SectorRadar-windows-x64.zip"
