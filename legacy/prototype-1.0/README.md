# Ovio Transcription — Parakeet Voice Transcription for Android

Real-time, **offline** voice transcription powered by NVIDIA's **Parakeet TDT 0.6B** model running entirely on-device using [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx).

## Features

- 🎙️ **Real-time voice transcription** — tap to record, see text appear as you speak
- 🔒 **Fully offline** — no internet required after model download, your audio never leaves the device
- 🧠 **NVIDIA Parakeet model** — state-of-the-art FastConformer + TDT architecture (0.6B parameters)
- ⚡ **INT8 quantized** — optimized for mobile CPUs (~650 MB model, ~3.5s inference for 11s audio)
- 🎯 **VAD segmentation** — energy-based voice activity detection for natural sentence breaks
- 📋 **Copy & clear** — easily copy transcription to clipboard

## Architecture

```
┌───────────────────────────────────────────────────┐
│                   Jetpack Compose UI              │
│    TranscriptionScreen  ←  TranscriptionViewModel │
├───────────────────────────────────────────────────┤
│           AudioRecorderManager (16kHz PCM)        │
│                       ↓                           │
│           VoiceActivityDetector (energy VAD)       │
│                       ↓                           │
│           ParakeetModelManager (sherpa-onnx)       │
│    ┌──────────────────────────────────────────┐   │
│    │  encoder.int8.onnx (FastConformer, INT8) │   │
│    │  decoder.onnx      (TDT Decoder)         │   │
│    │  joiner.onnx       (Joint Network)       │   │
│    │  tokens.txt        (SentencePiece vocab)  │   │
│    └──────────────────────────────────────────┘   │
└───────────────────────────────────────────────────┘
```

## Setup Instructions

### Prerequisites

- **Android Studio** Hedgehog (2023.1.1) or newer
- **Android SDK** 34
- **NDK** (installed via SDK Manager)
- **Device** with Android 8.0+ (API 26), arm64-v8a recommended
- **~2 GB free RAM** on the target device

### Step 1: Clone & Open in Android Studio

```bash
cd ~/Projects/ovio-mobile
# Open in Android Studio:
# File → Open → select ovio-mobile directory
```

### Step 2: Download the Parakeet Model

**Option A: Using the download script (recommended)**

```bash
./scripts/download_parakeet_model.sh
```

This downloads the INT8 quantized Parakeet TDT model (~650 MB) and places files in `app/src/main/assets/parakeet/`.

**Option B: Manual download**

1. Go to [sherpa-onnx Parakeet releases](https://github.com/k2-fsa/sherpa-onnx/releases)
2. Download `sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8` archive
3. Extract and copy these files to `app/src/main/assets/parakeet/`:
   - `encoder.int8.onnx`
   - `decoder.onnx`
   - `joiner.onnx`
   - `tokens.txt`

**Option C: Runtime download (built-in)**

The app includes `ModelDownloader.kt` which can download models at first launch via WiFi. To enable this, integrate it into the ViewModel's `loadModel()` method.

### Step 3: Build & Run

1. Connect an Android device (or use arm64-v8a emulator)
2. Click **Run ▶** in Android Studio
3. Grant microphone permission when prompted
4. Wait for model loading (~10-30 seconds on first launch)
5. Tap the mic button and start speaking!

## Project Structure

```
app/src/main/
├── AndroidManifest.xml
├── assets/
│   └── parakeet/              ← Model files go here
│       ├── encoder.int8.onnx
│       ├── decoder.onnx
│       ├── joiner.onnx
│       └── tokens.txt
└── java/com/ovio/transcription/
    ├── OvioApp.kt             ← Application class
    ├── MainActivity.kt        ← Entry point
    ├── audio/
    │   ├── AudioRecorderManager.kt  ← 16kHz PCM mic capture
    │   └── VoiceActivityDetector.kt ← Energy-based speech segmentation
    ├── model/
    │   ├── ParakeetModelManager.kt  ← sherpa-onnx integration
    │   └── ModelDownloader.kt       ← Runtime model download
    └── ui/
        ├── TranscriptionScreen.kt   ← Compose UI
        ├── TranscriptionViewModel.kt ← State management
        └── theme/
            ├── Color.kt
            ├── Theme.kt
            └── Type.kt
```

## Performance Notes

| Metric | Value |
|--------|-------|
| Model size (INT8) | ~650 MB |
| RAM usage | ~1.5-2 GB during inference |
| Inference latency | ~3-4s for 10s audio (Pixel 8a) |
| Supported ABIs | arm64-v8a, armeabi-v7a, x86_64 |
| Audio format | 16kHz mono PCM 16-bit |

## Troubleshooting

- **"Missing model files" error**: Run `./scripts/download_parakeet_model.sh` or manually place model files in `app/src/main/assets/parakeet/`
- **APK too large**: The model is ~650 MB. For production, use the runtime `ModelDownloader` instead of bundling in assets.
- **Out of memory**: Parakeet needs ~2 GB RAM. Close other apps or use a device with more RAM.
- **Slow inference**: Ensure you're using the INT8 quantized model. Performance varies by device CPU.

## Credits

- [NVIDIA NeMo](https://github.com/NVIDIA/NeMo) — Parakeet model architecture
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) — On-device ONNX inference engine
- [Next-gen Kaldi (k2-fsa)](https://github.com/k2-fsa) — Model conversion & Android bindings

