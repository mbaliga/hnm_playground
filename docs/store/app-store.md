# HAfx Studio: App Store Connect answer sheet

The listing text is the one in `fastlane/metadata/android/en-US/`; only what differs on Apple's side is here.

| | |
|---|---|
| Bundle ID | `dev.hnm.workbench.ios` (**decide before the first upload**; one line in `iosApp/Configuration/App.xcconfig`) |
| Version | `1.0.0`, build `31`, the same as Android |
| Devices | iPhone and iPad, iOS 16 or later. Haptics need an iPhone; no iPad has a motor |
| Category | **Developer Tools**, second choice Graphics & Design |
| Subtitle (30 characters) | `Make haptics you can feel` |
| Privacy policy | the same address as Android |

- **App privacy:** *Data Not Collected*. The app makes no connections. `PrivacyInfo.xcprivacy` says the same, and names
  the two system calls the Kotlin runtime makes (file times, time since boot).
- **Permissions:** none. Files come in through the system's own picker and share sheet, as copies.
- **Encryption:** none beyond the system's; answered in `Info.plist`.
- **Age rating:** answer No throughout.
- **Review note:** "Haptics can be felt on an iPhone only. On an iPad effects are drawn and played as sound."

## Before the first upload

- [ ] Join the Apple Developer Program and put the team ID in `App.xcconfig`.
- [ ] Decide the bundle ID.
- [ ] Go through the iPhone and iPad parts of `DEVICE_CHECKS.md`.
- [ ] Archive in Xcode with the current SDK the store asks for, and upload to TestFlight first.
- [ ] Screenshots: 6.9-inch iPhone and 13-inch iPad.
