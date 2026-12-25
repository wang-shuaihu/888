#!/usr/bin/env bash
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SDK="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}"
BT="$SDK/build-tools/35.0.0"
JAR="$SDK/platforms/android-34/android.jar"
BUILD="$HERE/build"
OUT="$HERE/sector-radar.apk"

mkdir -p "$BUILD/classes" "$BUILD/dex"
echo "[1/7] compile resources"
"$BT/aapt2.exe" compile --dir "$HERE/android/res" -o "$BUILD/res.zip"
echo "[2/7] link resources + assets"
"$BT/aapt2.exe" link -o "$BUILD/base.apk" -I "$JAR" \
  --manifest "$HERE/android/AndroidManifest.xml" \
  -A "$HERE/android/assets" \
  --min-sdk-version 24 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0 "$BUILD/res.zip"
echo "[3/7] javac"
javac -encoding UTF-8 -source 11 -target 11 -cp "$JAR" -d "$BUILD/classes" \
  "$HERE/android/src/com/workbuddy/sectorradar/MainActivity.java"
echo "[4/7] d8 dex"
(cd "$BUILD/classes" && jar cf "$BUILD/classes.jar" com)
"$BT/d8.bat" --min-api 24 --output "$BUILD/dex" "$BUILD/classes.jar"
echo "[5/7] pack dex"
python - "$BUILD/base.apk" "$BUILD/dex/classes.dex" "$BUILD/unsigned.apk" <<'PY'
import shutil, sys, zipfile
shutil.copyfile(sys.argv[1], sys.argv[3])
with zipfile.ZipFile(sys.argv[3], 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(sys.argv[2], 'classes.dex')
PY
echo "[6/7] zipalign + sign"
"$BT/zipalign.exe" -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"
KEY="$BUILD/sector-radar.jks"
if [ ! -f "$KEY" ]; then
  keytool -genkeypair -keystore "$KEY" -storepass 123456 -keypass 123456 \
    -alias sectorradar -keyalg RSA -keysize 2048 -validity 3650 \
    -dname "CN=SectorRadar, OU=WorkBuddy, O=WorkBuddy, L=Beijing, ST=Beijing, C=CN" -noprompt
fi
"$BT/apksigner.bat" sign --ks "$KEY" --ks-key-alias sectorradar \
  --ks-pass pass:123456 --key-pass pass:123456 --out "$OUT" "$BUILD/aligned.apk"
echo "[7/7] verify"
"$BT/apksigner.bat" verify --verbose "$OUT" | head -12
"$BT/aapt.exe" dump badging "$OUT" | head -12
ls -lh "$OUT"
