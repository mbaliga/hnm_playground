# HAfx Studio: Play Console answer sheet

Only the differences from `Personal-Tracker/store/HOUSE_DEFAULTS.md`.

| | |
|---|---|
| Application ID | `dev.hnm.workbench.android` (**decide before the first upload**, see below) |
| Version | `1.0.0`, version code `31` (from `gradle.properties`) |
| Target / minimum | API 36 (Android 16) / API 31 (Android 12) |
| Category | **Tools** |
| Tags | haptics, vibration, audio, design tool, developer tools |
| Contact email | `haptics@asystemofcells.com` |
| Website | `https://asystemofcells.com/haptics` |
| Privacy policy | `https://asystemofcells.com/haptics/privacy` (text in `privacy-policy.md`) |

## The application ID is still open

The code uses `dev.hnm.workbench.android`. The other apps in the house use `com.asoc.<name>`, and pull
request #6 proposes `com.asoc.hafxstudio`. **Play fixes the ID for ever at the first upload.** Changing it is
one line in `androidApp/build.gradle.kts`, plus the package name in `privacy-policy.md` and in
`tools/ci/emulator-smoke.sh`; phones with a side-loaded build keep the old app beside the new one.

## Data safety

**No data collected. No data shared.**

| Question | Answer |
|---|---|
| Does the app collect or share any of the required user data types? | **No** |
| Encrypted in transit? | Not asked once the first answer is No |
| Way to request deletion? | Not asked; effects are deleted in the app, or by uninstalling |

The app has no `INTERNET` permission. Sound files are read on the phone only when chosen, turned into haptics
there, and not kept. Android's own device backup may include saved effects; that is the user's backup, not
collection by the developer.

## Permissions

| Permission | Why | Play form? |
|---|---|---|
| `VIBRATE` | To play the effect being designed. | No |

Files are opened and saved through Android's own picker, which needs no permission.

## App content

- Ads: **No**. In-app purchases: **No**. Account or sign-in needed: **No**, all features open on first launch.
- Content rating: *Utility, Productivity, Communication, or Other*, answer No throughout. Expected: Everyone.
- Target audience: 18 and over (a design and developer tool; keeps it out of the Families policy).
- Generative AI: descriptions are matched by fixed rules on the phone. There is no AI model in the app, so don't
  describe it as AI in the listing.
- Government, financial, health, news: No.

## Before the first upload

- [ ] Decide the application ID.
- [ ] Save the four signing secrets, run *Signed release (Play upload)*, download the signed `.aab`.
- [ ] Put the privacy policy at its address.
- [ ] Add the feature graphic and screenshots (`fastlane/metadata/android/en-US/images/README.md`).
- [ ] Go through `DEVICE_CHECKS.md` on a phone.
- [ ] On a personal developer account: a closed test with 12 testers for 14 days comes before production.

## F-Droid

Licensed under Apache-2.0, one permission, no proprietary libraries. Nothing known blocks it.
