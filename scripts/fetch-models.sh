#!/usr/bin/env bash
#
# Download the speech models that are bundled inside the APK.
# They are not stored in git because they are about 1.5 GB.
#
# Usage: ./scripts/fetch-models.sh [destination]
#   destination defaults to app/src/main/assets/models
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="${1:-$ROOT/app/src/main/assets/models}"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

BASE="https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models"
QWEN_NAME="sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25"
PARAKEET_NAME="sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8"

mkdir -p "$DEST"

echo "==> Silero VAD"
if [ ! -f "$DEST/silero_vad.onnx" ]; then
  curl -fL --retry 3 -o "$DEST/silero_vad.onnx" "$BASE/silero_vad.onnx"
else
  echo "    already present"
fi

echo "==> Qwen3-ASR 0.6B (int8)"
if [ ! -f "$DEST/qwen3-asr-0.6b-int8/encoder.int8.onnx" ]; then
  curl -fL --retry 3 -o "$TMP/qwen3.tar.bz2" "$BASE/$QWEN_NAME.tar.bz2"
  tar -xjf "$TMP/qwen3.tar.bz2" -C "$TMP"
  rm -rf "$DEST/qwen3-asr-0.6b-int8"
  mv "$TMP/$QWEN_NAME" "$DEST/qwen3-asr-0.6b-int8"
else
  echo "    already present"
fi

echo "==> Parakeet TDT 0.6B v3 (int8)"
if [ ! -f "$DEST/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/encoder.int8.onnx" ]; then
  curl -fL --retry 3 -o "$TMP/parakeet.tar.bz2" "$BASE/$PARAKEET_NAME.tar.bz2"
  tar -xjf "$TMP/parakeet.tar.bz2" -C "$TMP"
  rm -rf "$DEST/$PARAKEET_NAME"
  mv "$TMP/$PARAKEET_NAME" "$DEST/$PARAKEET_NAME"
else
  echo "    already present"
fi

# The app only needs the model files, not the sample audio.
rm -rf "$DEST/qwen3-asr-0.6b-int8/test_wavs" "$DEST/$PARAKEET_NAME/test_wavs"
rm -f "$DEST/qwen3-asr-0.6b-int8/README.md" "$DEST/$PARAKEET_NAME/README.md"

echo "Models are in $DEST"
