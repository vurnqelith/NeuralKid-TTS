# NeuralKid TTS

A 100% offline, system-wide Android Text-to-Speech (`TextToSpeechService`) engine built with **Kotlin**, **Jetpack Compose (Material 3)**, a self-contained **C++17 DSP engine (`libneuraldsp.so`)**, and **Sherpa-ONNX v1.13.6**.

## Download APK

- **Latest Release APK:** [Download `NeuralKidTTS-v1.0.0-debug.apk` from Releases](https://github.com/vurnqelith/NeuralKid-TTS/releases/latest)
- **CI Build Artifacts:** [View GitHub Actions builds](https://github.com/vurnqelith/NeuralKid-TTS/actions)

## Key Features

- **Strictly 100% Offline:** Zero `INTERNET` permission in `AndroidManifest.xml`, zero cloud APIs, and no external audio SDKs. All synthesis and DSP run locally on-device.
- **System-Wide Android `TTS_SERVICE`:** Integrates as `NeuralTtsService` (`android.intent.action.TTS_SERVICE`) so screen readers, e-book apps, navigation, and accessibility tools speak using your chosen voice preset, with breath-group clause chunking and atomic `onStop()` cancellation.
- **7 Calibrated Voice Presets:** Driven by the bundled **`en_GB-jenny_dioco-medium`** Piper VITS model + **Sherpa-ONNX v1.13.6** + real-time **C++17 DSP (`libneuraldsp.so`)** for `arm64-v8a` and `x86_64`:
  - **Emily** — Irish Natural (`+0.5 st`, formant `+2%`, rate `1.00x`, prosody `1.10`, clarity `65%`, warmth `45%`)
  - **Lily** — 3yo Baby Girl · Sweet & Bright (`+5.5 st`, formant `+28%`, rate `1.04x`, prosody `1.20`, clarity `70%`, warmth `55%`)
  - **Chloe** — 3.5yo Baby Girl · Playful & Clear (`+4.8 st`, formant `+25%`, rate `1.08x`, prosody `1.25`, clarity `75%`, warmth `40%`)
  - **Maya** — 4yo Little Girl · Curious & Soft (`+4.2 st`, formant `+22%`, rate `0.98x`, prosody `1.15`, clarity `60%`, warmth `70%`)
  - **Zoe** — 4.5yo Little Girl · Crystal Crisp (`+3.8 st`, formant `+20%`, rate `1.02x`, prosody `1.10`, clarity `90%`, warmth `35%`)
  - **Ella** — 5yo Young Girl · Storyteller (`+3.2 st`, formant `+18%`, rate `1.00x`, prosody `1.18`, clarity `72%`, warmth `50%`)
  - **Leo** — 4yo Baby Boy · Clear & Cheerful (`+3.0 st`, formant `+19%`, rate `1.03x`, prosody `1.15`, clarity `68%`, warmth `75%`)
- **Native C++17 DSP Engine (`libneuraldsp.so`):** Independent vocal-tract/formant shifting (anti-aliased Catmull-Rom resampling + Hanning-windowed WSOLA), formant-locked residual pitch shifting (radix-2 STFT phase vocoder with cepstral envelope liftering), pitch-preserving tempo control (`0.50x–2.00x`), **Crystal Clarity** high-shelf EQ (`4800 Hz`, `+0..+9 dB`), **Warmth / Breathiness** peaking EQ (`240 Hz`, `+0..+6 dB`) + soft-air sheen (`7500 Hz`), and adaptive normalizer + `tanh` soft-knee limiter.
- **Precision Voice Lab:** Live test phrase preview, RMS-reactive animated waveform visualizer, 6 two-way synced sliders with numeric `OutlinedTextField` controls, Reset, and *Save as New Voice* dialog.
- **Safe Custom Voice Import:** Import additional `.zip` voice packages or individual `.onnx` + `tokens.txt` (and optional `lexicon.txt`) files via `ActivityResultContracts.OpenDocument`, validated with Zip-Slip path traversal protection and decompression limits.

## Quick Android Setup

1. **Install the APK:** Download `NeuralKidTTS-v1.0.0-debug.apk` from the [latest release](https://github.com/vurnqelith/NeuralKid-TTS/releases/latest) and install it on your Android device (allow *Install unknown apps* if prompted).
2. **Pick a default preset:** Open **NeuralKid TTS**, preview the 7 built-in voices (or tune/save your own in **Voice Lab**), and tap **Set as Default**.
3. **Enable system-wide:** Tap **Open Android TTS Settings** (or open *Settings → System → Languages & Input → Text-to-speech output*) and select **NeuralKid TTS (Offline)** as your preferred engine.

## Build From Source

See [SETUP_MODELS.md](SETUP_MODELS.md) for exact download links and directory placement for `sherpa-onnx.aar` and the base Piper VITS model.

**Requirements:**
- **JDK 17+**
- **Android SDK 34**
- **Android NDK `27.0.12077973`**
- **CMake `3.22.1`**
- **Gradle `8.10.2`** (included via `./gradlew` / `gradlew.bat`)

Once the model and AAR are placed per `SETUP_MODELS.md`, build the debug APK with:

```bash
./gradlew :app:assembleDebug
```

## License

This project is licensed under the **MIT License** — see the [LICENSE](LICENSE) file for details.
