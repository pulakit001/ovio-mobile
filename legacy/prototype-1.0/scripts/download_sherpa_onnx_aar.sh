#!/bin/bash
#
# download_sherpa_onnx_aar.sh
# Downloads pre-built sherpa-onnx Android AAR into app/libs
#

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(dirname "$SCRIPT_DIR")"
LIBS_DIR="$PROJECT_DIR/app/libs"

mkdir -p "$LIBS_DIR"

AAR_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.2/sherpa-onnx-2.0.2.aar"

echo "Downloading sherpa-onnx AAR from GitHub Releases..."
echo "URL: $AAR_URL"

if command -v curl &> /dev/null; then
    curl -L --progress-bar -o "$LIBS_DIR/sherpa-onnx.aar" "$AAR_URL"
elif command -v wget &> /dev/null; then
    wget -q --show-progress -O "$LIBS_DIR/sherpa-onnx.aar" "$AAR_URL"
fi

if [ -f "$LIBS_DIR/sherpa-onnx.aar" ]; then
    echo "✓ Successfully downloaded sherpa-onnx.aar to $LIBS_DIR/"
    ls -lh "$LIBS_DIR/sherpa-onnx.aar"
else
    echo "Failed to download sherpa-onnx.aar"
    exit 1
fi
