# Changelog

All notable changes to this project are documented in this file.

## [Unreleased]

### Added

- Imported the supplied Stage 1 Android TV launcher source (`com.nyota.tv`) at
  the repository root.
- Added a verified Gradle wrapper pinned to Gradle 8.12 (AGP 8.7.3, Kotlin
  2.0.21, JDK 17).
- Added `.gitignore` for Gradle, Android Studio, local SDK configuration and
  build artefacts.
- Added repository build, test and sideload instructions to `README.md`.
- Added stable view IDs for the favourites grid, apps grid, app count and
  refresh button.
- Added instrumentation tests for home rendering, favourites persistence
  (non-destructive, restores existing preferences) and Leanback app discovery.
- Added AndroidX Test dependencies and documented the connected-test command.

### Changed

- Moved the handoff and resume documents into `docs/`.
- Removed the redundant Stage 1 source ZIP and visual-assets ZIP; their
  contents are now tracked as source files and resources. The standalone
  duplicate `visual-assets/` directory was removed in favour of
  `design-assets/` plus `app/src/main/res/`.

### Fixed

- `MainActivity.createGrid`: the `columnCount` parameter shadowed the
  `GridLayout.columnCount` property, causing a `'val' cannot be reassigned`
  Kotlin compile error. The property is now assigned explicitly.
- Empty-favourites hint was added to `GridLayout` with `width = 0` and no
  column weight. It wrapped to one character per line and grew to 614 px tall,
  pushing the “All applications” header and app grid off-screen. The hint now
  uses a weighted column span.
- App tiles relied on `GridLayout` weight for width. A single favourite (or a
  partially filled row) stretched to the full grid width. Tiles now use a
  deterministic column width derived from the screen width and column count.
- Tile content overflowed the fixed 132 dp tile height: the icon top padding
  collapsed, the label was clipped and the favourite star sat on the bottom
  edge. Tiles now use a 70 dp rounded icon well, a 36 dp label row with the star
  beside the label, and 8 dp top/bottom padding. Tile height remains 132 dp.
- The app grid viewport was shorter than one tile row, clipping the first row
  of labels. Hero/heading spacing was tightened and root padding reduced so a
  complete app row is visible at 1080p.

### Changed

- App icons now render inside a consistent 70 dp dark rounded well with rounded
  corners, without altering the installed applications' actual icons.

### Verified

- `./gradlew :app:assembleDebug` — success; produced
  `app/build/outputs/apk/debug/app-debug.apk`.
- `./gradlew :app:testDebugUnitTest` — success.
- Installed and exercised on a Mi TV Stick (1080p, Android TV, Android 9 /
  API 28) over ADB:
  - HOME chooser offers Nyota TV; activity launches.
  - 6 Leanback apps discovered and rendered.
  - D-pad focus reaches the Refresh button and app tiles; the grid scrolls.
  - MENU toggles a favourite; the favourites row updates correctly.
  - Launching YouTube from its tile opened `com.google.android.youtube.tv`;
    Back returned to Nyota TV.
- `./gradlew :app:connectedDebugAndroidTest` — 3 tests passed on the stick.
  The connected-test task uninstalls the app afterwards; reinstall the debug
  APK to continue using it.
- The five-section navigation, Protection, Quick Settings and System Settings
  screens are not implemented in Stage 1; only the home/favourites/apps screen
  exists.
