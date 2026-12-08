# Nyota TV

A native Android TV launcher for Android 9 (API 28) and later, intended for
sideload installation. Dark, minimal UI with a restrained gold star identity.
Distribution is sideload-only; Nyota TV is not published on Google Play.

The product adds DNS-only WireGuard protection (Nyota Protect), an AdGuard Home
DNS resolver, a FastAPI management service (Nyota Control) and a private web
administration interface (Nyota Admin). This repository currently contains the
**five-section launcher** and **Nyota Control backend** (sub-projects 1–2);
DNS, Android protection, the admin UI and release signing are delivered in
later sub-projects.

See [`docs/HANDOFF_AND_IMPLEMENTATION_PLAN.md`](docs/HANDOFF_AND_IMPLEMENTATION_PLAN.md)
for the product decisions, architecture, milestones and security requirements,
and [`docs/AGENT_RESUME_PROMPT.md`](docs/AGENT_RESUME_PROMPT.md) for the
continuation brief.

## Current status

The five-section launcher is implemented and device-verified on a **Mi TV Stick
running Android 9 (API 28)**:

- Five sections: **Home**, **All Apps** (A–Z/Z–A sorting, All/Favourites/Other
  filters and search), **Protection**, **Quick Settings** and **System
  Settings**.
- Home shows favourites, an honest protection summary and an app preview.
- Protection is shown truthfully as **Not configured** until Nyota Control and
  Nyota Protect exist; real tunnel/DNS/backend states are wired in sub-project 5.
- Quick Settings and System Settings open the TV’s native Android settings
  screens and fall back to the main Settings screen when a specific screen is
  unavailable.
- Unit tests cover app-list filtering/sorting/search, protection states and
  responsive layout. Instrumentation tests cover the shell, sections, search,
  settings shortcuts, favourites, app discovery and focus.
- Debug APK builds with the included Gradle wrapper and installs successfully.

**Nyota Control backend** (sub-project 2) lives in `backend/` and includes the
FastAPI API, SQLite model and migrations, admin sessions/CSRF, one-time
enrolment, device credentials, heartbeat/revocation, WireGuard peer
reconciliation, policies, audit and health checks. It is deployed on
`production server` on the dedicated `wg-nyota` interface. See
[`backend/README.md`](backend/README.md) and the
[`production server runbook`](backend/deploy/production-runbook.md).

**Nyota Admin** is served at `https://admin.nyota.tands.co.ke/admin` with TOTP
MFA, owner/admin user management, allowlists, system health and an owner-only
opt-in 24-hour query view. Admin access is restricted to Tailscale; the public
API is `https://nyota.tands.co.ke/api/v1`. A separate Nyota AdGuard instance
handles DNS filtering; the existing `wg0` and AdGuard services were not
modified. Distribution remains sideload-only; no Google Play.

**Nyota Protect** (sub-project 5) is now implemented: TV-initiated pairing with
admin authorisation, on-device WireGuard key generation, Android Keystore
storage, DNS-only tunnel routing, heartbeats/config-version sync and real
Protection Centre states. The backend pairing endpoints and admin pending-device
section are deployed on `production server`. See
[`docs/nyota-protect-runbook.md`](docs/nyota-protect-runbook.md). A subsequent
P0 and TV UX refinement is recorded in
[`docs/nyota-refinement-notes.md`](docs/nyota-refinement-notes.md). Release signing is configured with a local keystore; the signed release APK
builds and verifies. Distribution stays sideload-only.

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
├── backend/                      Nyota Control FastAPI service and deploy examples
├── design-assets/                Brand source files and asset guide
├── docs/                         Handoff, specs, plans and resume prompt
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
