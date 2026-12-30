# Home-screen widgets

HAfx Studio on Android has six home-screen widgets. They work in any launcher. They add no permission, no network
access, no library and no tracking.

> **Status:** built and photographed on an emulator at six sizes, in light, dark and 150% text, with and
> without content. How a pattern
> *feels* from the home screen has not been checked on a phone. See "Needs a phone".

| Widget | Shows | A press |
|---|---|---|
| Effect pads | One, two, four or six built-in effects, each with its shape | Feels that effect |
| Pattern of the day | One of the app's patterns per day: name, description, how it plays here, its shape | "Feel it" feels it; the rest opens it in the editor |
| Recently felt | The last one to five effects felt, with when | A row feels it again; elsewhere opens Feel |
| Pattern shape | How strong and how sharp the last felt effect is, drawn | Opens it in the editor |
| This phone's haptics | How many composition primitives the vibrator reports, which ones, amplitude control, predefined effects | Opens Device |
| Library at a glance | How many effects are on each shelf of Feel, and how this phone plays them | Opens Feel |

## Where the data comes from

- `FeelTestCatalog` (`core`): the app's own patterns. The built-ins and starter effects on Feel, and the motions,
  textures and materials in Make. Each has a stable id.
- `RecentlyFeltStore`: the only new file. Five lines of id and time in `noBackupFilesDir/widgets/recently-felt.txt`.
  It never goes into a backup. A damaged file reads as fewer rows.
- `AndroidWorkspaceStore`: the saved library, counted only. If it can't be read, the widget says so and shows "?",
  not 0.
- `AndroidHaptics.probe`: what the vibrator reports, the same probe the player uses.

## Private by default

- A widget never shows the name of an effect somebody made, changed or imported. `FeelTestCatalog.matching` only
  knows exact copies of what comes with the app, so nothing else can be recorded. "Yours" is a number.
- No device model or identifier is shown.

## What a press may do

- A pad plays one of six fixed, short, built-in effects (`EffectPads.DEFAULT_IDS`), with its paired tone if it has
  one, as Feel does. Nothing plays without a press.
- A press opens `FeelActivity`, a small see-through screen, because Android 12+ drops a vibration from an app in the
  background. It is not exported, takes only a known id, ends by itself within five seconds, and stops the motor and
  the sound when it closes.
- Opening a pattern replaces the draft in the editor, as opening one from Feel does. Undo brings the draft back.
- Everything that opens the app goes through `WidgetOpen`, an alias that is not exported. The app reads a widget's
  request only through it, and only once: turning the phone or coming back from Recents does not load it again.

## Sizes and text

- `WidgetPlans` (`core`, no Android in it) decides what fits. `Measure` gives it the real height and width of the
  words at the person's text size. A line that doesn't fit is left out whole. The exceptions are a pattern's own long
  name at the smallest sizes, which may end in "…".
- Each widget is drawn for the exact sizes the launcher reports, and for a list of common ones as a fallback.
- Every button and row is at least 48 dp tall where the widget is.
- The words live in `res/values/strings.xml`. TalkBack reads one description for the whole widget and one for each
  button or row.
- The night colours are the app's own. The app has no day palette, so the day colours are new.

## When they redraw

- When their data changes: a play, or a change to the library.
- When the app starts, when the widget is resized, and when the language, time or time zone changes.
- Pattern of the day sets one inexact alarm for local midnight. It does not wake the phone and needs no permission.
  It can come late, so the widget always prints the date it is for.
- Nothing polls. `updatePeriodMillis` is 0.
- A new text size shows at the next redraw.

## Tests

`WidgetLogicTest` and `FeelTestCatalogTest` in `core` cover sizes, counts, empty and damaged files, privacy and the
pad list. They run with `:core:jvmTest`.

## Needs a phone

1. A pad, "Feel it" and a recent row play from the home screen, with no flash beyond the "Feeling …" label. Quick
   presses replace each other.
2. After a widget has started the app, the app icon brings the same task forward, not a second one.
3. "Recently felt" and "Pattern shape" follow a play in the app within a second or two.
4. Pattern of the day changes after midnight under the maker's battery manager.
5. TalkBack reads each widget, row and button as described.
6. The day colours, and all of it on a real wallpaper.
