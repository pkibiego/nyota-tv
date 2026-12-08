# Nyota refinement pass — P0 + TV UX

**Date:** 2026-12-08

## Agreed scope

- **MFA:** remains optional.
- **Quick Settings:** label unchanged.
- **Home:** real, launcher-recorded recents instead of an arbitrary app slice.
- **Scope:** P0 correctness/recoverability plus Android TV UX. Admin UX and
  MFA enforcement remain out of this pass.

## Implemented

### P0 — correctness and recovery

- Pairing terminal states now recover:
  - `DENIED` → **Try again**
  - `EXPIRED` → **Generate a new code**
  - pairing `ERROR` → **Retry pairing**
  - duplicate pairing requests are prevented
- Disconnect and reset are serialized on the manager executor:
  - reset brings the tunnel down before clearing storage
  - a generation counter prevents late connect/disconnect callbacks from
    overwriting the reset state
  - repeated reset is safe
- Revoked devices no longer offer ordinary Connect. The primary action becomes
  **Re-pair this TV**, which resets and starts a new pairing request.
- Protection summaries now combine tunnel, DNS freshness and backend freshness:
  - DNS green requires a successful probe within five minutes
  - backend green requires a successful authenticated request within three
    minutes
  - a tunnel with stale/unverified DNS is never presented as protected
  - a backend outage does not tear down or hide a healthy DNS path
- Heartbeats update backend freshness and periodically re-run the DNS probe.
- Network configuration defaults now match the live deployment:
  `10.67.0.0/24`, server/DNS `10.67.0.1`.
- Startup validation rejects a server or DNS address outside the configured
  subnet.

### TV UX

- Nav rail focus no longer changes the active section. Activating an item
  changes content; focusing it only shows focus treatment.
- App grids preserve focus across favourite toggles and rebinds, restoring the
  same package when it still exists.
- Protection Centre is outcome-first:
  - plain-English outcome card
  - one primary action for the current state
  - separate tunnel, DNS and control rows
  - device address and policy
  - secondary actions under **More actions**
- Home now uses **Recently opened** from apps launched through Nyota:
  - no arbitrary `take(columns)` preview
  - recents exclude favourites to avoid duplication
  - empty state explains that opened apps will appear
  - **Browse all apps** remains available
- Muted text contrast raised to the supplied `#8D98A8` token.
- Warning/error colours added and always paired with text.

### Discovery

- Launcher discovery includes both `LEANBACK_LAUNCHER` and standard
  `LAUNCHER` activities, without `MATCH_DEFAULT_ONLY`, so apps such as Nuvio
  that omit `CATEGORY_DEFAULT` are not hidden.

## Verification

Run and observed:

```bash
cd backend && uv run pytest -q
# pass

JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest
# pass

JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell cmd package set-home-activity com.nyota.tv/.MainActivity
adb shell am instrument -w -r com.nyota.tv.test/androidx.test.runner.AndroidJUnitRunner
# OK (13 tests)
```

Device verification on the Mi TV Stick (Android 9):

- Signed release APK installed and re-paired as `10.67.0.4`.
- Protection Centre shows **DNS protection is active**.
- Tunnel, DNS filtering and Nyota Control all show **Connected**.
- `10.67.0.1` routes through `tun0`; `1.1.1.1` routes through `wlan0`.
- Blocked domain resolves to `127.0.0.1`.
- Fresh WireGuard handshake observed.
- Nuvio appears in All Apps.
- Launching Nuvio through Nyota and returning Home shows it under
  **Recently opened**.

## Known limitations

- Recents are recorded only for apps launched through Nyota, because the app
  does not request restricted usage-access permission.
- The VPN-conflict screen cannot be triggered on this Android 9 TV by simply
  starting another VPN: the OS replaces the active VPN. Failure mapping remains
  unit-tested.
- Admin UX items from the review (attention-first overview, per-device
  handshake/DNS columns, MFA enforcement) remain out of scope by decision.
- Live VPS network settings were **not** changed. Only backend code, defaults
  and validation were deployed; the production environment already used
  `10.67.0.0/24`.
