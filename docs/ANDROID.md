# The Android app

`:androidApp` is one activity hosting the shared Compose UI. `:androidRuntime` is everything that touches the
phone:

| File | What it does |
|---|---|
| `AndroidHaptics` | Probes the motor and plays a schedule: composition primitives where the phone has them, else predefined effects, else one amplitude waveform laid out by `core`'s `AmplitudeTimeline`. |
| `AndroidPatternPlayer` | Owns one playback at a time. Sound is prepared before either output starts; Stop, leaving the app or losing audio focus ends both. |
| `AudioPlayer` | A static `AudioTrack` plus audio focus. |
| `SoundFileDecoder` | Reads the first 15 seconds of any file Android can play, for *From a sound*. |
| `AndroidWorkspaceStore` | Saved effects and the open draft, as atomic private files. An unreadable library is kept, never overwritten. |

`minSdk` 31, `targetSdk` and `compileSdk` 36. `core` decides how an effect degrades: no amplitude control means
on/off pulses (shaped by the louder stretches where there is a curve), no primitives means synthesized taps. Those
paths are covered by `ScheduleHapticsTest` and `SoundToHapticsTest`, without a device.

Not used yet: Android 16's envelope effects (`VibrationEffect.WaveformEnvelopeBuilder`), which could play an
effect's sharpness as real frequency. `PlayEnvelope` already carries it; on Android it is played as amplitude only.

## Build and check

```sh
ENABLE_ANDROID=1 ./gradlew :androidApp:assembleDebug :androidApp:lintDebug
ENABLE_ANDROID=1 ./gradlew :androidRuntime:assembleDebugAndroidTest   # audio, storage and sound-file tests
tools/ci/emulator-smoke.sh APP_APK TEST_APK PICTURES                   # what CI does, on a running emulator
```

The release build and signing are in `.github/workflows/signed-release.yml`.
