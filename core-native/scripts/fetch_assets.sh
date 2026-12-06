#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TP="$ROOT/src/main/cpp/third_party"
JNI="$ROOT/src/main/jniLibs/arm64-v8a"
ASSETS="$ROOT/src/main/assets/tessdata"
mkdir -p "$TP/pdfium" "$JNI" "$ASSETS"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

echo "[1/2] Fetching PDFium (arm64-v8a) ..."
curl -fL --retry 3 -o "$TMP/pdfium.tgz" \
  "https://github.com/bblanchon/pdfium-binaries/releases/latest/download/pdfium-android-arm64.tgz"
tar -xzf "$TMP/pdfium.tgz" -C "$TMP"
rm -rf "$TP/pdfium/include"
cp -r "$TMP/include" "$TP/pdfium/include"
cp "$TMP/lib/libpdfium.so" "$JNI/libpdfium.so"

echo "[2/2] Fetching bundled tessdata_fast models (eng, ind, osd) ..."
for lang in eng ind osd; do
  curl -fL --retry 3 -o "$ASSETS/$lang.traineddata" \
    "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/$lang.traineddata"
done

echo "Done. Still required (provide your own arm64-v8a builds):"
echo "  $JNI/libtesseract.so + $TP/tesseract/include/tesseract/*.h"
echo "  $JNI/liblept.so      + $TP/leptonica/include/leptonica/*.h"
echo "  (or static: $TP/<tesseract|leptonica>/lib/arm64-v8a/lib<tesseract|lept>.a)"
