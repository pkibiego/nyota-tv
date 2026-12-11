# Nyota TV — Five-Section Launcher Design

**Date:** 2026-12-07
**Status:** Partly superseded — the left navigation rail described here was replaced in 0.3.0
by two top-bar entries ("Other apps" + a gear that opens a Settings hub); content now uses
the full screen width. See `CHANGELOG.md` under Unreleased.
**Sub-project:** 1 of 6
**Target:** Android TV, Android 9 / API 28 minimum, sideloaded APK

## 1. Context

Nyota TV currently has a Stage 1 single-screen launcher: favourites, an
All Applications grid, app launching, D-pad focus and persistent favourites.
Stage 1 is build- and device-verified on a Mi TV Stick (1080p, Android 9).

This spec covers the five-section launcher shell and screens. It is the first
sub-project of the full Nyota TV product. The complete program is in scope and
is delivered in the order below; this spec covers only sub-project 1.

| # | Sub-project | Scope |
|---|---|---|
| 1 | **Launcher UX** (this spec) | Five-section shell, Home, All Apps with sort/filter/search, Protection not-configured screen, Quick Settings, System Settings, status bar, focus and Back behaviour, protection-state seam |
| 2 | Nyota Control backend | FastAPI, Pydantic, SQLAlchemy 2.x, Alembic, SQLite; admin auth/sessions/CSRF; enrolment tokens; device registration, credentials, heartbeat, revocation; WireGuard peer reconciliation; policies; audit; health endpoints; `/api/v1`; OpenAPI; tests |
| 3 | Nyota Admin UI | Private FastAPI/Jinja2/HTMX admin: login, overview, devices, enrolment tokens, rename/revoke, policies, allowlist, health, audit log |
| 4 | VPS and DNS foundation | WireGuard server, AdGuard Home DNS-only listener, IPv4/IPv6 firewall, systemd, Caddy/TLS, backups, DNS tests |
| 5 | Nyota Protect and policy sync | Official WireGuard Android integration, on-device keypair and Keystore, VpnService/foreground service, enrolment, config/policy sync, DNS-only AllowedIPs, truthful state machine, network/reboot recovery, diagnostics; real states wired into the launcher |
| 6 | Integration, hardening and release signing | End-to-end enrolment/revocation, DNS-only leakage tests, failure/recovery, backup/restore runbook, documentation, local release keystore and signed APK (no Google Play) |

## 1.1 Program-wide deployment naming

**Android distribution:** sideloaded APK only, signed with a local release
keystore. Do not add Google Play listings, Play App Signing, AAB publishing or
Play Console workflows.

All server-side components use a subdomain of `tands.co.ke`:

- **Nyota Control API:** `https://nyota.tands.co.ke/api/v1`
- **Nyota Admin:** `https://nyota.tands.co.ke/admin`
- **Health endpoints:** `https://nyota.tands.co.ke/health/*`
- **WireGuard endpoint:** `nyota.tands.co.ke` UDP 51820
- **TLS:** Caddy-managed certificate for `nyota.tands.co.ke`
- **DNS:** A/AAAA records under `tands.co.ke` for `nyota.tands.co.ke`

AdGuard Home's administration UI and the WireGuard management socket remain
private and are not exposed on a public subdomain. The Android client will use
`https://nyota.tands.co.ke` as its API base URL and `nyota.tands.co.ke:51820`
as its tunnel endpoint when those sub-projects are implemented.

**Coexistence with production server:** an existing server on `production server` may already
run production services. Nyota's server components are supplementary and must
not stop, replace, reconfigure, or interfere with existing services, sites,
databases, firewall rules, reverse-proxy configuration, or certificate
management. Deployment must use additive, isolated resources: separate
systemd units, service users, directories, ports/sockets, and reverse-proxy
site blocks. The existing server state must be inspected and documented before
any change, and a rollback path must exist for every Nyota-specific change.

## 2. Goals

1. Replace the single home screen with a D-pad-first five-section launcher.
2. Keep the dark, minimal Nyota identity with a restrained gold star accent.
3. Make the launcher fully usable with a TV remote.
4. Present protection status honestly: no fake connected/protected states.
5. Keep the UI ready to consume real tunnel, DNS and backend states from
   sub-project 5 without redesigning the screens.
6. Remain responsive at 720p, 1080p and 4K using density-independent layout.
7. Add meaningful unit and instrumentation tests for the new UI.

## 3. Non-goals for this sub-project

The following are in the overall program but are delivered in later
sub-projects, not here:

- Backend API, database, enrolment and policy sync.
- Real WireGuard tunnel, DNS filtering and protection state.
- Admin web interface.
- VPS, AdGuard Home, firewall and deployment.
- Release signing and the signed release APK.

Sub-project 1 must not claim any of those capabilities. The Protection screen
shows a truthful `NOT_CONFIGURED` state.

## 4. Architecture

### 4.1 Approach

One `MainActivity` remains the Android entry point. Each section is a focused
custom view. A small shell controller manages section selection, focus
restoration and Back handling. No new UI dependencies are added; the existing
platform views and the Stage 1 `AppTileView`/`AppRepository`/`FavoritesStore`
are reused.

### 4.2 Structure

```text
app/src/main/java/com/nyota/tv/
├── MainActivity.kt                     shell: status bar, rail, content host,
│                                       section switching, Back handling
├── ui/
│   ├── AppTileView.kt                  existing, reused
│   ├── NavRailView.kt                  five-item rail and selection state
│   ├── StatusBarView.kt                brand, network, clock, protection chip
│   ├── Section.kt                      enum of the five sections
│   ├── LauncherLayout.kt               pure responsive column/rail calculations
│   └── screens/
│       ├── HomeScreenView.kt
│       ├── AllAppsScreenView.kt
│       ├── ProtectionScreenView.kt
│       ├── QuickSettingsScreenView.kt
│       └── SystemSettingsScreenView.kt
├── system/
│   ├── ConnectivityMonitor.kt          Wi-Fi / Ethernet / Offline
│   └── SettingsLauncher.kt             native Settings intents + fallback
├── protection/
│   ├── ProtectionState.kt              enum and display labels
│   ├── ProtectionSnapshot.kt           tunnel / DNS / backend states
│   └── ProtectionStatusProvider.kt     interface; NOT_CONFIGURED implementation
├── data/
│   ├── AppInfo.kt                      existing
│   ├── AppRepository.kt                existing
│   └── FavoritesStore.kt               existing
└── applist/
    ├── AppFilter.kt                    ALL / FAVOURITES / OTHER
    ├── AppSort.kt                      AZ / ZA
    └── AppListState.kt                 pure filter + sort + search logic
```

`MainActivity` should stay under roughly 250 lines by delegating section
content and status rendering to these views.

### 4.3 State ownership

- `MainActivity` owns `AppRepository`, `FavoritesStore`, `ConnectivityMonitor`,
  `ProtectionStatusProvider` and the `Section` selection.
- Each section receives data through an explicit `bind`/`update` method rather
  than reading global state.
- `AppListState` is pure and unit-testable; it does not reference Android views.
- The Protection screen and status chip read the same
  `ProtectionStatusProvider.snapshot()` so their labels cannot diverge.

## 5. Shell and navigation

### 5.1 Layout

```text
┌──────────────────────────────────────────────────────┐
│ StatusBarView: ✦ NYOTA     Wi-Fi  18:42  ● Not setup │  56 dp
├───────────────┬──────────────────────────────────────┤
│ NavRailView   │ Section content                      │
│ ▸ Home        │                                      │
│   All Apps    │                                      │
│   Protection  │                                      │
│   Quick       │                                      │
│   System      │                                      │
└───────────────┴──────────────────────────────────────┘
```

- Top bar spans the full width.
- Rail width is 180 dp; 160 dp when `screenWidthDp < 700`; 220 dp when
  `screenWidthDp >= 1400`.
- Rail background is `@color/nyota_surface`; selected item uses
  `@color/nyota_surface_elevated` with a gold left bar and star.
- Content keeps the Nyota wallpaper, with section content padded 32 dp.
- One section view is attached to the content host at a time. A section's
  scroll/focus position is retained while it is detached.

### 5.2 D-pad behaviour

| Location | Key | Behaviour |
|---|---|---|
| Rail | Up / Down | Move focus between rail items |
| Rail | Centre or Right | Select the focused section, attach its view, focus its remembered or first item |
| Content | Left | Return focus to the current rail item |
| Content | Up / Down / Left / Right | Normal section navigation |
| Any | Back | See 5.3 |

Rail items are focusable `View`s with visible focus treatment and content
descriptions. Selecting a section updates the highlight immediately, even if
focus remains on the rail.

### 5.3 Back behaviour

1. In a non-Home section: switch to Home and focus the Home rail item.
2. In Home with focus in content: move focus to the Home rail item.
3. In Home with focus on the rail: no-op. The launcher does not exit to another
   launcher.

`MainActivity` overrides `onBackPressed()`; minSdk is 28 and no AndroidX
activity dependency is added.

### 5.4 Focus restoration

Each section exposes `fun focusFirst()` and remembers its last focused child.
When a section is selected, the shell calls `focusFirst()`; the section restores
its remembered child if it is still attached and visible, otherwise focuses its
first focusable control.

## 6. Sections

### 6.1 Home

Content, top to bottom:

1. Hero: “Your TV. Your space.” and subtitle.
2. Favourites heading and a horizontally wrapping grid of favourite tiles.
   With no favourites, show the existing hint.
3. Protection summary card: status chip, one-line explanation, and a
   “View protection” button that selects the Protection section.
4. All applications preview: first row of app tiles plus a “View all apps”
   button that selects the All Apps section.

Home uses the existing `AppTileView`. MENU/long-press on a tile toggles a
favourite and refreshes Home and All Apps.

### 6.2 All Apps

Header and controls:

- Title “All applications” and a count showing the number of visible apps.
- Filter chips: **All**, **Favourites**, **Other**. Exactly one is selected.
- Sort button toggling **A–Z** and **Z–A**.
- Search field: a focusable text field with hint “Search apps”. Selecting it
  opens the system IME. A clear action appears when the query is non-empty.
- Grid of tiles inside a `ScrollView`.

Behaviour:

- Filter, sort and query combine. The query is trimmed and compared
  case-insensitively using `Locale.ROOT`. A match is a substring of the app
  label or package name, so technical labels can be found.
- Sorting is case-insensitive by label with the package name as a tie-breaker.
- Empty results show “No applications match” and the active filter/query.
- The count reflects the visible (filtered) apps.
- Focus order is filter chips → sort → search → grid. Returning to All Apps
  restores the last focused control or tile.
- Search is cleared only by the user; switching sections preserves the query
  for the session.

Stable IDs are required for the filter chips, sort button, search field, count
and grid so instrumentation tests can target them.

### 6.3 Protection

A truthful `NOT_CONFIGURED` screen:

- Heading “Protection not set up”.
- Explanation that Nyota Protect and Nyota Control are required before a
  tunnel can be enrolled.
- Three separate status rows, each showing “Not configured”:
  - VPN tunnel
  - DNS filtering
  - Nyota Control backend
- A disabled “Set up protection” button with the note “Requires Nyota Control
  and Nyota Protect”.
- A limitations section: DNS-only filtering is not a full VPN; video and
  ordinary traffic bypass the VPS; first-party/in-stream ads may not be
  blocked; Android Private DNS and app-level DoH/DoT can bypass filtering.
- No connect toggle, no green “protected” state, no fake statistics.

The screen renders from `ProtectionSnapshot`; when sub-project 5 supplies a
real provider, the same rows and labels display real states without a redesign.

### 6.4 Quick Settings

Five shortcut tiles:

| Tile | Intent action | Fallback |
|---|---|---|
| Wi-Fi | `Settings.ACTION_WIFI_SETTINGS` | `Settings.ACTION_SETTINGS` |
| Bluetooth | `Settings.ACTION_BLUETOOTH_SETTINGS` | `Settings.ACTION_SETTINGS` |
| Display | `Settings.ACTION_DISPLAY_SETTINGS` | `Settings.ACTION_SETTINGS` |
| Sound | `Settings.ACTION_SOUND_SETTINGS` | `Settings.ACTION_SETTINGS` |
| Installed Apps | `Settings.ACTION_APPLICATION_SETTINGS` | `Settings.ACTION_SETTINGS` |

Each tile shows its label and a short description. Activation opens the native
screen with `FLAG_ACTIVITY_NEW_TASK`. If the specific intent cannot be resolved,
the launcher opens the main Settings screen and shows a short explanation
(“This TV does not expose that settings screen directly”).

### 6.5 System Settings

Four shortcut tiles with the same fallback behaviour:

| Tile | Intent action |
|---|---|
| Network & Internet | `Settings.ACTION_WIRELESS_SETTINGS` |
| Date & Time | `Settings.ACTION_DATE_SETTINGS` |
| Accessibility | `Settings.ACTION_ACCESSIBILITY_SETTINGS` |
| About | `Settings.ACTION_DEVICE_INFO_SETTINGS` |

The app does not pretend to toggle restricted system settings; it only opens
the native screens.

## 7. Status bar

`StatusBarView` contains:

- Nyota wordmark with the star mark.
- Network label: `Wi-Fi`, `Ethernet`, or `Offline`, from
  `ConnectivityMonitor` using `ConnectivityManager` callbacks and
  `NetworkCapabilities.TRANSPORT_WIFI` / `TRANSPORT_ETHERNET`.
- Clock in `HH:mm` or `h:mm a` according to
  `DateFormat.is24HourFormat(context)`, updated at the start of each minute.
- Protection chip driven by `ProtectionSnapshot`; sub-project 1 shows
  “Not set up”.

The app declares `android.permission.ACCESS_NETWORK_STATE` (normal permission).
The monitor and clock callbacks are registered in `onResume` and released in
`onPause`/`onDestroy` to avoid leaks.

## 8. Protection state seam

```kotlin
enum class ProtectionState {
    NOT_CONFIGURED,
    PERMISSION_REQUIRED,
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ERROR,
    VPN_CONFLICT
}

data class ProtectionSnapshot(
    val tunnel: ProtectionState,
    val dns: ProtectionState,
    val backend: ProtectionState,
    val detail: String? = null,
    val lastUpdatedMillis: Long? = null
)

interface ProtectionStatusProvider {
    fun snapshot(): ProtectionSnapshot
}
```

Sub-project 1 supplies `NotConfiguredProtectionStatus`, which returns
`NOT_CONFIGURED` for all three rows. The status bar and Protection screen use
the same provider. No other code path may hard-code a “protected” state.

## 9. Visual and responsive rules

- Palette: existing `nyota_background`, `nyota_surface`,
  `nyota_surface_elevated`, `nyota_accent`, text and status colours.
- Gold is an accent, not a generic success colour. Status rows use neutral
  styling for `NOT_CONFIGURED`.
- App tiles keep the 70 dp rounded icon well from Stage 1.
- Content columns, using `contentWidthDp = screenWidthDp - railWidthDp`:
  - `contentWidthDp >= 1400` → 7 columns.
  - `700 <= contentWidthDp < 1400` → 5 columns.
  - `< 700` → 3 columns.
  The calculation lives in `LauncherLayout.columnsFor(contentWidthDp)`, not in
  the screen views, and is covered by unit tests.
- All controls are focusable and show the gold focus treatment.
- Content descriptions are required for rail items, status values, app tiles
  and settings shortcuts. Decorative elements are marked not important for
  accessibility.
- Safe-area padding of 32 dp horizontally and 20 dp vertically is kept on the
  content pane.

## 10. Error handling

- App discovery returns an empty list → sections show an empty state; no crash.
- Settings intent unresolved → open main Settings and explain the fallback.
- No network → status bar shows “Offline”; no error dialog.
- Missing protection provider data → treat as `NOT_CONFIGURED`, never
  `CONNECTED`.
- Activity recreation → section selection resets to Home; per-session search and
  sort reset; favourites and apps reload from their stores.

## 11. Testing

### Unit tests

- `AppListState` filtering: All, Favourites, Other, combinations with sort.
- `AppListState` sorting: A–Z and Z–A, case-insensitive.
- `AppListState` search: label match, package match, no match, clear.
- `ProtectionState` display labels, including `NOT_CONFIGURED`.
- `LauncherLayout.columnsFor(...)` at the 700 and 1400 dp boundaries, including
  720p, 1080p and 4K content widths.

### Instrumentation tests

- Five rail items exist; selecting each attaches the matching section.
- Home renders favourites hint/tiles, protection summary, and app preview.
- All Apps: filter chips, sort toggle, search filtering, count and empty state.
- Protection screen shows “Not configured” for all three rows and no connect
  control.
- Quick/System tiles exist. Each tile exposes its target action through
  `SettingsLauncher.destinationFor(action)`, and tests assert that every tile
  maps to a non-null intent and that the fallback path opens the main Settings
  screen.
- Back behaviour: non-Home → Home; Home content → rail; Home rail → no-op.
- D-pad navigation: rail Up/Down, Right into content, Left back to rail.
- Existing app discovery, launching and favourites tests remain.

### Device verification

- Mi TV Stick, 1080p, Android 9 / API 28.
- Verify focus rings, scrolling, IME search, settings intents and Back.
- 720p and 4K hardware is not available; responsive logic is covered by unit
  tests and documented as device-untested.

## 12. Acceptance criteria

Sub-project 1 is complete when:

1. All five rail sections render and are reachable with the D-pad.
2. Home shows favourites, an honest protection summary and an All Apps preview.
3. All Apps supports All/Favourites/Other filters, A–Z/Z–A sorting and search,
   with correct counts and empty states.
4. Protection shows `NOT_CONFIGURED` for tunnel, DNS and backend, explains the
   limitations, and has no fake protection controls.
5. Quick Settings and System Settings open the native settings screens or the
   documented fallback.
6. The status bar shows network, clock and an honest protection chip.
7. Back and focus restoration behave as specified.
8. Unit and instrumentation tests pass on the Mi TV Stick.
9. The app builds with the existing Gradle wrapper and no new dependencies.
10. `README.md` and `CHANGELOG.md` are updated with the five-section UI and
    test results.

## 13. Risks and assumptions

- OEM Settings intents vary. The fallback is intentional and will be verified on
  the Mi TV Stick.
- The Android TV IME layout varies by device; search is designed to remain
  usable with only D-pad and the on-screen keyboard.
- Nested scrolling inside sections can make focus jump; each section controls
  its own scroll container and focus restoration.
- The stick is the only available device. 720p/4K layout remains a documented
  gap.
- Sub-project 5 will replace `NotConfiguredProtectionStatus` with a real
  provider; this spec deliberately defines that seam now.
