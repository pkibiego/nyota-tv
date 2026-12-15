# Nyota TV visual assets

This directory and the Android resources contain the Nyota TV asset pack. Authoritative brand rules and component guidance live in `DESIGN.md`; `design-assets/brand/palette.json` mirrors `app/src/main/res/values/colors.xml`.

## Included assets

| Asset | Location | Intended use |
|---|---|---|
| Brand star | `design-assets/brand/nyota-star.svg` | Brand mark, documentation, web admin |
| Wordmark | `design-assets/brand/nyota-wordmark.svg` | Marketing/admin lock-up |
| Palette | `design-assets/brand/palette.json` | Shared colour tokens |
| TV wallpaper | `app/src/main/res/drawable-nodpi/nyota_wallpaper.webp` | Launcher background; 16:9, dark, no embedded text |
| TV banner | `app/src/main/res/drawable-nodpi/nyota_tv_banner.webp` | Android TV launcher banner |
| Adaptive icon | `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` | App icon |
| Static star vector | `app/src/main/res/drawable/nyota_star_mark.xml` | Brand mark in Android UI |
| Animated star | `app/src/main/res/drawable/nyota_star_pulse.xml` | Optional subtle pulse for a connecting/loading state |
| Status vectors | `ic_shield_check.xml`, `ic_shield_alert.xml`, `ic_wifi.xml`, `ic_lock.xml` | Protection and connectivity states |

## Design rules

- Base canvas: `#101319`; surfaces: `#191F29`, `#222B38`, focused `#2A3443`; outline `#2B3340`.
- Gold `#F5C65B` is a restrained brand accent, not a general status colour.
- Use green, amber and red for success, warning and error respectively, always with a text label or accessible content description.
- Keep the wallpaper subdued: `NyotaBackdrop` always places the `nyota_scrim` gradient over the wallpaper so no text or control sits on bright parts of the image. Use the `ui/kit` components (tokens, buttons, cards, rows, status chips, dialog) instead of raw platform widgets.
- Use actual installed application icons for app tiles; do not replace them with generated generic app icons.
- Do not use the star animation as a permanent decorative loop. It is intended for a brief, meaningful state such as `CONNECTING`; stop it when the view is hidden or the state changes.
- Respect Android animator duration scale / reduced-motion preferences. If animation is disabled, show the static star.
- Avoid audio, video loops, large particle systems, or continuously moving backgrounds. They add little value on a TV launcher and waste resources.
- The banner and wallpaper are 16:9. Test at 720p, 1080p and 4K, including overscan-safe margins.

## Android integration notes

The Stage 1 launcher root now uses `nyota_wallpaper.webp`, and the manifest points to the Nyota adaptive icon and TV banner. The `android:banner` artwork should be checked on the target TV launcher; some OEM launchers crop or ignore it.

For API 28+, animated vectors are supported. Test the animated vector on actual Android TV hardware/emulator. If the target view is an `ImageView`, start/stop its `Animatable` lifecycle explicitly; do not leave it running after the view is detached.

No Lottie dependency is required. The Android vectors are small, local resources and do not require network access.
