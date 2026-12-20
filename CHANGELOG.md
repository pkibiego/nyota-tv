# Changelog

All notable changes to this project are documented in this file.

## [0.6.0] - 2026-12-20

### Changed

- Screensaver: the clock now drifts continuously on its own slow path, like the gold star, instead
  of staying put for 3 minutes between jumps, which caused burn-in on some panels. Shooting stars
  are more frequent (every 6-14 s, sometimes in pairs, from either side).

### Added

- Screensaver: a smiley textured moon pops up in a random free spot every minute, sticks its tongue
  out and pops away.
- Screensaver: on the hour a black hole swallows everything on screen, then a white hole spits it
  all back out; the normal sky resumes until the next hour.
- Both events are skipped when the system animator duration scale is 0; the clock still drifts.

## [0.5.2] - 2026-12-16

### Added

- Screensaver: **Nyota night sky**, an Android Daydream with a slow parallax starfield, a wandering
  gold brand star, an occasional shooting star and a clock that relocates every few minutes to
  protect against burn-in. Honours the animator duration scale. Select it under Settings > Device
  preferences > Screen saver.
- *Screen saver* shortcut under Settings > TV shortcuts.
- First-run screensaver setup: if `WRITE_SECURE_SETTINGS` was granted over adb, Nyota applies the
  screensaver once and silently; otherwise Home asks once with a dialog that opens the system
  screen saver settings. Never overrides a later user choice. `scripts/enable-screensaver.sh` does
  the adb steps (grant, select, enable). Upgrading TVs see the dialog once.
- The *Screen saver* shortcut and first-run prompt open the TV's Screen saver screen directly
  (`DaydreamActivity` fallback on Android TV firmware that does not handle
  `android.settings.DREAM_SETTINGS`).

## [0.5.1] - 2026-12-16

### Fixed

- F1: All Apps derives tile width from the measured grid width with a 24 dp safe margin inside
  its 48 dp inset; five columns fit at 960 dp and three columns fit at 640 dp without clipping.
- F2: Home advertises the hold-OK favourite gesture in the hint pill (`HOLD OK`, `OK`, `MENU`)
  and as an inline badge on focused non-favourite cards; the hint re-teaches after idle; holding
  OK for >= 500 ms toggles favourites while MENU still toggles.
- F3: Home card and All Apps focus rings draw above banners (4 dp accent ring with glow), focused
  labels turn gold/bold, and focus scrolling keeps the ring unclipped at row edges and boundaries.
- F4: Home vertical D-pad focus follows section order (Welcome, Favourites, Games, Protection
  strip, Recently opened, Browse all apps), remembering the last focused card per row and
  skipping hidden sections without a dead press.

## [0.5.0] - 2026-12-16

### Added

- Home redesign: Favourites, Games and Recently opened are horizontally scrolling rows of
  16:9 banner/icon cards with animated focus, vector favourite badges, plural counts and
  half-card peek scrolling.
- Floating key-hint pill on Home (`MENU Favourite | OK Open`), dismissed permanently after
  the first favourite toggle (`hint_favourite_seen`).
- Home section counts via plurals; all user-facing UI strings moved to `strings.xml`.

### Changed

- Home uses a compact single-row Protection strip (same IDs and visibility rule) and caps
  Recently opened at 12 apps; other screens align to the same 48 dp horizontal inset.
- Top bar is 64 dp high with 48 dp insets, a network icon + 16 sp label, 20 sp clock, pill
  protection chip with icon, icon buttons for All apps/Settings, a gradient background and
  1 dp divider.
- Home row cards scale 1.08 with a 12 dp lift over 120 ms / 90 ms (instant when animators are
  disabled); rows use `smoothScrollTo` and smooth vertical positioning. See `DESIGN.md`.

## [0.4.0] - 2026-12-16

### Added

- **Public AdGuard DNS mode** (default for fresh installs): one-tap DNS filtering through
  AdGuard's public resolvers (`94.140.14.14` / `94.140.15.15`) with a built-in local
  DNS-only VpnService relay. No account, no backend; only the two AdGuard `/32` routes use
  the VPN. Existing paired TVs migrate to **Nyota private** mode automatically, and the
  Protection screen can switch modes under *More actions*.
- Brand guidelines (`DESIGN.md`, `PRODUCT.md`) and a reusable Android Views design kit
  (`app/src/main/java/com/nyota/tv/ui/kit/`): tokens, `NyotaButton`, segmented controls,
  cards/rows/status chips, wallpaper backdrop with scrim, TV confirmation dialog and the
  progress star.
- Section back stack: BACK returns one level to the parent/origin (TV shortcuts → Settings,
  Protection → where it was opened), while HOME always returns Home.
- Pairing code expiry countdown on the Protection screen.

### Changed

- All screens migrated to the design kit: unified sentence-case buttons/segmented filters,
  10-foot type scale, dark wallpaper scrim, labelled Settings button, leading icons on
  settings rows, compact empty Home with a single welcome card, status tone dots, and plain
  language copy (no backend jargon or exception class names).
- Renamed "Other apps" → **All apps**, "Quick Settings" → **TV shortcuts**, "Protection
  Centre" → **Protection**; removed the duplicate Network item from System settings.
- Private DNS warning/copy is mode-neutral and uses plain language.
- Reset protection now asks for confirmation before clearing pairing, keys and tunnel.

### Fixed

- **All Apps search is no longer skipped when moving down**: pressing DOWN from the filter
  or sort row now focuses Search first; a second DOWN enters the app grid.
- **System settings now reaches the TV's main settings menu and Developer options**: added
  *TV settings* (`android.settings.SETTINGS`) and *Developer options*
  (`android.settings.APPLICATION_DEVELOPMENT_SETTINGS`) shortcuts. Settings actions that
  resolve only to placeholder stubs (`com.google.android.tv.frameworkpackagestubs`) or the
  generic chooser (`ResolverActivity`) now fall back to the main TV settings menu instead of
  opening a dead screen.

- Wallpaper star no longer overlaps the All apps count; content sits on a dark scrim.
- Destructive Reset no longer runs without confirmation.
- Search hint explains "press OK to type"; the Clear button keeps its layout slot.
- Favourite discoverability: All apps shows a MENU hint and focused non-favourite tiles
  show a subtle ☆ affordance.

### Changed

- A TV enrols under its hardware model (`MIBOX4`, `MiTV-AESP0`) instead of the hardcoded
  "Nyota TV", so two devices are distinguishable until an admin renames them to a room.

### Changed

- Release builds are minified and resource-shrunk (`isMinifyEnabled` + `isShrinkResources`)
  with explicit keeps for the WireGuard backend, `org.json` and manifest components:
  17.0 MB → 14.1 MB.

### Fixed

- Pairing redeem retries (3 attempts) and re-polls for a fresh token between attempts, so
  a lost redeem response no longer leaves the TV approved-but-unenrolled.
- `ProtectionManager.publish()` serialises its read-modify-write, so two threads can no
  longer publish a snapshot carrying the other update's pairing state.

- Notification **Disconnect** now actually stops `ProtectionService`; `scheduleHeartbeat()`
  no longer cancels the pending `stopSelf()` (it only cancels its own runnable), and the
  disconnect path skips the heartbeat and asks for `START_NOT_STICKY`.
- A **lost HTTP response during pairing** no longer strands the TV: while the pairing is
  approved and inside the 5-minute retry window a repeat poll is answered with a fresh
  token, and every other unredeemed token for that device key is expired in the same
  transaction.
- `SecureConfigStore` only clears the stored identity on definite corruption (AEAD tag
  mismatch, unrecoverable key, JSON/schema error). Transient keystore or provider errors
  keep the blob, set `lastLoadError`, and surface an ERROR snapshot with a retry detail.
- Enrolment redeem claims its token atomically (`UPDATE … WHERE redeemed_at IS NULL`), so
  one token can no longer enrol two devices.
- `ProtectionManager` state is `@Volatile`, and `autoConnect` is only persisted after the
  stored config validates — a broken config no longer arms a connect attempt on every boot.
- Home no longer opens scrolled past its first rows: focus is applied again once the first
  data bind has populated the favourites/games grids (previously it fell through to the
  last button, which scrolled the screen to the bottom).

### Added

- Protection screen and status chip call out a **Private DNS** override
  (`hostname`/`opportunistic`), naming the resolver lookups go to instead of Nyota's.

### Changed

- DNS fail-open is now stated rather than implied: the Protection screen shows *"DNS is not
  being filtered: while the tunnel is down, lookups go to your ISP."* and the ongoing
  notification reads *"Tunnel down — DNS is not filtered"*. See
  `docs/nyota-dns-fail-open.md` for the current behaviour and the lockdown trade-off.

### Security

- Pairing-issued enrolment tokens are bound to the pairing's device key
  (`enrolment_tokens.device_public_key`, migration `c4a1b7e9f2d3`); a different key is
  rejected before any state is created. Admin-created tokens stay unbound.
- Admin login has a second, IP-only rate-limit bucket (`rate_limit_login_ip`, 25/15m) so a
  password cannot be sprayed across usernames, and `admin.login_failed` no longer stores
  the typed username (only whether it matched an account plus a 12-hex hash).
- Device heartbeat now enforces `rate_limit_heartbeat` per device and returns 429 with
  `Retry-After`.
- `/docs`, `/redoc` and `/openapi.json` are disabled unless `NYOTA_EXPOSE_DOCS` is set
  (default: development only); the nginx example also 404s them on the public vhost.

### Added

- `nyota-control purge-rate-limits --hours 24`, documented next to the backup timer in
  `backend/deploy/README.md`.
- Home now has a **Games** section listing every installed app whose application declares
  `CATEGORY_GAME`; it disappears entirely when the TV has no games.
- HOME now always returns to the home section. As the default launcher this activity stays
  top-most, so Android re-delivers a MAIN/HOME intent (`onNewIntent`) instead of starting a
  new task — previously that was ignored and the pairing page stayed on screen.

### Removed

- `ui/NavRailView.kt`, the retired five-section rail. It was unreferenced after navigation
  moved to the top bar; `Section` keeps its ids for the shell's stable view ids.

### Changed

- Removed the "Your TV. Your space." headline and its subtitle from Home so the section
  headings and tiles start at the top of the screen.
- The Protection card on Home hides itself once DNS filtering is genuinely active (tunnel
  connected *and* a DNS probe verified within the freshness window). Protection stays
  reachable from the gear → Settings hub, and the top-bar chip still reports state.

- Replaced the left navigation rail with two top-bar entries: **Other apps** opens the
  app list and a gear icon opens a new Settings hub (Protection, Quick Settings,
  System Settings). The content area now uses the full screen width.
- All Apps: the search field only opens the soft keyboard when it is selected, never on
  focus, and D-pad DOWN leaves it straight into the app grid; D-pad UP from the first
  grid row returns to the field. This removes the need to dismiss the keyboard with BACK
  before reaching the apps.
- App grid columns and tile width are computed from the full screen width now that the
  rail no longer reserves space.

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
- Added a five-section launcher shell with a persistent status bar and left
  navigation rail.
- Added the Home section with favourites, a protection summary and an app
  preview.
- Added the All Apps section with A–Z/Z–A sorting, All/Favourites/Other filters
  and search.
- Added an honest not-configured Protection section with separate tunnel, DNS
  and backend rows and DNS-only limitation copy.
- Added Quick Settings and System Settings shortcuts to native Android settings
  with a documented fallback.
- Added unit tests for app-list filtering/sorting/search, protection states and
  responsive layout.
- Added instrumentation tests for the shell, sections, search, settings
  shortcuts, favourites, app discovery and D-pad focus.
- Added the Nyota Control backend under `backend/`: FastAPI, Pydantic,
  SQLAlchemy 2.x, Alembic and SQLite.
- Added admin Argon2id auth, server-side sessions, CSRF and SQLite rate limits.
- Added single-use enrolment tokens, device credentials, heartbeat, revocation
  and deterministic tunnel-address allocation.
- Added a dedicated WireGuard `wg-nyota` CLI peer manager, fake peer manager and
  reconciliation.
- Added policy seeding/versioning, audit events, overview, AdGuard read-only
  interface and readiness checks.
- Added backend CLI commands, local documentation and additive systemd/Caddy
  examples for `nyota.tands.co.ke`.

### Changed

- Replaced the Stage 1 single-screen layout with the five-section shell.
- `MainActivity` now hosts sections through `LauncherSectionView`; app tile
  rendering is shared via `AppTileGrid`.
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
- `./gradlew :app:testDebugUnitTest` — **17 tests passed, 0 failures**.
- `./gradlew :app:connectedDebugAndroidTest` — **10 tests passed, 0 failures**
  on the Mi TV Stick (1080p, Android 9 / API 28). The connected-test task
  uninstalls the app afterwards; reinstall the debug APK to continue using it.
- Manually exercised on the stick over ADB:
  - All five rail sections render and switch correctly.
  - Home shows the restored YouTube favourite, protection summary and app
    preview.
  - All Apps renders the 6-app grid with filters, sort and search.
  - Protection shows “Not configured” for tunnel, DNS and backend; setup is
    disabled.
  - Quick Settings opened `com.android.tv.settings/.connectivity.NetworkActivity`
    for Wi-Fi; Back returned to Nyota TV.
- Settings shortcuts resolve to explicit **system-app** components rather than
  trusting an implicit `resolveActivity` result, preventing third-party intent
  hijacking.
- The five-section UI is complete for sub-project 1. Backend enrolment, real
  WireGuard/DNS states, policy sync, admin UI and release signing remain in
  sub-projects 2–6.
- Backend: `cd backend && uv run pytest` — **24 tests passed, 0 failures**.
  The suite covers migrations, admin sessions/CSRF, rate limits, enrolment,
  device credentials/heartbeat/revocation, WireGuard command construction and
  reconciliation, policies, audit, overview, AdGuard readiness and OpenAPI.
- Backend runs locally with fake WireGuard/AdGuard adapters. No production deployment was performed.
- Admin UI: `cd backend && uv run pytest` — **40 tests passed, 0 failures**.
  Added dark Jinja2/HTMX pages, TOTP MFA with 128-bit recovery codes and atomic
  replay protection, owner/admin user management, allowlist/system APIs, and an
  owner-only 24-hour query view. The query view is disabled by default and never
  stores query rows in Nyota's database.
- Distribution remains sideload-only; **no Google Play** configuration was
  added.
- Deployed Nyota Control and Nyota Admin on the production server without modifying the
  existing `wg0`, AdGuard Home, nginx sites or Docker services.
- Added a dedicated `wg-nyota` interface on UDP 51821, `10.67.0.0/24`, with
  DNAT of DNS port 53 to an isolated AdGuard instance on
  `10.67.0.1:15353`.
- Added `https://nyota.tands.co.ke` (public API) and
  `https://admin.nyota.tands.co.ke/admin` (Tailscale-only) with a Cloudflare
  A record and Let’s Encrypt certificate.
- Added live AdGuard health/statistics/allowlist/query-log support, a
  validated root-owned WireGuard helper, root-only systemd units and daily
  encrypted backups.
- Verified a WireGuard handshake, UDP and TCP DNS, blocked-domain filtering,
  public/private admin boundaries, owner login/password change, live allowlist
  apply, query-log access and encrypted backup creation.
