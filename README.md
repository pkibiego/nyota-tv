# Nyota TV

A native Android TV launcher for Android 9 (API 28) and later, intended for
sideload installation. Dark, minimal UI with a restrained gold star identity.
Distribution is sideload-only; Nyota TV is not published on Google Play.

The product adds DNS-only protection: AdGuard public DNS by default for anyone,
and a private DNS-only WireGuard path to a family AdGuard Home resolver backed by
a FastAPI management service (Nyota Control) and a private web administration
interface (Nyota Admin).

See [`PRODUCT.md`](PRODUCT.md) and [`DESIGN.md`](DESIGN.md) for product truth and
the brand/design system, [`docs/HANDOFF_AND_IMPLEMENTATION_PLAN.md`](docs/HANDOFF_AND_IMPLEMENTATION_PLAN.md)
for the architecture and security requirements, and
[`docs/AGENT_RESUME_PROMPT.md`](docs/AGENT_RESUME_PROMPT.md) for the
continuation brief.

## Current status

**Version 0.5.2** (`versionCode` 13), device-verified on a **Mi TV Stick
(Android 9 / API 28)** and a **Mi Box S 4K (Android 12 / API 31)**. The JVM suite
and 31 instrumented tests are green; the release APK is signed with the local
keystore and installed on both TVs (private pairing preserved across upgrades).

## Design and brand

- [`PRODUCT.md`](PRODUCT.md) — product truth, users and constraints.
- [`DESIGN.md`](DESIGN.md) — brand guidelines, voice, colour tokens, 10-foot type
  scale, focus/motion/accessibility rules and copy reference.
- `design-assets/brand/` and `design-assets/ASSET_GUIDE.md` — source marks,
  palette and asset notes.
- `app/src/main/java/com/nyota/tv/ui/kit/` — the Android Views design kit
  (`NyotaTheme`, `NyotaButton`/`NyotaSegmentedButton`, cards/rows/status chips,
  scrimmed `NyotaBackdrop`, `NyotaDialog`, `NyotaMotion` progress star).

All launcher screens use the kit: sentence-case controls, 14–30 sp type scale,
2 dp gold focus rings, and a dark scrim over the wallpaper so content never sits
on bright wallpaper areas.

## Protection modes

- **Public AdGuard DNS** (default for fresh installs) — one tap, no account.
  A built-in local `VpnService` relay forwards DNS to AdGuard's public resolvers
  (`94.140.14.14` / `94.140.15.15`) and routes only those two `/32` addresses
  through the VPN; all other traffic stays direct. UDP and minimal TCP DNS are
  relayed through protected upstream sockets; queries are never logged.
- **Nyota private** — the original DNS-only WireGuard tunnel to the household's
  Nyota Control server/AdGuard Home, with TV-initiated pairing and admin
  approval. Existing paired TVs migrate to private mode automatically when they
  upgrade, and their pairing/config is preserved.
- Switch under **Protection → More actions** (*Use Nyota private* / *Use Public
  AdGuard DNS*); switching preserves a stored private pairing. Both modes hide
  the Home protection card once DNS has been verified active within the freshness
  window, show fail-open warnings when lookups can leak, and warn when Android
  Private DNS may bypass filtering. See
  [`docs/nyota-dns-fail-open.md`](docs/nyota-dns-fail-open.md).

### Navigation

There is no left rail. Everything hangs off the top bar, which carries the
brand (star vector + NYOTA wordmark), the live status chips (network, clock,
protection with tone dot) and two entries:

- **All apps** — opens the app list.
- **Settings** — opens the **Settings** hub: *Protection*, *TV shortcuts*
  (*Wi-Fi, Bluetooth, Display, Sound, Installed apps*) and *System settings*
  (*TV settings*, *Developer options*, *Date & Time*, *Accessibility*, *About*).

System settings shortcuts open the TV's own Android settings. *TV settings*
opens the device's main settings menu and *Developer options* opens the
development screen directly (verified on the Mi TV Stick). Settings actions that
resolve only to placeholder stubs or the generic chooser fall back to the main
TV settings menu.

The shell keeps a section back stack: **BACK** returns one level to the
parent/origin (TV shortcuts or System settings → Settings, Protection → where it
was opened from). Pressing **HOME** always resets to the Home section. As the
default launcher this activity stays top-most, so Android re-delivers a
`MAIN`/`HOME` intent via `onNewIntent`; firmwares that hand the raw key to the
activity are covered in `onKeyUp`.

Content uses the full screen width; grid columns and tile widths are derived
from it in `ui/LauncherLayout.kt`.

### Home

Top to bottom: a compact **welcome** card when there are no favourites or
recent apps yet, **Favourites**, **Games**, the **Protection strip**, **Recently
opened** and *Browse all apps*. Empty rows and their headings are collapsed.

- Favourites, Games and Recently opened are horizontally scrolling rows of 16:9
  cards with a half-card peek at the edge. Cards use the app's TV banner when it
  has one, falling back to the app icon, with the label below and an animated
  focus ring/scale; focused cards scroll to a 48 dp leading inset and are never
  clipped. Section headings carry muted plural counts, and Recently opened takes
  up to 12 apps excluding favourites.
- Favourites are toggled with `MENU`, holding `OK`, or `BUTTON_Y` on any card;
  a floating `MENU Favourite | OK Open` hint appears while a card is focused on
  Home (hidden if it would overlap the card) and is dismissed permanently after
  the first favourite toggle. Favourite cards show a gold vector star badge.
- **Games** lists every launchable app whose application declares
  `CATEGORY_GAME` *or* the legacy `android:isGame` / `FLAG_IS_GAME` flag — most
  sideloaded games only carry the latter. The row and its heading disappear when
  a TV has no games.
- The **Protection strip** is a single ~56 dp row with a tone-coloured shield
  icon, bold status title, one-line detail and *View protection*. It hides itself
  once DNS filtering is genuinely active (relay/tunnel connected *and* a DNS
  probe verified inside the freshness window). The top-bar chip keeps reporting
  state with a semantic tone, and Protection stays reachable from Settings.
- The top bar is 64 dp high with 48 dp insets, a network icon + label, larger
  clock, pill protection chip with icon, and All apps/Settings icon buttons.

### All Apps

A–Z/Z–A sorting, All/Favourites/Other filters, search and a hint line. The soft
keyboard only opens when the search field is selected, never on focus, and the
D-pad behaves:

- `DOWN` from the filter/sort row focuses **Search** first (never skips it).
- `DOWN` from the search field leaves it for the app grid (the IME is dismissed
  first).
- `UP` from the first grid row returns to the search field; `UP` from Search
  returns to the active filter.
- Closing the keyboard (its own Search key, or BACK) drops focus straight into
  the grid.
- `MENU` or holding `OK` on a tile toggles its favourite state.

### Screensaver

**Nyota night sky** is an Android Daydream: a slow starfield, a wandering gold star, shooting
stars and a quiet clock that drifts across the screen (burn-in safe). Every minute a smiley moon
pops up and sticks its tongue out; on the hour a black hole swallows the sky and a white hole spits
it back out. Choose it under *Settings > Device
preferences > Screen saver*, or open that screen from *Settings > TV shortcuts > Screen saver*.
#### First-run setup

Android doesn't let an app make itself the screensaver without a special permission, so there are
two paths, and Nyota only acts **once** (it never overrides a screensaver you pick later):

- **With adb (recommended for installers):** run `scripts/enable-screensaver.sh [device]` after
  sideloading. It sets the screensaver directly and grants Nyota the permission
  (`WRITE_SECURE_SETTINGS`) so it can manage it itself. The same thing by hand:

  ```
  adb shell pm grant com.nyota.tv android.permission.WRITE_SECURE_SETTINGS
  adb shell settings put secure screensaver_components com.nyota.tv/.dream.NyotaDreamService
  adb shell settings put secure screensaver_enabled 1
  ```

  If only the `pm grant` line is run, Nyota applies the screensaver itself the first time Home opens.
- **Without adb:** the first time Home opens, a dialog asks *Use Nyota night sky as your screen
  saver?* and opens the system screen saver settings if the user agrees. Declining is remembered;
  *Settings > TV shortcuts > Screen saver* is always there later.

See [`DESIGN.md`](DESIGN.md) for the motion rules.

### Protection

- **Public mode** rows: *DNS relay*, *AdGuard DNS*, *Mode* ("Public AdGuard
  DNS"); one primary action *Turn on AdGuard DNS*. The relay runs in
  `PublicDnsVpnService`, verifies AdGuard reachability periodically and refreshes
  verification on relayed responses, and reports *DNS protection needs
  attention* if the relay stops or verification fails.
- **Private mode** rows: *VPN tunnel*, *DNS filtering*, *Protection server*;
  TV-initiated pairing shows a code and live expiry countdown ("Code expires in
  m:ss") for administrator approval in Nyota Admin; WireGuard keys are generated
  on device and stored encrypted with the Android Keystore. Config validation
  requires exactly one `/32` DNS route. See
  [`docs/nyota-protect-runbook.md`](docs/nyota-protect-runbook.md) and
  [`docs/nyota-refinement-notes.md`](docs/nyota-refinement-notes.md).
- **Reset protection** asks for confirmation before removing pairing, keys and
  tunnel, and returns the app to the public default (off).
- Status changes animate the star pulse (respecting animator duration scale) and
  use polite accessibility live regions.

Once VPN permission has been granted and the device has connected (or paired),
`autoConnect` is stored (separately for private and public modes) and
`BootReceiver` restarts the service on `BOOT_COMPLETED`; `disconnect()` and
backend revocation clear the relevant flag so a deliberate disconnect is
respected across reboots. `ProtectionService` remains the single foreground
service for both modes, returns `START_STICKY`, re-registers a connectivity
callback for in-session recovery, and exposes `GoBackend.setAlwaysOnCallback` for
Android's system *always-on VPN*. In public mode it skips backend heartbeats and
lets the local relay handle verification.

Note that `adb shell am force-stop` (or Settings → Force stop) puts the package in
the *stopped* state, which suppresses implicit broadcasts — including
`BOOT_COMPLETED` — until the app is opened again.

**Nyota Control backend** lives in `backend/`: FastAPI, SQLite model and
migrations, admin sessions/CSRF, one-time enrolment, device credentials,
heartbeat/revocation, WireGuard peer reconciliation, policies, audit and health
checks. It is deployed on the production server on the dedicated `wg-nyota` interface. See
[`backend/README.md`](backend/README.md) and the
[`production runbook`](backend/deploy/production-runbook.md).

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
on a spare device or the emulator, and disconnect other adb devices first so
tests only run on the intended one.

The signed release build (local keystore in `keystore/`, git-ignored):

```bash
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Installing the release APK with `-r` over an existing release install preserves
pairing and app data. The APKs are written to
`app/build/outputs/apk/{debug,release}/`.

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
│       │   │   ├── MainActivity.kt      shell, top bar, sections, back stack, HOME handling
│       │   │   ├── applist/             filter/sort/search state
│       │   │   ├── data/                app discovery, favourites, recents
│       │   │   ├── protection/          pairing, WireGuard, config, diagnostics, public relay
│       │   │   │   ├── publicdns/       DNS packet codec + DNS-only relay core
│       │   │   │   └── vpn/             ProtectionService, PublicDnsVpnService, manager
│       │   │   ├── system/              connectivity and settings launchers
│       │   │   └── ui/                  status bar, tiles, layout, screens, kit/
│       │   └── res/              Theme, strings, vectors, icons, wallpaper, scrim, banner
│       ├── test/                 JVM unit tests (including public DNS relay and mode logic)
│       └── androidTest/          Instrumented launcher/UI tests
├── backend/                      Nyota Control FastAPI service and deploy examples
├── design-assets/                Brand source files and asset guide
├── docs/                         Handoff, specs, plans, runbooks and critique history
├── gradle/wrapper/               Pinned Gradle wrapper (8.12)
├── build.gradle.kts              Root build configuration (AGP 8.7.3)
├── settings.gradle.kts
├── gradle.properties
├── PRODUCT.md                    Product truth and users
└── DESIGN.md                     Brand guidelines and design system
```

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
- Some Android TV manufacturers customise or restrict HOME-app selection,
  settings destinations and background execution (see the command above).
  Settings actions without a real system activity fall back to the main TV
  settings menu. Test on each target device family.
- Public AdGuard DNS mode uses the device VPN slot; another active VPN causes a
  conflict state. `adb shell appops set com.nyota.tv ACTIVATE_VPN allow` can skip
  the system consent dialog for automated emulator runs.
- The low-level `net.hostname` system property is shell-protected on non-rooted
  TVs; user-visible device names are changed via `Settings.Global.DEVICE_NAME`
  and `bluetooth_name` (Cast, Android TV remote and mDNS follow).
