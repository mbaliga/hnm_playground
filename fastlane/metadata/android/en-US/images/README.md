# images/

- `icon.png`: 512 x 512, no transparency. Present.
- `featureGraphic.png`: 1024 x 500, no transparency. **Needed before the first upload.**
- `phoneScreenshots/`: 2 to 8 pictures, each side 320 to 3840 px, no transparency. **Needed before the first upload.**

Every run of the "Android APK" workflow uploads `first-run-pictures`, taken on an emulator: the first screen,
an effect just made, From a sound, the editor and Device. They show the real app and can stand in, but a
haptics app is best shown with real work on screen:

1. Make, just after "rain on a tin roof".
2. From a sound, with a drum loop loaded.
3. The timeline with a saved effect.

```sh
adb exec-out screencap -p > shot.png
magick shot.png -background black -alpha remove -alpha off phoneScreenshots/01.png
```
