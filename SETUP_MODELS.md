# NeuralKid TTS — Offline Model & Dependency Setup

NeuralKid TTS is **100% free and offline** (no `INTERNET` permission in `AndroidManifest.xml`). Before building the APK, download two open-source artifacts into the repository folders below.

---

## 1. Sherpa-ONNX Android AAR (`app/libs/sherpa-onnx.aar`)

Download the latest Android release archive containing `sherpa-onnx.aar` from GitHub Releases:

- **Releases page:** https://github.com/k2-fsa/sherpa-onnx/releases
- Look for `sherpa-onnx.aar` (or `sherpa-onnx-<version>-android-aar.tar.bz2` / latest release assets).
- Documentation: https://k2-fsa.github.io/sherpa/onnx/android/build-sherpa-onnx.html

Place the AAR file directly at:

```text
NeuralKidTTS/
└── app/
    └── libs/
        └── sherpa-onnx.aar
```

Gradle automatically picks it up via:

```kotlin
implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))
```

> **Note:** Make sure the downloaded AAR includes `arm64-v8a` and/or `x86_64` `.so` libraries matching `abiFilters` in `app/build.gradle.kts`.

---

## 2. Base Voice Model (`app/src/main/assets/models/base_voice/`)

NeuralKid TTS ships **7 calibrated voice presets** (Emily, Lily, Chloe, Maya, Zoe, Ella, Leo) driven by a single crisp 22,050 Hz British/Irish-compatible Piper VITS base model transformed in real time by the native C++17 DSP engine (`libneuraldsp.so`).

### Option A — Recommended: `en_GB-jenny_dioco-medium` (Warm Irish/British natural cadence)

- **HuggingFace repo:** https://huggingface.co/csukuangfj/vits-piper-en_GB-jenny_dioco-medium
- **Model config JSON:** https://huggingface.co/csukuangfj/vits-piper-en_GB-jenny_dioco-medium/resolve/main/en_GB-jenny_dioco-medium.onnx.json
- **Sherpa-ONNX packaged tarball** (includes `en_GB-jenny_dioco-medium.onnx`, `tokens.txt`, and `espeak-ng-data/`):
  `https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_GB-jenny_dioco-medium.tar.bz2`

Quick setup command:

```bash
mkdir -p app/src/main/assets/models/base_voice
curl -L -o /tmp/jenny.tar.bz2 \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_GB-jenny_dioco-medium.tar.bz2
tar -xjf /tmp/jenny.tar.bz2 -C /tmp
cp -r /tmp/vits-piper-en_GB-jenny_dioco-medium/* app/src/main/assets/models/base_voice/
```

### Option B — Alternative: `vits-piper-en_GB-alba-medium`

- **Sherpa-ONNX packaged tarball:**
  `https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_GB-alba-medium.tar.bz2`

Verify your directory layout looks like this:

```text
app/src/main/assets/models/base_voice/
├── en_GB-jenny_dioco-medium.onnx
├── tokens.txt
└── espeak-ng-data/
    ├── en_dict
    ├── phontab
    ├── phonindex
    ├── phondata
    └── lang/
```

The engine automatically extracts `models/base_voice/` to internal app storage on first launch and discovers the `.onnx`, `tokens.txt`, and optional `espeak-ng-data/` / `lexicon.txt` automatically.

---

## 3. Build & Run

Requirements:
- **Android Studio** Ladybug (2024.2+) or newer
- **JDK 17+**
- **Android SDK 34**
- **Android NDK 27.0.12077973** (install via *SDK Manager → SDK Tools → NDK (Side by side)*)
- **CMake 3.22.1** (install via *SDK Manager → SDK Tools → CMake*)
- **Gradle 8.10.2** (included via `./gradlew` / `gradlew.bat`)

Build from terminal:

```bash
./gradlew :app:assembleDebug
```

Install on device / emulator:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## 4. Enable System-Wide on Android

1. Open **NeuralKid TTS**.
2. Tap **Set as Default** on your favorite preset (e.g., *Emily (Irish Natural)* or *Lily (3yo Baby Girl)*).
3. Tap **Open Android TTS Settings** (or go to *Settings → System → Languages & Input → Text-to-speech output*).
4. Choose **NeuralKid TTS (Offline)** as your Preferred Engine.
5. Every app using Android TTS (screen readers, e-book readers, navigation, accessibility tools, etc.) will now speak offline through NeuralKid TTS with your chosen voice preset.

---

## 5. Importing Extra Custom Voices (.onnx / .zip)

Open the **Import** tab inside the app and pick either:
- A **`.zip`** archive containing `*.onnx`, `tokens.txt`, and optionally `espeak-ng-data/` or `lexicon.txt`, **or**
- Individual **`*.onnx`** + **`tokens.txt`** files via the multi-file picker.

Files are validated, safely extracted (Zip-Slip protected) to:
`context.filesDir/custom_voices/<voice_id>/`
and immediately registered as selectable system voices.
