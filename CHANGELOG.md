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

### Verified

- `./gradlew :app:assembleDebug` — success; produced
  `app/build/outputs/apk/debug/app-debug.apk`.
- `./gradlew :app:testDebugUnitTest` — success.
- No emulator or physical-device testing has been performed yet.
