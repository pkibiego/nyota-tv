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
| Pairing code | `CODE` | 30 sp | monospace |

Minimum text size is 14 sp. Never ALL-CAPS labels. Line height natural.

## Geometry, focus, motion

- 8 dp base grid; screen padding 32 dp horizontal / 20 dp vertical; top bar 56 dp.
- Card radius 14 dp; control radius 10 dp; status chips pill; card padding 18/14 dp; 1 dp outline.
- Minimum interactive height 44 dp.
- Focus: 2 dp `nyota_accent` ring on every focusable control (primary gold button uses a 2 dp
  primary-white inner stroke for contrast); focus fill `nyota_surface_focused`; tiles scale 1.045
  and lift 8 dp.
- Motion: star pulse only for meaningful waiting (`Requesting`, `Connecting`, `Reconnecting`); stop
  when hidden/complete; honour `Settings.Global.ANIMATOR_DURATION_SCALE == 0` with a static star; no
  decorative loops.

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

Rules: no raw `android.widget.Button` defaults, no hardcoded `Color.rgb(...)`, no raw sp sizes outside
the tokens, keep existing view IDs stable for tests/automation.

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
