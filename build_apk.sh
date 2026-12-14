#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

echo "==> Checking signing keystore & environment config..."
if [[ ! -f "debug.keystore" && -f "debug.keystore.base64" ]]; then
  base64 -d "debug.keystore.base64" > "debug.keystore"
  echo "    Restored debug.keystore from debug.keystore.base64"
fi

if [[ ! -f ".env" && -f ".env.example" ]]; then
  cp ".env.example" ".env"
  echo "    Created .env from .env.example"
fi

chmod +x ./gradlew

RUN_TESTS="${RUN_TESTS:-1}"
if [[ "$RUN_TESTS" == "1" ]]; then
  echo "==> Running unit and Compose UI tests..."
  ./gradlew :app:testDebugUnitTest
fi

echo "==> Building AzadNetplus APK..."
./gradlew :app:assembleDebug

OUT_DIR="برنامه اندروید"
OUT_APK="$OUT_DIR/AzadNetplus.apk"
mkdir -p "$OUT_DIR"
rm -f "$OUT_DIR/AzadNet.apk"
cp -f "app/build/outputs/apk/debug/app-debug.apk" "$OUT_APK"

echo "==> Verifying APK signature..."
APKSIGNER="$(ls -1 ${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}/build-tools/*/apksigner 2>/dev/null | sort -V | tail -n 1 || true)"
if [[ -n "$APKSIGNER" && -x "$APKSIGNER" ]]; then
  "$APKSIGNER" verify --print-certs "$OUT_APK"
fi

ls -lh "$OUT_APK"
echo "==> Done! Installable APK ready at: $OUT_APK"
