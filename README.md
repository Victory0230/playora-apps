# OverBoost X

A gaming companion for Android 10 and later, without root. Kotlin and Jetpack Compose.

Every switch, slider and button does something that can be checked. What Android does not allow is not offered.

## Build

Android Studio Ladybug or later, JDK 17: open this folder, wait for the sync, press Run.
From a terminal: `./gradlew assembleRelease` gives `app/build/outputs/apk/release/app-release-unsigned.apk`.

## Where things are

| Path | What |
|---|---|
| `SystemTweaks.kt` | Do Not Disturb and sync: change, read back, restore |
| `SessionService.kt` | Running session: panel, edge strips, display request, live report |
| `SelfCheck.kt` | "Check this phone" |
| `DeviceStats.kt` | All measurements |
| `GameLibrary.kt`, `Model.kt` | Games and one profile per game |
| `drag/` | Headshot Analyzer: simulator, measuring, calibration |
| `ui/` | Screens |

All under `app/src/main/java/al/overboost/x/`.

More: [what works and what cannot](docs/FEATURES.md), [the sensitivity algorithm](docs/ALGORITHM.md), [testing](docs/TESTING.md).
