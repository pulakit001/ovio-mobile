<div align="center">

<img src="app/src/main/res/drawable-nodpi/ovio_logo.png" width="80" alt="Ovio Mobile" />

# Ovio Mobile

**Records your meetings, transcribes them, writes the notes.**

On your phone. No account, no cloud.

[![Download](https://img.shields.io/github/v/release/pulakit001/ovio-mobile?style=flat&label=download&labelColor=111111&color=C6F55F)](https://github.com/pulakit001/ovio-mobile/releases/latest)
[![License](https://img.shields.io/github/license/pulakit001/ovio-mobile?style=flat&labelColor=111111&color=C6F55F)](LICENSE)

Android 8.0+ · arm64 phones

</div>

Ovio Mobile is its own project, separate from
[Ovio Desktop](https://github.com/pulakit001/ovio). It has its own code and its
own releases. The idea is different: the phone is the computer. The speech
models travel inside the APK, so the app works with no internet and no setup
download.

## What it does

- **Live transcription** on the phone with bundled speech models.
- **Translation to English** for Hindi, Kannada and other languages (ML Kit
  translation, runs on the phone).
- **Notes** from the transcript: an offline notes writer on the phone, or free
  OpenRouter models if you add your own key.
- **Library** with folders and recordings, kept in the app's own storage.
- Audio, transcripts and notes stay on the phone.

## Install

Download the latest APK from
[Releases](https://github.com/pulakit001/ovio-mobile/releases/latest) and install
it on a 64-bit Android phone (Android 8.0 or newer).

```bash
adb install Ovio-mobile-v1.9.2.apk
```

The APK is large (about 1.6 GB) because the speech models travel inside it. It
needs about 3.2 GB of free space to install. It is a debug build, not a Play
Store build.

## Build it yourself

You need JDK 17 or newer, the Android SDK (compile SDK 35, build tools 35) and
about 6 GB of free disk space.

The speech models are not in git. Download them once:

```bash
./scripts/fetch-models.sh
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. You can also
open this folder in Android Studio and run the `app` configuration.

### Models inside the APK

| Model | Use | Size |
|---|---|---|
| Qwen3-ASR 0.6B (int8 ONNX) | Hindi, Hinglish, Kannada, 30 languages | about 941 MB |
| Parakeet TDT 0.6B v3 (int8 ONNX) | English + 24 European languages | about 670 MB |
| Silero VAD | splits speech into segments | 643 KB |

The app copies the models out of the APK on first use. There is no download
inside the app.

## Releases

Releases live in this repository only. Push a tag `ovio-mobile-vX.Y` (for
example `ovio-mobile-v1.9.2`) and the workflow in
`.github/workflows/release.yml` builds the APK and attaches it to a GitHub
Release. Built APKs are also kept in the local `releases/` folder (not
committed to git).

## Repository layout

- `app/` — the Android app (Kotlin, Jetpack Compose, package `com.ovio.transcribe`).
- `scripts/fetch-models.sh` — downloads the bundled speech models from the
  k2-fsa sherpa-onnx release page.
- `.github/workflows/release.yml` — builds the APK and publishes a release on a
  tag push.
- `legacy/prototype-1.0/` — the first standalone Android prototype (archived).
- Branch `legacy-capacitor` (tag `ovio-mobile-v1.6`) — the older Capacitor web
  app version, kept for history.

## Credits

- [NVIDIA Parakeet](https://huggingface.co/nvidia) and
  [Qwen3-ASR](https://huggingface.co/Qwen) — the speech models.
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) — on-device runtime.
- [Silero VAD](https://github.com/snakers4/silero-vad) — voice activity detection.

## License

MIT, copyright Snippetz Labs. See [LICENSE](LICENSE).
