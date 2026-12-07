# Nyota TV

A native Android TV launcher for Android 9 (API 28) and later, intended for
sideload installation. Dark, minimal UI with a restrained gold star identity.

The long-term product adds DNS-only WireGuard protection (Nyota Protect), an
AdGuard Home DNS resolver, a FastAPI management service (Nyota Control) and a
private web administration interface (Nyota Admin). This repository currently
contains the **Stage 1 launcher foundation**; the protection, DNS, backend and
admin components are not implemented yet.

See [`docs/HANDOFF_AND_IMPLEMENTATION_PLAN.md`](docs/HANDOFF_AND_IMPLEMENTATION_PLAN.md)
for the product decisions, architecture, milestones and security requirements,
and [`docs/AGENT_RESUME_PROMPT.md`](docs/AGENT_RESUME_PROMPT.md) for the
continuation brief.

## Current status

Stage 1 has been imported and verified on Linux:

- Debug APK builds successfully with the included Gradle wrapper.
- Unit and instrumentation tests pass on a **Mi TV Stick running Android 9
  (API 28)**:
  - `:app:testDebugUnitTest` — 1 unit test.
  - `:app:connectedDebugAndroidTest` — 3 instrumentation tests covering home
    rendering, favourites persistence and Leanback app discovery.
- Installed and exercised on the stick over ADB: HOME chooser, app discovery,
  D-pad focus, grid scrolling, MENU-to-favourite and launching an app from a
  tile all work (YouTube launched; Back returned to Nyota TV).
- Stage 1 has only the home/favourites/all-apps screen. The five-section
  navigation, Protection, Quick Settings and System Settings screens described
  in the handoff are **not implemented yet**.
- Layout defects and one compile error in the supplied source were fixed (see
  `CHANGELOG.md`).

## Requirements

- JDK 17 (required by Android Gradle Plugin 8.7.3)
- Android SDK Platform 35 (`compileSdk`/`targetSdk` 35)
- Android SDK Build Tools 34 or newer
- Android TV emulator or physical Android TV device
- Gradle is **not** required system-wide: the wrapper pins Gradle 8.12

Create `local.properties` with your SDK location (it is git-ignored):

```properties
sdk.dir=/path/to/Android/Sdk
```

Android Studio creates this file automatically when the project is opened.

## Build and test

```bash
export JAVA_HOME=/path/to/jdk-17
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest   # requires a connected device
```

Note: `connectedDebugAndroidTest` installs the app, runs the tests, and then
uninstalls both the app and test APK. Reinstall the debug APK afterwards.

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Sideload

Enable developer options and USB/network debugging on the TV, then:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Select Nyota TV as the Home app through the device's Home-app chooser or
Android settings. Behaviour varies by TV manufacturer.

## Project layout

```text
├── app/                          Android application module
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/nyota/tv/
│       │   │   ├── MainActivity.kt
│       │   │   ├── data/         App discovery and favourites
│       │   │   └── ui/           Focusable app tile
│       │   └── res/              Theme, strings, vectors, wallpaper, banner
│       └── test/                 JVM unit tests
├── design-assets/                Brand source files and asset guide
├── docs/                         Handoff, implementation plan and resume prompt
├── gradle/wrapper/               Pinned Gradle wrapper (8.12)
├── build.gradle.kts              Root build configuration (AGP 8.7.3)
├── settings.gradle.kts
└── gradle.properties
```

## Compatibility notes

- `minSdk = 28` (Android 9), `targetSdk = 35`.
- The manifest declares a package-visibility query for Leanback launchable
  applications rather than requesting broad package visibility.
- Stage 1 discovers apps exposing `CATEGORY_LEANBACK_LAUNCHER`. Apps without a
  TV launcher activity may not appear.
- Some Android TV manufacturers customise or restrict HOME-app selection and
  background execution. Test on each target device family.
