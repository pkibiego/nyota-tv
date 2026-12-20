# Nyota TV — Brand Guidelines & Design System

This is the authoritative source for Nyota TV's visual language, voice and Android Views design kit.
The implementation lives in `app/src/main/java/com/nyota/tv/ui/kit/`.

## Brand

- **Essence:** *Nyota* = star in Swahili. Nyota TV is a calm, quiet guardian of the living room:
  dark, trustworthy, understated.
- **Promise:** "Your TV. Your space."
- **Personality:** calm, honest, plain-spoken, human.
- **Identity:** dark starry canvas with one restrained four-point gold star and a simple "NYOTA"
  wordmark. The wallpaper is atmosphere, never a competitor to content.

## Voice and tone

- Plain language first. Sentence case for every label and button (no ALL-CAPS).
- British spelling: **Favourites**, **favourite**.
- Surface names: **Home**, **All apps**, **Protection**, **Settings**, **TV shortcuts**,
  **System settings**.
- Never expose implementation terms in primary copy: no "Nyota Control", "Nyota Admin", "VPS",
  "WireGuard", "DoH/DoT", exception class names or "pairing token". Say "protection server",
  "administrator", "DNS filtering", "AdGuard DNS".
- Errors: one sentence saying what happened and what to do next.
- One primary action per screen. Destructive actions name their consequence ("Reset protection").
- Status always pairs colour with a word (and icon where helpful); never colour alone.

### Reference copy

- Public off: **DNS protection is off** — "Turn on AdGuard DNS to block ads and trackers on this TV.
  No account needed." Button: **Turn on AdGuard DNS**.
- Public active: **AdGuard DNS protection is active** — "Only DNS lookups go to AdGuard DNS. Video and
  other traffic stay direct."
- Public stale DNS: **DNS protection needs attention** — "The relay is running, but DNS has not been
  verified recently."
- Public error: **DNS protection needs attention** — detail, default "The DNS relay couldn't be
  started."
- Private not set up: **Protection isn't set up on this TV** — "Pair with a protection server to turn
  on DNS filtering." Button: **Pair this TV**.
- Private waiting: **Waiting for an administrator** — "Ask an administrator to approve this TV in
  Nyota Admin." Code countdown: "Code expires in 9:42".
- Private denied: **Setup was denied** — "Ask the administrator to approve this TV, then try again."
- Private expired: **Setup code expired** — "Generate a new code and ask an administrator to approve it."
- Private active: **DNS protection is active** — "Only DNS lookups go through the protection server.
  Video and other traffic stay direct."
- Fail-open: public "DNS is not being filtered: while protection is off, lookups go to your ISP.";
  private "DNS is not being filtered: while the tunnel is down, lookups go to your ISP."
- Private DNS warning: "Private DNS is set to <name>, so some lookups may skip filtering."
- Reset confirmation: title **Reset protection?**, message "This removes this TV's pairing, keys and
  protection tunnel. You'll need to pair it again." Confirm: **Reset protection**.
- Settings shortcuts subtitle: "These open the TV's built-in Android settings."
- All apps favourite hint: "Press MENU or hold OK on an app to add or remove it from Favourites."
- Search hint: "Search apps — press OK to type".

## Colour tokens

Single source of truth: `app/src/main/res/values/colors.xml` (mirrored in
`design-assets/brand/palette.json`).

| Token | Value | Use |
|---|---|---|
| `nyota_background` | `#101319` | Canvas, scrim base |
| `nyota_surface` | `#191F29` | Cards, rows, tiles |
| `nyota_surface_elevated` | `#222B38` | Secondary buttons, chips, inactive filter |
| `nyota_surface_focused` | `#2A3443` | Focused control/tile fill |
| `nyota_outline` | `#2B3340` | 1 dp card/control stroke |
| `nyota_accent` | `#F5C65B` | Brand mark, focus ring, primary button, pairing code |
| `nyota_on_accent` | `#101319` | Text on gold primary button |
| `nyota_text_primary` | `#F5F6F8` | Titles, body |
| `nyota_text_secondary` | `#AAB2C0` | Secondary text |
| `nyota_text_muted` | `#8D98A8` | Captions on flat dark surfaces only |
| `nyota_success` | `#55C995` | Success status + label |
| `nyota_warning` | `#E8A84C` | Warning status + label |
| `nyota_error` | `#E56B6F` | Error/destructive + label |
| `nyota_scrim_start` | `#E6101319` | Wallpaper scrim top |
| `nyota_scrim_end` | `#CC101319` | Wallpaper scrim bottom |

Gold is a restrained accent: mark, focus ring, primary action, pairing code. It is never a
background for blocks of text. Semantic colours are always paired with text.

### Wallpaper rule

The starry wallpaper stays as the app backdrop but **always** sits under `nyota_scrim` (dark
`#101319` at ~80–90% alpha, subtle vertical gradient). No text or control may sit on the bright star
or gold swoop without the scrim. Muted text is only placed on flat dark surfaces, never directly on
wallpaper.

## Typography (10-foot scale)

| Role | Token | Size | Typeface |
|---|---|---|---|
| Wordmark | `WORDMARK` | 24 sp | sans-serif bold |
| Page title | `PAGE_TITLE` | 30 sp | sans-serif-medium |
| Outcome headline | `OUTCOME` | 24 sp | sans-serif-medium |
| Section heading | `SECTION` | 20 sp | sans-serif-medium |
| Card title / row title | `CARD_TITLE` | 17 sp | sans-serif-medium |
| Body | `BODY` | 16 sp | sans-serif |
| Secondary | `SECONDARY` | 15 sp | sans-serif |
| Caption / chip / segment | `CAPTION` | 14 sp | sans-serif / sans-serif-medium |
| Button | `BUTTON` | 15 sp | sans-serif-medium, sentence case |
| Clock | `CLOCK` | 20 sp | sans-serif-medium |
| Pairing code | `CODE` | 30 sp | monospace |

Minimum text size is 14 sp. Never ALL-CAPS labels. Line height natural.

## Geometry, focus, motion

- 8 dp base grid; screen inset 48 dp horizontal / 20 dp vertical; top bar 64 dp with 48 dp
  start/end inset. Home rows and the top bar share the 48 dp start inset; Home rows run to the
  screen edge so the next card peeks. Other screens use the same 48 dp horizontal inset.
- Row geometry: heading → cards 10 dp, row → row 18 dp, card gap 12 dp. Visible cards are
  3.5 below 600 dp, 4.5 for 600–899 dp and 5.5 for ≥900 dp; the half card signals scrolling.
- Card radius 14 dp (Home row card 12 dp); control radius 10 dp; status chips pill (36 dp
  high); card padding 18/14 dp; 1 dp outline; Home row cards are 16:9 with a label 8 dp below.
- Minimum interactive height 44 dp.
- Focus: 2 dp `nyota_accent` ring on every focusable control (primary gold button uses a 2 dp
  primary-white inner stroke for contrast); focus fill `nyota_surface_focused`; list tiles
  scale 1.045 and lift 8 dp. Home row cards scale 1.08 with 12 dp elevation, ring 2 dp, label
  secondary → primary; animate 120 ms on focus and 90 ms on unfocus with
  `DecelerateInterpolator` (instant when `ValueAnimator.areAnimatorsEnabled()` is false).
  Rows use `smoothScrollTo` with a 48 dp leading margin and never clip the scaled card
  (≥12 dp vertical row padding, `clipChildren=false`).
- Motion: star pulse only for meaningful waiting (`Requesting`, `Connecting`, `Reconnecting`); stop
  when hidden/complete; honour `Settings.Global.ANIMATOR_DURATION_SCALE == 0` with a static star; no
  decorative loops. The key-hint pill fades over 150 ms and is instant when animators are off.

### Home rows and card

- Favourites, Games and Recently opened are horizontal rows of 16:9 cards (`AppCardView`) hosted
  in `TvRowScrollView` + `AppTileRow` with the existing row IDs and `tag == packageName`
  contract. Empty rows and their headings collapse; recents take up to 12 apps excluding
  favourites; ordering is Welcome card (when no favourites/recents) → Favourites → Games →
  Protection strip → Recently opened → Browse all apps.
- Card surface: 16:9, 12 dp radius, 1 dp `nyota_outline` stroke, `nyota_surface_elevated` base.
  A supplied TV banner is drawn `centerCrop`, clipped to the radius; otherwise the app icon is
  centred at 48 dp. The label sits below the card in 15 sp BUTTON-weight, one line ellipsized,
  `nyota_text_secondary` unfocused and `nyota_text_primary` focused. The favourite badge is a
  24 dp gold vector star in a 24 dp scrim circle at the top-right (8 dp inset), shown only for
  favourites. Content descriptions keep the current favourite wording.
- Section headings use `SECTION` 20 sp with a `CAPTION` muted count (plural `home_apps_count`).
- Protection strip replaces the large card with one ~56 dp row (`home_protection_card`):
  22 dp tone shield icon, bold tone title (`home_protection_status`, text equals the summary
  title), one-line secondary detail, and the `View protection` secondary button. Same show/
  hide rule as before (`ProtectionSummaryPolicy.isDnsFilteringActive`).
- Key-hint pill (`NyotaKeyHint`): floating bottom-end pill on Home only while an app card is
  focused, showing `MENU Favourite | OK Open` with rounded key caps. It never takes focus,
  hides if it would overlap the focused card, has `importantForAccessibility = no`, and is
  dismissed permanently after the first favourite toggle (`hint_favourite_seen` in the
  FavoritesStore preferences).
- Top bar (`StatusBarView`): 64 dp high with 48 dp start/end padding, vertical gradient
  `nyota_background` → 85% alpha and a 1 dp `nyota_outline` bottom divider. Network is a 22 dp
  tone-neutral icon (Wi-Fi / Ethernet / offline) plus a 16 sp label; the clock uses `CLOCK`;
  the protection chip is a 36 dp pill with a 16 dp tone icon and text plus polite live region;
  All apps (grid icon) and Settings (gear) are 44 dp secondary buttons with the same padding.

## Accessibility

- Text contrast WCAG AA (4.5:1) on its actual surface; verify over scrim and cards.
- Every control has a label/content description and a visible focus state.
- Status changes use `accessibilityLiveRegion = POLITE`; status chips expose the spoken state word.
- D-pad reaches every control; BACK follows the section hierarchy
  (Home → Settings → TV shortcuts / System settings; Protection returns to where it was opened).
- HOME always returns to Home.

## Design kit (`ui/kit`)

- `NyotaTheme` — tokens, text styles, card background.
- `NyotaButton` — `PRIMARY` (gold fill/dark text), `SECONDARY`, `GHOST`, `DESTRUCTIVE`;
  `NyotaSegmentedButton` for filters/sort.
- `NyotaSurfaces` — `NyotaStatusChip`, `nyotaCard`, `NyotaSectionHeader`, `NyotaListRow`.
- `NyotaBackdrop` — wallpaper + scrim + content host.
- `NyotaDialog` — TV-friendly confirmation dialog, Cancel focused by default.
- `NyotaMotion` — `NyotaProgressStar`.
- `NyotaKeyHint` — floating key-hint pill for Home's favourite/open gestures.
- Home rows — `AppCardView` (16:9 banner/icon card), `AppTileRow`, `TvRowScrollView`.

Rules: no raw `android.widget.Button` defaults, no hardcoded `Color.rgb(...)`, no raw sp sizes outside
the tokens, keep existing view IDs stable for tests/automation.

## Screensaver (Nyota night sky)

An Android `DreamService` (`dream/NyotaDreamService`, drawn by `dream/NyotaSkyView`, motion maths in
`dream/SkyModel`). Calm and quiet, in keeping with the brand: no network, no data, no controls.

- **Canvas:** flat `nyota_background`. The wallpaper image is not used (memory, burn-in).
- **Stars:** about 90 tiny dots on three parallax layers drifting right to left at a glacial
  0.0006-0.002 screen widths per second, with a 4-9 s twinkle. Most are cool white; about 1 in 8 take
  the gold accent.
- **Hero star:** the brand four-point star (about 44 dp) with a soft gold glow and a 6 s breathing
  pulse, wandering a slow Lissajous path (about 5 and 3.5 minute periods) across the screen.
- **Shooting stars:** a short streak every 6-14 s, sometimes a pair, up to four at once. Mostly
  down-left from the upper right, sometimes down-right.
- **Clock:** large light-weight time (72 sp) and the date (20 sp, secondary). The group drifts all
  the time on its own slow Lissajous path (about 6.8 and 4.5 minute periods, different from the
  hero star's) inside the safe area (x 0.25-0.75, y 0.28-0.72), so no pixel stays lit. The time text
  changes each minute through a 1.2 s fade (swapping while invisible).
- **Smiley moon (every minute):** a textured moon (54 dp radius, craters and a soft halo) pops in at
  a random spot clear of the clock and the hero star, blinks, sticks its tongue out and wiggles it,
  then tucks it back and pops away after 7.5 s. The tongue pink (`nyota_moon_tongue`) is the only
  colour outside the brand palette. Skipped at the top of the hour.
- **Black hole and white hole (every hour):** at :00 a black hole (gold photon ring, tilted glowing
  disc) opens on one side and swallows everything on screen, nearest first, each item spiralling in
  and stretching as it goes. It closes, the sky is empty for a beat, then a white hole opens on the
  mirrored spot and spits everything back to where it belongs. About 17.6 s in all; the normal sky
  then carries on until the next hour. The new hour shows as soon as the event starts.
- **Motion rule:** when `ANIMATOR_DURATION_SCALE == 0` the sky is drawn still (no drift, twinkle,
  pulse, shooting stars, moon or holes) and only the clock still drifts and updates, without a fade.
- **Behaviour:** not interactive (any key wakes the TV), fullscreen, requests a dimmed screen,
  about 30 fps while animating.
- **First run:** one dialog, "Use Nyota night sky as your screen saver?", with *Choose screen saver*
  and *Cancel* (Cancel focused by default). Shown once, 1.5 s after Home appears; never again.
- **Selecting it:** Settings > Device preferences > Screen saver > Nyota night sky. Home has a
  *Screen saver* shortcut under Settings > TV shortcuts.

## Protection modes and status language

- Public mode rows: **DNS relay**, **AdGuard DNS**, **Mode** ("Public AdGuard DNS").
- Private mode rows: **VPN tunnel**, **DNS filtering**, **Protection server**.
- Top-bar chip: public → Off / Connecting / Connected / Needs attention; private → existing state
  labels (Not configured, Disconnected, Connected, Error, Revoked, …) plus " · Private DNS" suffix
  when Android Private DNS may bypass filtering. Dot tone matches the summary tone.
- Protection card hides only when `ProtectionSummaryPolicy.isDnsFilteringActive` is true (tunnel
  connected + fresh DNS verification within 5 minutes).

See `docs/nyota-dns-fail-open.md` for fail-open behaviour and `design-assets/brand/palette.json` for
machine-readable tokens.
