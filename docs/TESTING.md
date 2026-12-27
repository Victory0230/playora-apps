# Testing

## On your phone, 5 minutes

1. **Settings, Check this phone, Start the check.** It tries every function and shows the result.
2. **Display, Test … Hz on this screen.** Shows the rate the display really reached.
3. **Start a game.** Swipe down: Do Not Disturb should be on. Touch the coloured edges: nothing should happen in the game.
4. **Go back to OverBoost X.** "Session running" lists what is on now. Turn Do Not Disturb off yourself and the line changes to Off.
5. **END SESSION.** Do Not Disturb, sync, brightness and display rate go back.
6. **Touch, Headshot Analyzer, START TEST.** Repeat it and compare.

## Automatic

- `./gradlew testReleaseUnitTest`: 17 tests of the measuring, the calibration and the choice of display rate.
- `test/controls.sh 34` on an emulator: `ControlsTest.kt` presses the controls from outside and compares each effect with `dumpsys`, `settings` and the stored profile, never with what the app says about itself.
- `test/screens.sh`: plays two rounds in the simulator with a machine finger and takes pictures.

GitHub Actions runs all of it on Android 10, 14 and 16 after every push.

## Not covered

Emulators have a 60 Hz display, no Game Turbo and no real game. 90 and 120 Hz, HyperOS, Free Fire itself and a human hand need a real phone.
