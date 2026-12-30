# STATE

## Current state: release candidate 1.0.0 (31)
- **HAfx Studio** on Android (API 31 to 36) and as a desktop editor for Linux, Windows and macOS, from one shared UI.
- Three tabs, *Feel* / *Make* / *Device*, plus a full-screen editor. A first run opens on *Make*.
- Make by describing it (fixed rules on the device, no model, no network), from a sound file, by tapping a rhythm, or
  from a material, texture, motion or blend. Whatever you choose, make or change plays straight away.
- Saved effects, the draft and settings persist on both platforms. Undo and redo everywhere in the editor.
- Export: HAfx file, Android code, Apple AHAP, waveform file (Clackpad imports it), WAV.
- One backend-agnostic IR (`HapticAudioPattern`) is the spine; the render and export seams are swappable per backend.
- The version is in one place: `gradle.properties`.

## CI
- `ci.yml`: JVM build and tests. `android.yml`: lint, APK, first run on an Android 16 emulator.
- `desktop.yml`: `.deb`, `.tar.gz`, `.msi`, `.dmg`, each run headlessly after packaging.
- `signed-release.yml`: the AAB for Play, signed when the four secrets are saved.

## Waiting on the owner
- The application ID before the first Play upload: `docs/store/play-console.md`.
- Feature graphic and screenshots; the privacy policy at its address; the checks in `DEVICE_CHECKS.md`.

## Next steps
- Android 16 envelope effects (`WaveformEnvelopeBuilder`), so sharpness is felt as frequency.
- The watch app (`codex/watch-creator`), left out of 1.0. The six home-screen widgets are in (`docs/widgets.md`); how a
  pad feels from the home screen still needs a phone.
- Timeline gestures (drag to move, pinch to zoom). Controller backends: SDL rumble and DualSense.

## Owner-verified
- On-actuator feel is owner-verified only: neither CI nor the emulator has a motor.
