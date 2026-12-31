# NeuralKid TTS

A 100% offline, system-wide Android Text-to-Speech (`TextToSpeechService`) engine built with **Kotlin**, **Jetpack Compose (Material 3)**, a self-contained **C++17 DSP engine (`libneuraldsp.so`)**, and **Sherpa-ONNX v1.13.6**.

## Download APK

- **Latest Release APK:** [Download from Releases](https://github.com/vurnqelith/NeuralKid-TTS/releases/latest) (`NeuralKidTTS-v1.3.0-debug.apk`)
- **CI Build Artifacts:** [View GitHub Actions builds](https://github.com/vurnqelith/NeuralKid-TTS/actions)

## Key Features

- **Strictly 100% Offline:** Zero `INTERNET` permission in `AndroidManifest.xml`, zero cloud APIs, zero API keys, and no external audio SDKs. All synthesis and DSP run locally on-device.
- **System-Wide Android `TTS_SERVICE`:** Integrates as `NeuralTtsService` (`android.intent.action.TTS_SERVICE`) advertising `en-IE`, `en-US`, `en-GB`, and `hi-IN` voices, with sentence/ellipsis/Hindi-danda breath-group chunking and atomic `onStop()` cancellation.
- **10 Built-In Voices (All Full-Precision `fp32` Models — Zero `int8` Quantization Static):**
  1. **Connor** (*Irish Storyteller · en-IE Male*) — VCTK Dublin Irish male (`p245`, `sid=97`, full `fp32` `en_GB-vctk-medium`) with automatic fallback if unavailable.
  2. **Emily** (*Irish Melodic · en-IE Female*) — Warm melodic Irish/UK female (full `fp32` `en_GB-jenny_dioco-medium`).
  3. **Adam** (*Deep Baritone · en-US Male*) — Authoritative American male (full `fp32` `en_US-ryan-medium`, `-8%` base pitch).
  4. **Rachel** (*Studio Clear · en-US Female*) — Smooth, balanced American female (full `fp32` `en_US-lessac-medium`).
  5. **Mark** (*Casual Podcaster · en-US Male*) — Relaxed conversational American male (full `fp32` `en_US-joe-medium`).
  6. **Clyde** (*Cinematic Bass · en-GB Deep Male*) — Dramatic low-register British male (full `fp32` `en_GB-northern_english_male-medium`, `-12%` base pitch).
  7. **Leo** (*4yo Baby Boy · Clear & Cheerful — ORIGINAL*) — Existing 7th voice preserved **100% untouched** (exact ID `leo_4yo_boy`, model, name, subtitle, and DSP pipeline).
  8. **Priyamvada** (*Hindi Natural · hi-IN Female*) — Studio-quality full `fp32` AI4Bharat IndicNLP Hindi female voice (`hi_IN-priyamvada-medium`).
  9. **Maya** (*4–5yo Girl Child · Crystal Clear · en-GB*) — Sweet, open, zero-echo 4–5 year old English girl voice (`+3.8 st`, `+24%` matched formant, `45%` clarity, `12%` warmth, full `fp32`).
  10. **Ananya** (*4–5yo Girl Child · Hindi Clear · hi-IN*) — Sweet, bright, zero-echo 4–5 year old Hindi girl voice (`+3.8 st`, `+24%` matched formant, `42%` clarity, `10%` warmth, full `fp32`).
- **7 Dynamic Personas (70 Voice × Persona Combinations):**
  Side-by-side **Persona / Tone** dropdown available on both the **Voices** and **Voice Lab** tabs (never resets user-typed text), with clean non-overlapping **Preview Voice** playback:
  1. **Default / Natural:** `1.00x` rate, `0%` pitch offset, standard punctuation pauses (zero extra modification — preserves Voice 7's exact crystal-clear baseline).
  2. **Narrator:** `0.95x` rate, `-3%` pitch offset, `600 ms` pauses at periods.
  3. **Energetic Host:** `1.12x` rate, `+6%` pitch offset, `200 ms` quick transitions.
  4. **News Anchor:** `1.05x` rate, `0%` pitch offset, `350 ms` sharp pauses.
  5. **Storyteller:** `0.96x` rate, `+3%` pitch offset, `750 ms` dramatic pauses at periods and ellipses.
  6. **Deep & Calm:** `0.85x` rate, `-7%` pitch offset, `700 ms` breath pauses.
  7. **Serious / Documentary:** `0.90x` rate, `-5%` pitch offset, `500 ms` steady pauses.
- **Echo-Free, Hiss-Free Native C++17 DSP Engine (`libneuraldsp.so`):** 85 Hz rumble filter, anti-aliased Catmull-Rom resampling + SoundTouch-style short-overlap (`8 ms`) WSOLA time-stretching, minimum-phase vocal-tract formant tilt, **Crystal Clarity** presence (`2.8 kHz`, `+0..+2.8 dB`) + gentle air shelf (`5.0 kHz`, capped at `+1.8 dB`), **Warmth** body (`220 Hz`, `+0..+2.4 dB`) + anti-boxy de-mud cut (`400 Hz`, `-0..-2.2 dB`), `8.2 kHz` Butterworth low-pass hiss roll-off, smooth downward expander (`4 ms` attack / `110 ms` release, `-15 dB` max floor cut), and conservative normalizer + soft-knee limiter.
- **Precision Voice Lab:** Live test phrase preview, RMS-reactive animated waveform visualizer, 6 two-way synced sliders with numeric `OutlinedTextField` controls, Reset, and *Save as New Voice* dialog.
- **Safe Custom Voice Import:** Import additional `.zip` voice packages or individual `.onnx` + `tokens.txt` (and optional `lexicon.txt`) files via `ActivityResultContracts.OpenDocument`, validated with Zip-Slip path traversal protection and decompression limits.

## Quick Android Setup

1. **Install the APK:** Download the latest APK from [Releases](https://github.com/vurnqelith/NeuralKid-TTS/releases/latest) and install it on your Android device (allow *Install unknown apps* if prompted).
2. **Pick a Voice & Persona:** Open **NeuralKid TTS**, choose any of the 7 voices and 7 personas from the side-by-side dropdowns, tap **Preview Voice**, and tap **Set Default** on your favorite voice.
3. **Enable system-wide:** Tap **Open Android TTS Settings** (or open *Settings → System → Languages & Input → Text-to-speech output*) and select **NeuralKid TTS (Offline)** as your preferred engine.

## Build From Source

See [SETUP_MODELS.md](SETUP_MODELS.md) for exact download links and directory placement for `sherpa-onnx.aar` and all 6 bundled free Piper VITS models (sharing one `espeak-ng-data/` directory).

**Requirements:**
- **JDK 17+**
- **Android SDK 34**
- **Android NDK `27.0.12077973`**
- **CMake `3.22.1`**
- **Gradle `8.10.2`** (included via `./gradlew` / `gradlew.bat`)

```bash
./gradlew :app:assembleDebug
```

## License

This project is licensed under the **MIT License** — see the [LICENSE](LICENSE) file for details.
