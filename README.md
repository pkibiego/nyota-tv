# Nyota TV

A native Android TV launcher for Android 9 (API 28) and later, intended for
sideload installation. Dark, minimal UI with a restrained gold star identity.
Distribution is sideload-only; Nyota TV is not published on Google Play.

The product adds DNS-only WireGuard protection (Nyota Protect), an AdGuard Home
DNS resolver, a FastAPI management service (Nyota Control) and a private web
administration interface (Nyota Admin). The launcher, the backend, the admin UI,
release signing and the on-device protection client are all implemented.

See [`docs/HANDOFF_AND_IMPLEMENTATION_PLAN.md`](docs/HANDOFF_AND_IMPLEMENTATION_PLAN.md)
for the product decisions, architecture, milestones and security requirements,
and [`docs/AGENT_RESUME_PROMPT.md`](docs/AGENT_RESUME_PROMPT.md) for the
continuation brief.

## Current status

## Design and brand

Brand guidelines and the design system live in [`DESIGN.md`](DESIGN.md) (product truth in
[`PRODUCT.md`](PRODUCT.md)). The Android Views design kit is
`app/src/main/java/com/nyota/tv/ui/kit/`.

## Protection modes

Fresh installs default to **Public AdGuard DNS**: one tap turns on DNS filtering through
AdGuard's public resolvers (`94.140.14.14` / `94.140.15.15`) using a built-in local
DNS-only relay — no account or backend required. **Nyota private** keeps the existing
WireGuard DNS-only path to a Nyota Control server chosen in *Protection → More actions*;
paired TVs migrate to private mode automatically. Both modes hide the Home protection card
once DNS has been verified active and show a private-DNS bypass warning when relevant.


**Version 0.3.3** (`versionCode` 6), device-verified on a **Mi TV Stick
(Android 9 / API 28)** and a **Mi Box S 4K (Android 12 / API 31)**. 19
instrumented tests plus the JVM suite are green on the Android 12 box.

### Navigation

There is no left rail. Everything hangs off the top bar, which carries the
brand, the live status chips (network, clock, protection) and two entries:

- **Other apps** — opens the app list.
- **Gear** — opens the **Settings** hub: *Protection*, *Quick Settings*
  (*Wi-Fi, Bluetooth, Display, Sound, Installed apps*) and *System Settings*
  (*Network & Internet, Date & Time, Accessibility, About*).

Content uses the full screen width; grid columns and tile widths are derived
from it in `ui/LauncherLayout.kt`.

Pressing **HOME** always returns to the home section. As the default launcher
this activity stays top-most, so Android re-delivers a `MAIN`/`HOME` intent via
`onNewIntent` instead of starting a new task; firmwares that hand the raw key to
the activity are covered in `onKeyUp` as well.

### Home

Top to bottom: **Favourites**, **Games**, the **Protection** card, **Recently
opened** and a *Browse all apps* button.

- Favourites are toggled with `MENU` (or `BUTTON_Y`) on any tile.
- **Games** lists every launchable app whose application declares
  `CATEGORY_GAME` *or* the legacy `android:isGame` / `FLAG_IS_GAME` flag — most
  sideloaded games only carry the latter. The row and its heading disappear when
  a TV has no games.
- The **Protection** card hides itself once DNS filtering is genuinely active
  (tunnel connected *and* a DNS probe verified inside the freshness window). The
  top-bar chip keeps reporting state, and Protection stays reachable from the
  gear.

### All Apps

A–Z/Z–A sorting, All/Favourites/Other filters and search. The soft keyboard only
opens when the search field is selected, never on focus, and the D-pad behaves:

- `DOWN` from the search field leaves it for the app grid (the IME is dismissed
  first).
- `UP` from the first grid row returns to the field.
- Closing the keyboard (its own Search key, or BACK) drops focus straight into
  the grid.
- `MENU` on a tile toggles its favourite state.

### Protection

Real tunnel/DNS/backend states, TV-initiated pairing with admin approval,
on-device WireGuard key generation, Android Keystore storage and DNS-only
tunnel routing. See [`docs/nyota-protect-runbook.md`](docs/nyota-protect-runbook.md);
earlier P0 and TV UX refinements are recorded in
[`docs/nyota-refinement-notes.md`](docs/nyota-refinement-notes.md).

Once VPN permission has been granted and the device has connected (or paired),
`autoConnect` is stored and `BootReceiver` restarts the service on
`BOOT_COMPLETED`; `disconnect()` and backend revocation clear it, so a
deliberate disconnect is respected across reboots. The service returns
`START_STICKY`, re-registers a connectivity callback for in-session recovery and
exposes `GoBackend.setAlwaysOnCallback` for Android's system *always-on VPN*.

Note that `adb shell am force-stop` (or Settings → Force stop) puts the package in
the *stopped* state, which suppresses implicit broadcasts — including
`BOOT_COMPLETED` — until the app is opened again.

**Nyota Control backend** lives in `backend/`: FastAPI, SQLite model and
migrations, admin sessions/CSRF, one-time enrolment, device credentials,
heartbeat/revocation, WireGuard peer reconciliation, policies, audit and health
checks. It is deployed on `production server` on the dedicated `wg-nyota` interface. See
[`backend/README.md`](backend/README.md) and the
[`production server runbook`](backend/deploy/production-runbook.md).

**Nyota Admin** is served at `https://admin.nyota.tands.co.ke/admin` with TOTP
MFA, owner/admin user management, allowlists, system health and an owner-only
opt-in 24-hour query view. Admin access is restricted to Tailscale; the public
API is `https://nyota.tands.co.ke/api/v1`. A separate Nyota AdGuard instance
handles DNS filtering; the existing `wg0` and AdGuard services were not modified.
Distribution remains sideload-only; no Google Play.

## Requirements

- JDK 17 (required by Android Gradle Plugin 8.7.3). The default `java` on newer
  distributions is not usable; always export `JAVA_HOME` pointing at a 17 JDK.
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

Note: `connectedDebugAndroidTest` installs the debug APK, runs the tests, and
then uninstalls both the app and test APK. On a device that already runs the
signed release build the debug install fails with
`INSTALL_FAILED_UPDATE_INCOMPATIBLE`, so the release app has to be removed first
— which deletes its app data (pairing and favourites). Prefer running the suite
on a spare device.

The signed release build (local keystore in `keystore/`, git-ignored):

```bash
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

The APKs are written to `app/build/outputs/apk/{debug,release}/`.

## Sideload and make it the Home app

Enable developer options and USB/network debugging on the TV, then:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

Selecting Nyota TV as the Home app varies by firmware:

```bash
# Works on some devices:
adb shell pm set-home-activity com.nyota.tv/.MainActivity

# Xiaomi/Google TV builds ignore the preference and keep resolving to Google's
# launcher; disabling it hands HOME to Nyota (both commands are reversible):
adb shell pm disable-user --user 0 com.google.android.tvlauncher
adb shell pm enable     --user 0 com.google.android.tvlauncher   # to undo
```

## Project layout

```text
├── app/                          Android application module
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/nyota/tv/
│       │   │   ├── MainActivity.kt      shell, top bar, sections, HOME handling
│       │   │   ├── applist/             filter/sort/search state
│       │   │   ├── data/                app discovery, favourites, recents
│       │   │   ├── protection/          pairing, WireGuard, config, diagnostics
│       │   │   ├── system/              connectivity and settings launchers
│       │   │   └── ui/                  status bar, tile grid/tile, layout, screens
│       │   └── res/              Theme, strings, vectors, wallpaper, banner
│       ├── test/                 JVM unit tests
│       └── androidTest/          Instrumented launcher tests
├── backend/                      Nyota Control FastAPI service and deploy examples
├── design-assets/                Brand source files and asset guide
├── docs/                         Handoff, specs, plans and runbooks
├── gradle/wrapper/               Pinned Gradle wrapper (8.12)
├── build.gradle.kts              Root build configuration (AGP 8.7.3)
├── settings.gradle.kts
└── gradle.properties
```

`ui/NavRailView.kt` is the retired five-section rail: it compiles but is no
longer referenced by the shell.

## Compatibility notes

- `minSdk = 28` (Android 9), `targetSdk = 35`.
- The manifest declares a package-visibility query for Leanback launchable
  applications rather than requesting broad package visibility.
- App discovery queries both `CATEGORY_LEANBACK_LAUNCHER` and the phone
  `CATEGORY_LAUNCHER`, because some TV apps declare only one of them. Packages
  with no launchable activity at all (some games) cannot be listed or started.
- Games are detected from `ApplicationInfo.category == CATEGORY_GAME` or
  `FLAG_IS_GAME`; sideloaded titles frequently set only the legacy flag, and
  `android:appCategory="game"` maps to category `0`.
- Some Android TV manufacturers customise or restrict HOME-app selection and
  background execution (see the command above). Test on each target device
  family.
