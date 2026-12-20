# Building, running and testing

How to build Digital Diary from source, install it on a device or emulator, and run its tests. How the code is organised is in [ARCHITECTURE.md](ARCHITECTURE.md).

## Requirements

| Tool | Version |
|---|---|
| JDK | 17 (required by Android Gradle Plugin 8.13) |
| Android SDK | Platform 35 (`compileSdk`) and matching build tools |
| Android Studio | A release that supports AGP 8.13 (Narwhal 3 Feature Drop, 2025.1.3, or newer) |
| Gradle | 8.14.9, downloaded automatically by the wrapper (`./gradlew`) |
| Device / emulator | Android 5.0 (API 21) or newer |

The SDK location comes from `local.properties` (`sdk.dir=...`) or the `ANDROID_HOME` environment variable. Android Studio writes `local.properties` for you; for command-line builds on a new machine, create it or export `ANDROID_HOME`.

## Build, run and test

Run these from the project root. The path contains spaces, so quote it when you `cd`.

```sh
# Debug APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleDebug

# Build and install on a connected device or running emulator, then launch it
./gradlew installDebug
adb shell am start -n io.github.satyanshs.digitaldiary/.LauncherDefault

# JVM unit tests -> app/build/reports/tests/testDebugUnitTest/index.html
./gradlew testDebugUnitTest

# Instrumented tests (needs a connected device or emulator)
./gradlew connectedDebugAndroidTest

# Android Lint -> app/build/reports/lint-results-debug.html
./gradlew lintDebug
```

**Screenshots while testing.** Every window is marked `FLAG_SECURE`, so screenshots, screen recordings and screenshot-based UI tests show a black screen. For a debug build that allows them, add `-PallowScreenshots`:

```sh
./gradlew installDebug -PallowScreenshots
```

This only sets `BuildConfig.SECURE_WINDOWS` to `false` in debug builds; release builds always protect the screen. Build again without the flag before using the app for real.

There is no release signing configuration in the project, so `./gradlew assembleRelease` produces an unsigned APK that must be signed before it can be installed. Release builds are shrunk with R8 (`minifyEnabled`, `shrinkResources`; rules in `app/proguard-rules.pro`), which also strips `Log.v/d/i` calls; the release APK is about 2.5 MB.

## Android Studio

1. **File > Open** and select the project root folder (the one containing `settings.gradle`).
2. If prompted, set the Gradle JDK to 17 or newer (**Settings > Build, Execution, Deployment > Build Tools > Gradle > Gradle JDK**).
3. Let the Gradle sync finish, pick a device, and run the `app` configuration.
