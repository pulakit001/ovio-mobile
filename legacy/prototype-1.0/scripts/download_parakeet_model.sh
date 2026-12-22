#!/bin/bash
#
# download_parakeet_model.sh
# Downloads the NVIDIA Parakeet model (INT8 quantized) from sherpa-onnx releases
# and places the files in the correct Android assets directory.
#
# Usage: ./scripts/download_parakeet_model.sh
#

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(dirname "$SCRIPT_DIR")"
ASSETS_DIR="$PROJECT_DIR/app/src/main/assets/parakeet"
TEMP_DIR="/tmp/parakeet-model-download"

# Model: sherpa-onnx-nemo-parakeet-tdt-0.6b-v2 (INT8 quantized, non-streaming)
MODEL_NAME="sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8"
MODEL_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/${MODEL_NAME}.tar.bz2"

echo "============================================="
echo "  Parakeet Model Downloader for Ovio"
echo "============================================="
echo ""
echo "Model: NVIDIA Parakeet TDT 0.6B (INT8 quantized)"
echo "Source: sherpa-onnx pre-converted models"
echo "Size:   ~650 MB compressed"
echo ""

# Create directories
mkdir -p "$ASSETS_DIR"
mkdir -p "$TEMP_DIR"

# Check if model already exists
if [ -f "$ASSETS_DIR/encoder.int8.onnx" ] && [ -f "$ASSETS_DIR/tokens.txt" ]; then
    echo "✓ Model files already exist in $ASSETS_DIR"
    echo "  To re-download, delete the directory and run again."
    ls -lh "$ASSETS_DIR/"
    exit 0
fi

echo "Downloading model archive..."
echo "URL: $MODEL_URL"
echo ""

# Download
if command -v wget &> /dev/null; then
    wget -q --show-progress -O "$TEMP_DIR/${MODEL_NAME}.tar.bz2" "$MODEL_URL"
elif command -v curl &> /dev/null; then
    curl -L --progress-bar -o "$TEMP_DIR/${MODEL_NAME}.tar.bz2" "$MODEL_URL"
else
    echo "ERROR: Neither wget nor curl is available. Please install one."
    exit 1
fi

echo ""
echo "Extracting model files..."
cd "$TEMP_DIR"
tar -xjf "${MODEL_NAME}.tar.bz2"

# Copy required files to assets
echo "Copying to Android assets..."

# The extracted directory structure varies; find the ONNX files
EXTRACTED_DIR=$(find "$TEMP_DIR" -type d -name "${MODEL_NAME}" -o -type d -name "sherpa-onnx-nemo-parakeet*" | head -1)

if [ -z "$EXTRACTED_DIR" ]; then
    # Try flat structure
    EXTRACTED_DIR="$TEMP_DIR"
fi

echo "  Looking in: $EXTRACTED_DIR"

# Copy model files
for file in encoder.int8.onnx encoder.onnx decoder.int8.onnx decoder.onnx joiner.int8.onnx joiner.onnx tokens.txt; do
    found=$(find "$EXTRACTED_DIR" -name "$file" -type f | head -1)
    if [ -n "$found" ]; then
        cp "$found" "$ASSETS_DIR/"
        size=$(du -h "$ASSETS_DIR/$file" | cut -f1)
        echo "  ✓ $file ($size)"
    fi
done

# Verify
echo ""
if [ -f "$ASSETS_DIR/tokens.txt" ]; then
    echo "============================================="
    echo "  ✓ Model downloaded successfully!"
    echo "============================================="
    echo ""
    echo "Files in $ASSETS_DIR:"
    ls -lh "$ASSETS_DIR/"
    echo ""

    # Check for connected Android device/emulator
    if command -v adb &> /dev/null && [ -n "$(adb devices 2>/dev/null | grep -w 'device')" ]; then
        echo "📲 Detected connected Android device/emulator!"
        echo "Pushing model files directly into app internal storage..."
        
        adb shell "mkdir -p /sdcard/Download/parakeet"
        adb push "$ASSETS_DIR/." /sdcard/Download/parakeet/
        adb shell "run-as com.ovio.transcription mkdir -p /data/user/0/com.ovio.transcription/files/parakeet"
        adb shell "run-as com.ovio.transcription cp -r /sdcard/Download/parakeet/. /data/user/0/com.ovio.transcription/files/parakeet/"
        adb shell "rm -rf /sdcard/Download/parakeet"
        
        echo ""
        echo "🎉 Model files pushed directly to the app on your emulator!"
        echo "👉 Simply tap 'Retry Loading Model' in the app!"
    fi
else
    echo "ERROR: Model extraction failed. Check the downloaded archive."
    exit 1
fi

# Cleanup
rm -rf "$TEMP_DIR"

echo ""
echo "Done! Open the project in Android Studio and build."

