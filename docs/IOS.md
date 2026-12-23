# The iPhone and iPad app

`iosApp/` is an Xcode project with one Swift file. Everything on screen is the shared Compose UI, and everything that
touches the device is Kotlin in `ui/src/iosMain/`.

| File | What it does |
|---|---|
| `Studio` | The app: gives the shared screens this device's motor, speaker, storage and sheets, and opens files shared to it. |
| `TapticEngine` | An iPhone's motor through Core Haptics. Haptics and sound start on the engine's one clock. Also the buzz that follows a finger on the touch pad. |
| `SpeakerEngine` | An iPad has no motor: plays the haptics as a hum, under the effect's own sound. |
| `CoreHapticsPatterns` | Turns a finished plan into Apple's objects, and nothing more. |
| `IosSoundFile` | The first 15 seconds of any sound the system can play, for *From a sound*. |
| `IosWorkspaceStore` | Saved effects, the open draft and settings, as atomic files in Application Support. |

What decides how an effect feels is in `core`, in plain Kotlin that runs on the JVM and the simulator alike:

- `CoreHapticsMapper` maps a pattern to taps, buzzes and control curves. Core Haptics applies a curve to every event
  of its pattern, so each shaped buzz gets a pattern of its own and never bends the taps on top of it.
- `AhapExporter` writes the same plan as an `.ahap` file. A file holds only one pattern, so taps on a shaped buzz are
  raised by what its curve takes away; a tap that would need more than full strength comes out weaker than in the app.
- `EnginePatternPlayer` owns one effect at a time and survives what the system does to the engine: a call or alarm
  stops the effect, a restart of the system's audio service plays it once more, and the next touch always works.
- `TouchRecorder` turns strokes on the pad into an effect.

## Why the shared UI and not SwiftUI

Every screen, the editor and its state already ran in Compose Multiplatform with nothing Android-specific in them, and
Compose is stable on iOS. A SwiftUI version would have been a second app to keep in step. The motor does not go through
Compose at all: Kotlin calls Core Haptics directly. The price is size: the release build for a
device takes 35 MB installed and 12 MB compressed. How fast it starts and how evenly it scrolls has not been measured
on a phone yet.

## Build and check

```sh
open iosApp/HafxStudio.xcodeproj        # then Run; the shared code is built by a build phase (needs a JDK, 17 or newer)
ENABLE_IOS=1 ./gradlew :core:iosSimulatorArm64Test :ui:iosSimulatorArm64Test
```

The iOS targets exist only with `ENABLE_IOS=1`, so no other build downloads the Kotlin/Native compiler. The bundle ID,
the team and the version are in `iosApp/Configuration/App.xcconfig`. `ios.yml` runs all of the above and
`tools/ci/ios-walkthrough.sh`, which goes through a first run on an iPhone 12 mini and an iPad.

A simulator has no motor. CI proves that Core Haptics accepts every effect and reads every exported file; only a
phone proves how they feel ([DEVICE_CHECKS.md](../DEVICE_CHECKS.md)).
