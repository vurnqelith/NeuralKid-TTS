# NeuralKid TTS — Offline Model & Dependency Setup

NeuralKid TTS is **100% free and offline** (no `INTERNET` permission in `AndroidManifest.xml`). Before building the APK locally, download `sherpa-onnx.aar` and the free open-source Piper VITS models below (GitHub Actions CI performs these downloads automatically).

---

## 1. Sherpa-ONNX Android AAR (`app/libs/sherpa-onnx.aar`)

Download `sherpa-onnx-1.13.6.aar` from GitHub Releases:

- **Direct download:** `https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.6/sherpa-onnx-1.13.6.aar`
- **Releases page:** https://github.com/k2-fsa/sherpa-onnx/releases

Place the AAR directly at:

```text
NeuralKidTTS/app/libs/sherpa-onnx.aar
```

---

## 2. Voice Models (`app/src/main/assets/models/`)

All 8 built-in voices are powered by **7 distinct free Piper VITS models** sharing **one** `espeak-ng-data/` dictionary inside `base_voice/` (includes both English and Hindi `hi_dict` with no duplicate dictionary bytes):

| Folder | Model Archive (`tts-models` release) | Voice Slots |
|---|---|---|
| `models/base_voice/` | `vits-piper-en_GB-jenny_dioco-medium.tar.bz2` | **Emily** (Irish Melodic), **Maya** (4–5yo Girl EN) & **Leo** (untouched original 7th voice) |
| `models/vctk_ie/` | `vits-piper-en_GB-vctk-medium.tar.bz2` | **Connor** (Dublin Irish Male `p245`, `sid=97`, full `fp32`) |
| `models/us_ryan/` | `vits-piper-en_US-ryan-medium.tar.bz2` | **Adam** (Deep Baritone, `-8%` base pitch, full `fp32`) |
| `models/us_lessac/` | `vits-piper-en_US-lessac-medium.tar.bz2` | **Rachel** (Studio Clear, full `fp32`) |
| `models/us_joe/` | `vits-piper-en_US-joe-medium.tar.bz2` | **Mark** (Casual Podcaster, full `fp32`) |
| `models/gb_northern/` | `vits-piper-en_GB-northern_english_male-medium.tar.bz2` | **Clyde** (Cinematic Bass, `-12%` base pitch, full `fp32`) |
| `models/hi_priyamvada/` | `vits-piper-hi_IN-priyamvada-medium.tar.bz2` | **Priyamvada** (Hindi Female) & **Ananya** (4–5yo Girl HI), full `fp32` |

Quick setup command:

```bash
BASE_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models"
ASSETS_ROOT="app/src/main/assets/models"
mkdir -p "$ASSETS_ROOT/base_voice" /tmp/nk_models

# 1. Base model + shared espeak-ng-data (used by Emily, Maya, Leo, and shared dictionary including hi_dict)
curl -fL -o /tmp/nk_models/jenny.tar.bz2 "$BASE_URL/vits-piper-en_GB-jenny_dioco-medium.tar.bz2"
tar -xjf /tmp/nk_models/jenny.tar.bz2 -C /tmp/nk_models
cp -r /tmp/nk_models/vits-piper-en_GB-jenny_dioco-medium/* "$ASSETS_ROOT/base_voice/"
rm -f "$ASSETS_ROOT/base_voice/README.md"

# 2. Five full-precision fp32 English models + full fp32 Hindi female model (reuse shared espeak-ng-data)
for pair in \
  "vits-piper-en_GB-vctk-medium.tar.bz2:vctk_ie" \
  "vits-piper-en_US-ryan-medium.tar.bz2:us_ryan" \
  "vits-piper-en_US-lessac-medium.tar.bz2:us_lessac" \
  "vits-piper-en_US-joe-medium.tar.bz2:us_joe" \
  "vits-piper-en_GB-northern_english_male-medium.tar.bz2:gb_northern" \
  "vits-piper-hi_IN-priyamvada-medium.tar.bz2:hi_priyamvada"; do
  archive="${pair%%:*}"
  target="${pair##*:}"
  folder="${archive%.tar.bz2}"
  curl -fL -o "/tmp/nk_models/$archive" "$BASE_URL/$archive"
  mkdir -p "/tmp/nk_models/ext_$target" "$ASSETS_ROOT/$target"
  tar -xjf "/tmp/nk_models/$archive" -C "/tmp/nk_models/ext_$target"
  cp "/tmp/nk_models/ext_$target/$folder"/*.onnx "$ASSETS_ROOT/$target/"
  cp "/tmp/nk_models/ext_$target/$folder"/tokens.txt "$ASSETS_ROOT/$target/"
  cp "/tmp/nk_models/ext_$target/$folder"/*.onnx.json "$ASSETS_ROOT/$target/"
done
rm -rf /tmp/nk_models
```

> **Automatic fallback:** If any secondary model folder (e.g., `vctk_ie`) is omitted in a minimal dev build, `SherpaTtsEngineManager` automatically falls back to the closest available bundled `en-GB`/`en-US`/`base_voice` model so playback never fails silently.

---

## 3. Build & Run

Requirements:
- **Android Studio** Ladybug (2024.2+) or newer
- **JDK 17+**
- **Android SDK 34**
- **Android NDK 27.0.12077973**
- **CMake 3.22.1**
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
2. Choose any **Voice** + **Persona / Tone** combination in the **Voice & Persona Studio** and tap **Preview Voice**.
3. Tap **Set Default** on your preferred voice.
4. Tap **Open Android TTS Settings** and select **NeuralKid TTS (Offline)** as your Preferred Engine.
