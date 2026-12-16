# Nyota TV — Brand Guidelines, Design Kit, Critique Fixes and Public AdGuard DNS

**Date:** 2026-12-15
**Status:** Approved design (pending implementation plan)
**Scope:** Android app (`app/`), design documentation (`PRODUCT.md`, `DESIGN.md`, brand assets), and the public AdGuard DNS relay. No backend changes.

## 1. Context

The 2026-12-15 Impeccable critique scored the Nyota TV launcher UI **22/40** (Acceptable) with 18 findings (P1 ×5, P2 ×8, P3 ×5). The user approved:

- Refine the incumbent visual direction (keep the dark/gold starry identity).
- Create brand guidelines and a reusable design kit first, then apply them while fixing all 18 findings.
- Add a built-in, one-tap public AdGuard DNS mode (`94.140.14.14` / `94.140.15.15`) that needs no account, and make it the default for fresh installs; private Nyota Control pairing remains available ("public default, private optional").
- Run all work inline (no sub-agents).

Constraints carried from the project: sideload-only (no Google Play), Android 9 (API 28) minimum, JDK 17 required to build, existing instrumented/JVM tests must stay green (updated where copy/behaviour intentionally changes), and existing paired TVs must keep working after upgrade.

## 2. Brand guidelines (deliverables: `PRODUCT.md`, `DESIGN.md`, `design-assets/brand/palette.json`)

### 2.1 Product truth (`PRODUCT.md`)

Nyota TV is a sideloaded Android TV launcher with DNS filtering protection. "Nyota" means star in Swahili. Promise: **"Your TV. Your space."** Users: household members pressing the remote in the living room; first-time public sideload users with no Nyota account; privacy-conscious parents; the household admin who approves private pairing. Primary interaction is a D-pad remote at 10 feet.

### 2.2 Voice and tone

- Plain language first; sentence case everywhere (no ALL-CAPS labels).
- British spelling: **Favourites**, **favourite**.
- Surface names: **Home**, **All apps**, **Protection**, **Settings**, **TV shortcuts**, **System settings**.
- Do not expose implementation terms in primary copy: no "Nyota Control", "Nyota Admin", "VPS", "DoH/DoT", "WireGuard", "AEADBadTagException", "pairing token". Say "protection server", "administrator", "DNS filtering", "AdGuard DNS".
- Errors state what happened and the next step in one sentence.
- One primary action per screen; destructive actions are labelled with the consequence.

### 2.3 Visual identity

| Token | Value | Use |
|---|---|---|
| `nyota_background` | `#101319` | Canvas, scrim base |
| `nyota_surface` | `#191F29` | Cards, rows, tiles |
| `nyota_surface_elevated` | `#222B38` | Secondary buttons, chips, inactive filter |
| `nyota_surface_focused` | `#2A3443` | Focused tile/control fill |
| `nyota_outline` | `#2B3340` | 1 dp card/control stroke |
| `nyota_accent` | `#F5C65B` | Brand mark, focus ring, primary button, pairing code |
| `nyota_text_primary` | `#F5F6F8` | Titles, body |
| `nyota_text_secondary` | `#AAB2C0` | Secondary text |
| `nyota_text_muted` | `#8D98A8` | Captions on flat dark surfaces only |
| `nyota_on_accent` | `#101319` | Text on gold primary buttons |
| `nyota_success` | `#55C995` | Status + label/icon |
| `nyota_warning` | `#E8A84C` | Status + label/icon |
| `nyota_error` | `#E56B6F` | Status + label/icon |
| `nyota_scrim` | `#E6101319`–`#CC101319` | Wallpaper scrim gradient |

Gold is restrained emphasis, never a background for large text blocks. Semantic colours are always paired with text/icon.

**Wallpaper rule:** the wallpaper remains the app backdrop, but content always sits on the `nyota_scrim` layer (dark `#101319` at ~80–90% alpha, subtle vertical gradient) so no title, hint, count or control overlaps the bright star or gold swoop. Flat cards/rows use `nyota_surface`.

### 2.4 Typography (10-foot scale)

| Role | Size | Weight |
|---|---|---|
| Page title | 30 sp | sans-serif-medium |
| Section heading | 20 sp | sans-serif-medium |
| Card title / list row title | 17 sp | sans-serif-medium |
| Body | 16 sp | sans-serif |
| Secondary | 15 sp | sans-serif |
| Caption / chip / label | 14 sp | sans-serif / sans-serif-medium |
| Button label | 15 sp | sans-serif-medium, sentence case |
| Pairing code | 30 sp | monospace |
| Wordmark | 24 sp | sans-serif bold, with vector star |

No text below 14 sp. Muted text is only used on flat dark surfaces, never directly over wallpaper.

### 2.5 Geometry, focus, motion, accessibility

- 8 dp base grid; screen padding 32 dp horizontal / 20 dp vertical; top bar 56 dp.
- Card radius 14 dp, control radius 10 dp, chips pill-shaped; card padding 18/14 dp; 1 dp outline.
- Focus ring: 2 dp `nyota_accent` on every interactive control, including custom controls converted from raw `Button`; focused tiles scale 1.045 and lift 8 dp; focused button/row uses `nyota_surface_focused` fill.
- Minimum interactive height 44 dp.
- Motion: star pulse only during `Requesting`, `Connecting`, `Reconnecting`; static when `ANIMATOR_DURATION_SCALE == 0`; stops when hidden/complete.
- Accessibility: WCAG AA 4.5:1 text contrast; every control has a content description or text; status chips carry a spoken state word; outcome/state changes use `accessibilityLiveRegion = POLITE`; D-pad order covers every control; BACK follows the section hierarchy.

## 3. Design kit (`app/src/main/java/com/nyota/tv/ui/kit/`)

All existing view IDs remain discoverable for tests.

### 3.1 `NyotaTheme.kt`

Kotlin object exposing tokens from resources and helpers: `dp(context, value)`, `sp`, `type(role)` text sizes, `color(context, R.color...)`. No screen hardcodes `Color.rgb(...)` or raw text sizes after migration.

### 3.2 `NyotaButton.kt`

- `NyotaButton : Button` with `enum Variant { PRIMARY, SECONDARY, GHOST, DESTRUCTIVE }`.
  - Primary: gold fill, `nyota_on_accent` text, 10 dp radius, 15 sp medium, sentence case (`isAllCaps = false`), min height 44 dp, horizontal padding 22 dp.
  - Secondary: `nyota_surface_elevated` fill, primary text, 1 dp outline.
  - Ghost: transparent fill, secondary text; focus gets elevated pill.
  - Destructive: surface fill, `nyota_error` text + 1 dp error-tinted stroke.
  - Focus: 2 dp gold stroke (destructive keeps error stroke plus gold ring), `nyota_surface_focused`/variant fill.
- `NyotaSegmentedControl`: horizontal pill group used for All/Favourites/Other filters and A–Z/Z–A sort (single pill style, active = gold text + elevated fill, focus = gold ring).

### 3.3 `NyotaSurfaces.kt`

- `NyotaCard`: vertical container with 14 dp radius, `nyota_surface`, 1 dp `nyota_outline`, 18/14 padding.
- `NyotaSectionHeader`: 20 sp medium heading with optional caption.
- `NyotaListRow`: focusable tile/row with title + description + optional leading icon, focus gold ring.
- `NyotaStatusRow`: label/value row on card surface; values are spoken text, not colour alone.
- `NyotaStatusChip`: dot + label, tone (`NEUTRAL`, `SUCCESS`, `WARNING`, `ERROR`); dot colour follows tone, label always states the state ("Off", "Connected", "Needs attention").
- `NyotaBackdrop`: wraps wallpaper ImageView plus scrim layer (`res/drawable/nyota_scrim.xml`) and content; used by `MainActivity` so every screen is protected.

### 3.4 `NyotaDialog.kt`

TV-friendly confirmation dialog built from kit surfaces/buttons: title, message, secondary Cancel (default focus) and destructive Confirm; D-pad navigable; used for Reset protection and any future destructive action.

### 3.5 `NyotaMotion.kt`

`NyotaProgressStar`: wraps `nyota_star_pulse` animated drawable; supports `setRunning(Boolean)`, respects `Settings.Global.ANIMATOR_DURATION_SCALE`; `contentDescription = "Loading"`; used by Protection outcome card when state is requesting/connecting/reconnecting.

## 4. Fix mapping (all 18 findings)

| ID | Change |
|---|---|
| F1 | `NyotaBackdrop` scrim over wallpaper; verify no text/control over bright star or gold swoop; re-check contrast in screenshots. |
| F2 | Replace every raw `Button` with `NyotaButton` / `NyotaSegmentedControl`; filter row and sort share one control language; sentence case. |
| F3 | `MainActivity` section back stack: top-bar entries push; Quick/System Settings parent is Settings; Protection returns to origin section; BACK pops one level, else current Home behaviour; HOME intent resets to Home. |
| F4 | Reset confirmation dialog ("Reset protection?" — removes pairing, keys and tunnel; Cancel default; destructive confirm). Reset also returns mode to public default. |
| F5/F20 | Built-in public AdGuard DNS mode (section 5); default for fresh installs; existing paired configs migrate to private; mode switch under Protection → More actions. |
| F6 | Rewrite protection copy in plain language; hide exception class names; mode-aware labels; technical details only in diagnostics. |
| F7 | "Other apps" → "All apps"; "Quick Settings" → "TV shortcuts"; "System Settings" → "System settings"; remove duplicate Network & Internet entry from System settings; descriptions match destinations. |
| F8 | Single waiting line; live countdown "Code expires in m:ss" from `PairingSnapshot.expiresAtMillis`; guidance "Ask an administrator to approve this TV in Nyota Admin."; connectivity-aware pairing error copy. |
| F9 | 10-foot type scale from `NyotaTheme`; no 13 sp text; muted only on flat surfaces. |
| F10 | All Apps hint "Press MENU to add or remove Favourites."; focused non-favourite tile shows subtle ☆ affordance; existing ★ badge kept. |
| F11 | Home collapses empty states: when no favourites/recents, one welcome card with hint and primary "Browse all apps"; populated sections shown normally; empty recently opened hidden; Protection card compact single-row card that still hides when filtering verified active; focus first on first grid tile, else Protection action, else Browse all apps. |
| F12 | Top-bar chip uses `NyotaStatusChip` tone dot + state word; Protection rows use specific values (e.g. "Off", "Not paired", "Connected"); Home card dot matches tone. |
| F13 | `NyotaProgressStar` in outcome card for requesting/connecting/reconnecting; outcome card `accessibilityLiveRegion = POLITE`. |
| F14 | Tokens centralised; `AppTileView` uses `R.color.*`; `palette.json` synced with `colors.xml` (muted `#8D98A8`). |
| F15 | Copy pass: "These open the TV's built-in Android settings."; British spelling; "Protection" replaces "Protection Centre"; consistent "DNS filtering" / "AdGuard DNS". |
| F16 | Top bar gear becomes labelled pill button "Settings" with gear icon; settings shortcut rows use `NyotaListRow` with monochrome leading icons. |
| F17 | Search hint "Search apps — press OK to type"; Clear keeps layout slot (`INVISIBLE` when empty). |
| F18 | Wordmark star rendered from `R.drawable.nyota_star_mark` tinted gold; brand text "NYOTA" beside it. |

## 5. Public AdGuard DNS mode

### 5.1 Mode storage and migration

`ProtectionMode` enum: `PUBLIC_ADGUARD`, `NYOTA_PRIVATE`. `ProtectionModeStore` (SharedPreferences `nyota_protection_mode`):

- `mode`: string, default `PUBLIC_ADGUARD`.
- `publicAutoConnect`: boolean, default false (armed after first successful connect; cleared by disconnect).
- Migration rule (pure, unit-tested): if `SecureConfigStore.load() != null` and no stored explicit mode, mode is `NYOTA_PRIVATE`; otherwise `PUBLIC_ADGUARD`. A private config found during initialisation keeps the TV paired.
- Switching modes is explicit: `usePublicDns()` disconnects private tunnel (keeps encrypted private config) and starts public; `usePrivateProtection()` stops public relay and uses stored private config (connect) or shows pairing.
- `reset()` clears private config/pending, stops tunnels, and returns to public default (off).

### 5.2 Relay architecture

New service `PublicDnsVpnService : VpnService` (manifest: `permission=android.permission.BIND_VPN_SERVICE`, `exported=false`, intent-filter `android.net.VpnService`) owns the tun; `PublicDnsRelay` contains the pure packet logic.

- `VpnService.Builder`: session "Nyota Public DNS", `addAddress("10.111.222.1", 32)`, `addDnsServer("94.140.14.14")`, `addDnsServer("94.140.15.15")`, `addRoute("94.140.14.14", 32)`, `addRoute("94.140.15.15", 32)`, MTU 1500, blocking=false. Only those two `/32` routes are added; no full tunnel; IPv6 dropped.
- Read loop reads IPv4 packets from tun. Parses IPv4 header, UDP/TCP. Drops anything not addressed to port 53 on the two AdGuard IPs.
- UDP DNS: forward payload via `protect()`-ed `DatagramSocket` to the upstream (primary, fallback secondary on timeout, e.g. 3 s); write IPv4/UDP response packet back with swapped addresses/ports, recomputed IPv4 header checksum and UDP checksum. Concurrency via bounded executor; no logging of payloads/queries.
- TCP DNS (for truncated responses): minimal proxy state machine — SYN creates a `protect()`-ed upstream socket to port 53, replies SYN-ACK; PSH/ACK payloads forward to upstream; upstream responses returned as length-prefixed TCP segments with correct seq/ack; FIN/close tears down. Connections are tracked with timeouts and bounded count.
- Verification: synthetic DNS query for `example.com` through the protected upstream path on start and periodic recheck; any successful relayed response refreshes `lastDnsVerifiedMillis`. `tunnel = CONNECTED` once tun is established and relay loop is running; `dns = CONNECTED` only with fresh verification.
- Stop: closing service stops read loop, closes sockets, closes tun fd, clears state.

### 5.3 State, summary and UI

- `ProtectionSnapshot` gains `mode: ProtectionMode` (default from store at manager init).
- `ProtectionSummaryPolicy.summarize` adds public-mode branches:
  - Off/disconnected: "DNS protection is off" / "Turn on AdGuard DNS to block ads and trackers on this TV. No account needed." action CONNECT, tone NEUTRAL. Button label "Turn on AdGuard DNS".
  - Permission required: "VPN permission is required" / "Allow Nyota TV to create a VPN connection for DNS filtering."
  - Connecting: "Connecting to AdGuard DNS" / "Starting the DNS relay."
  - Connected + fresh DNS: "AdGuard DNS protection is active" / "Only DNS lookups go to AdGuard DNS. Video and other traffic stay direct." action NONE, SUCCESS.
  - Connected + stale DNS: "DNS protection needs attention" / "The relay is running, but DNS has not been verified recently." action RETRY, WARNING.
  - Error / VPN conflict: existing pattern with public wording.
- Top-bar chip state words: public off "Off"; public connected "Connected"; public error "Needs attention"; private labels as before. Dot tone matches summary tone; private connected shows "Connected" with success tone; private not configured shows "Not configured"/"Off" per existing state mapping (private not configured keeps "Not configured" because it is a deliberate switch).
- Protection screen rows by mode:
  - Public: "DNS relay" (tunnel state), "AdGuard DNS" (DNS state), "Mode" ("Public AdGuard DNS"). No pairing button/code/backend row.
  - Private: existing "VPN tunnel", "DNS filtering", "Nyota Control" rows; pairing flow unchanged except copy/countdown/expiry.
- More actions by mode: public shows "Use Nyota private"; private shows "Reset protection" (existing rules) and "Use Public AdGuard DNS". Mode switches are immediate; switching to private with a stored config connects, otherwise shows "Pair this TV".
- Notifications: public connected "AdGuard DNS · Connected"; public down "DNS is not filtered — protection is off"; private unchanged wording rules ("Tunnel down — DNS is not filtered").
- Home: public off shows compact Protection card ("DNS protection is off", detail, "View protection" button navigating to Protection). When public protection is active and verified, card hides (same `isDnsFilteringActive` rule extended to public mode).

### 5.4 Lifecycle integration

- `ProtectionManager` owns mode store, public relay state and public connect/disconnect; starts/stops `PublicDnsVpnService`; keeps existing private coordinator/API/backend code paths.
- `ProtectionService` stays the single foreground service: in public mode it starts the relay and skips backend heartbeat/sync; in private mode existing behaviour. Network callback/always-on restart honours mode and autoConnect.
- `BootReceiver` checks mode: public + `publicAutoConnect` → `ProtectionService.start`; private + stored autoConnect → `ProtectionService.start`.
- `VpnService.prepare` consent flow reused for public connect (`allowVpn`/`connect` actions branch on mode).
- `ProtectionActions` adds `usePublicDns()`, `usePrivateProtection()`; wired in `MainActivity`.

## 6. Testing and verification

- **JVM unit tests:** `PublicDnsRelay` packet parse/encode/checksum round-trips, upstream forward with fake local UDP/TCP upstream, timeout/fallback, invalid-packet drops; `ProtectionSummaryPolicy` public/private states; mode migration rule; pairing countdown formatting; back-stack helper; updated existing tests.
- **Instrumented tests (emulator):** updated existing suites for new copy/default public state; back stack behavior (Quick → BACK → Settings, Protection from Settings → BACK → Settings, HOME → Home); reset confirmation dialog; mode switch UI; All Apps hint and empty state. Public relay end-to-end on emulator where VPN consent can be accepted, plus screenshot walkthrough.
- **Build:** `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest` and `:app:assembleDebug`; run instrumented tests on emulator if available.
- **Visual:** capture all screens at 1920×1080 320 dpi, check contrast/focus/empty states, then re-run `/impeccable critique` to record the new score.

## 7. Out of scope

- Changes to backend (`nyota-control`, AdGuard Home instance on the production server) or server config; private path stays compatible.
- Full-tunnel VPN, VPN lockdown/always-on toggle, IPv6 DNS relay.
- Google Play distribution; server DNS changes; new launcher features beyond fixes/kit/public mode.
- Deleting existing docs; superseded notes get pointers instead.
