# NeuralKid TTS

A 100% offline, system-wide Android Text-to-Speech (`TextToSpeechService`) engine built with **Kotlin**, **Jetpack Compose (Material 3)**, a self-contained **C++17 DSP engine (`libneuraldsp.so`)**, and **Sherpa-ONNX v1.13.6**.

## Download APK

- **Latest Release APK:** [Download from Releases](https://github.com/vurnqelith/NeuralKid-TTS/releases/latest) (`NeuralKidTTS-v1.1.0-debug.apk`)
- **CI Build Artifacts:** [View GitHub Actions builds](https://github.com/vurnqelith/NeuralKid-TTS/actions)

## Key Features

- **Strictly 100% Offline:** Zero `INTERNET` permission in `AndroidManifest.xml`, zero cloud APIs, zero API keys, and no external audio SDKs. All synthesis and DSP run locally on-device.
- **System-Wide Android `TTS_SERVICE`:** Integrates as `NeuralTtsService` (`android.intent.action.TTS_SERVICE`) advertising `en-IE`, `en-US`, and `en-GB` voices, with sentence/ellipsis breath-group chunking and atomic `onStop()` cancellation.
- **7 Distinct Voices (2 Irish English + 4 International English + Untouched Voice 7):**
  1. **Connor** (*Irish Storyteller · en-IE Male*) — VCTK Dublin Irish male (`p245`, `sid=97`, `en_GB-vctk-medium-int8`) with automatic fallback if unavailable.
  2. **Emily** (*Irish Melodic · en-IE Female*) — Warm melodic Irish/UK female (`en_GB-jenny_dioco-medium`).
  3. **Adam** (*Deep Baritone · en-US Male*) — Authoritative American male (`en_US-ryan-medium-int8`, `-8%` base pitch).
  4. **Rachel** (*Studio Clear · en-US Female*) — Smooth, balanced American female (`en_US-lessac-medium-int8`).
  5. **Mark** (*Casual Podcaster · en-US Male*) — Relaxed conversational American male (`en_US-joe-medium-int8`).
  6. **Clyde** (*Cinematic Bass · en-GB Deep Male*) — Dramatic low-register British male (`en_GB-northern_english_male-medium-int8`, `-12%` base pitch).
  7. **Leo** (*4yo Baby Boy · Clear & Cheerful — ORIGINAL*) — Existing 7th voice preserved **100% untouched** (exact ID `leo_4yo_boy`, model, name, subtitle, and DSP pipeline).
- **7 Dynamic Personas (49 Voice × Persona Combinations):**
  Side-by-side **Persona / Tone** dropdown available on both the **Voices** and **Voice Lab** tabs (never resets user-typed text), with clean non-overlapping **Preview Voice** playback:
  1. **Default / Natural:** `1.00x` rate, `0%` pitch offset, standard punctuation pauses (zero extra modification — preserves Voice 7's exact crystal-clear baseline).
  2. **Narrator:** `0.95x` rate, `-3%` pitch offset, `600 ms` pauses at periods.
  3. **Energetic Host:** `1.12x` rate, `+6%` pitch offset, `200 ms` quick transitions.
  4. **News Anchor:** `1.05x` rate, `0%` pitch offset, `350 ms` sharp pauses.
  5. **Storyteller:** `0.96x` rate, `+3%` pitch offset, `750 ms` dramatic pauses at periods and ellipses.
  6. **Deep & Calm:** `0.85x` rate, `-7%` pitch offset, `700 ms` breath pauses.
  7. **Serious / Documentary:** `0.90x` rate, `-5%` pitch offset, `500 ms` steady pauses.
- **Native C++17 DSP Engine (`libneuraldsp.so`):** Independent vocal-tract/formant shifting (anti-aliased Catmull-Rom resampling + Hanning-windowed WSOLA), formant-locked residual pitch shifting (radix-2 STFT phase vocoder with cepstral envelope liftering), pitch-preserving tempo control (`0.50x–2.00x`), **Crystal Clarity** high-shelf EQ (`4800 Hz`, `+0..+9 dB`), **Warmth / Breathiness** peaking EQ (`240 Hz`, `+0..+6 dB`) + soft-air sheen (`7500 Hz`), and adaptive normalizer + `tanh` soft-knee limiter.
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
