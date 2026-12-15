# Nyota TV — Product Truth

**Name:** Nyota TV ("nyota" means star in Swahili)
**Tagline:** Your TV. Your space.
**Platform:** Android TV, Android 9 (API 28) and later, sideloaded APK only (no Google Play).
**Purpose:** A calm, lightweight Android TV launcher with built-in DNS filtering protection.

## What it does

- Home screen with Favourites, Games, a compact Protection status card, Recently opened and All apps.
- Protection filters DNS lookups so ad and tracker domains are blocked, while video and ordinary app
  traffic stay direct (not a full VPN; does not hide IP address or location).
- Two protection modes:
  - **Public AdGuard DNS** (default for fresh installs): one-tap, no account, uses AdGuard's public
    DNS service (`94.140.14.14` / `94.140.15.15`) through a local DNS-only relay.
  - **Nyota private**: pairs this TV with a Nyota Control protection server approved by an
    administrator; carries DNS-only traffic to the household's own AdGuard Home resolver.
- Settings hub with short, honest shortcuts into the TV's built-in Android settings.

## Users

- **Household remote user** — presses a D-pad from the sofa; wants apps and quiet, trustworthy
  protection without reading documentation.
- **Public first-time sideloader** — installed the APK without a Nyota account; expects protection to
  work in one tap with public AdGuard DNS.
- **Privacy-conscious parent** — wants reassurance that filtering is real, knows when lookups leak,
  and understands what DNS-only protection does and does not cover.
- **Household administrator** — approves private pairing in Nyota Admin and manages the family's
  protection server.

## Interaction context

- 10-foot viewing distance, D-pad/remote first, no touch requirement.
- Low-end TV hardware (e.g. Mi TV Stick, Android 9, 1 GB RAM); keep motion minimal and local.
- Primary keys: DPAD directions, OK/Enter, BACK, HOME, MENU/BUTTON_Y where available.

## Product constraints

- Sideload-only distribution; local release keystore; no Google Play.
- Private backend stays additive/compatible; existing paired TVs must keep working across upgrades.
- Protection must never claim to be active unless DNS has been verified recently; fail-open must be
  stated plainly.
- Build requires JDK 17.

## Brand in one line

Calm starry dark canvas, restrained gold star, plain-spoken honesty about what protection is doing.
