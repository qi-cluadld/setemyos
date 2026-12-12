#!/usr/bin/env bash
# Builds the SetemyOS APKs with the plain SDK toolchain (no Gradle).
#   ./build/build-app.sh launcher
#   ./build/build-app.sh all
set -euo pipefail

SDK="${ANDROID_SDK_ROOT:-$HOME/android-sdk}"
BT="${BUILD_TOOLS:-$SDK/build-tools/37.0.0}"
PLATFORM="${PLATFORM_DIR:-$SDK/platforms/android-37.0}"
JAR="$PLATFORM/android.jar"
MIN_SDK=30
TARGET_SDK=37
OUT="${OUT_DIR:-$PWD/artifacts}"
GEN="$OUT/gen"
CLS="$OUT/classes"

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

if [[ ! -f "$JAR" ]]; then
  echo "android.jar not found at $JAR" >&2
  exit 1
fi
mkdir -p "$OUT"

keystore() {
  local ks="$REPO_ROOT/.keys/setemyos.jks"
  if [[ ! -f "$ks" ]]; then
    mkdir -p "$(dirname "$ks")"
    keytool -genkeypair -keystore "$ks" -storepass setemyos -keypass setemyos \
      -alias setemyos -keyalg RSA -keysize 2048 -validity 10000 \
      -dname 'CN=SetemyOS, OU=Platform, O=Setemy, C=CN' >/dev/null 2>&1
  fi
  echo "$ks"
}

build_one() {
  local app="$1"
  local dir="$REPO_ROOT/apps/$app"
  local gen="$GEN/$app"
  local cls="$CLS/$app"
  mkdir -p "$gen" "$cls"

  echo "== $app =="
  local compiled="$OUT/$app-res.zip"
  rm -f "$compiled"
  "$BT/aapt2" compile --dir "$dir/res" -o "$compiled"

  local unsigned="$OUT/$app-unsigned.apk"
  rm -f "$unsigned"
  "$BT/aapt2" link -I "$JAR" --manifest "$dir/AndroidManifest.xml" \
    -o "$unsigned" --java "$gen" \
    --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" \
    --version-code 1 --version-name 1.0 "$compiled"

  find "$dir/src" -name '*.java' > "$OUT/$app-sources.txt"
  javac -nowarn --release 11 -encoding UTF-8 -cp "$JAR" -d "$cls" @"$OUT/$app-sources.txt"

  local dexdir="$OUT/$app-dex"
  rm -rf "$dexdir"; mkdir -p "$dexdir"
  find "$cls" -name '*.class' > "$OUT/$app-classes.txt"
  "$BT/d8" --lib "$JAR" --min-api "$MIN_SDK" --output "$dexdir" @"$OUT/$app-classes.txt"

  ( cd "$dexdir" && zip -q "$unsigned" classes.dex )
  "$BT/zipalign" -f 4 "$unsigned" "$OUT/$app-aligned.apk"
  "$BT/apksigner" sign --ks "$(keystore)" --ks-pass pass:setemyos --key-pass pass:setemyos \
    --v1-signing-enabled true --v2-signing-enabled true \
    --out "$OUT/$app.apk" "$OUT/$app-aligned.apk"
  echo "  -> $OUT/$app.apk ($(stat -c%s "$OUT/$app.apk") bytes)"
}

case "${1:-all}" in
  all) for a in launcher shell settings; do build_one "$a"; done ;;
  *)   build_one "$1" ;;
esac
