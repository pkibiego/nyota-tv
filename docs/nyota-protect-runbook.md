# Nyota Protect Runbook

## Build

Use JDK 17; the Gradle/AGP version in this repository does not run on JDK 25.

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Pair a TV

1. Open Nyota TV → Protection → **Pair this TV**.
2. Read the code on the TV.
3. In the admin **Devices** page, match the code in **Pending devices** and choose **Authorize**.
4. On the TV, choose **Connect** and accept the Android VPN connection request.
5. The Protection screen should show **Connected**, **DNS filtering Connected**, and **Nyota Control backend Connected**.

Pairing codes expire after 10 minutes. If the TV shows `delivered` without a token, pair again.

## Public AdGuard DNS (default)

Fresh installs start in public mode; no pairing or backend is required.

1. Open Nyota TV → Protection → **Turn on AdGuard DNS** and accept the Android VPN request.
2. The screen should show **AdGuard DNS protection is active**, rows **DNS relay Connected**,
   **AdGuard DNS Verified**, **Mode Public AdGuard DNS**.
3. Verify only the two AdGuard routes use the tunnel:

```bash
adb shell ip route show table all | grep 94.140   # only /32 routes via tun0
adb shell ping -c 1 example.com                   # resolves through the relay
adb shell ping -c 1 doubleclick.net               # AdGuard default blocks to 127.0.0.1
```

Ordinary traffic must not use `tun0`. For automated emulator runs, `adb shell appops set
com.nyota.tv ACTIVATE_VPN allow` skips the system consent dialog; a real TV shows it once.
Switch under **Protection → More actions → Use Nyota private** (and back with **Use Public
AdGuard DNS**); switching preserves an existing private pairing.

## Verify DNS-only routing

The client config must contain exactly one `/32` route equal to the DNS resolver. The app refuses broader routes.

```bash
adb shell dumpsys connectivity | grep -i vpn
adb shell ip addr show tun0
ssh <production-host> 'sudo wg show wg-nyota latest-handshakes'
```

A DNS query for a blocked domain should return `0.0.0.0`; ordinary HTTP traffic must not use the VPS.

## Recover

- Permission denied: open Protection → **Connect** and accept the system VPN request.
- Another VPN: disable it, then **Retry**.
- Backend unavailable: the tunnel stays up; backend shows Error and heartbeats retry.
- Revoked: **Reset protection**, then pair again.
- Tunnel stuck: **Disconnect**, then **Connect**.
- Logs: `adb logcat` may be inspected, but never paste keys, tokens or full configs.

## Rollback

Uninstall the APK or use **Reset protection**. Server-side, revoke the device in the admin UI; this removes the peer and invalidates credentials.

## Release signing

The local release key lives at `keystore/nyota-release.jks`; credentials are in
`keystore/keystore.properties`. Both are gitignored and mode `600`. Back them up
separately from the repository.

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:assembleRelease
$HOME/Android/Sdk/build-tools/34.0.0/apksigner verify --print-certs \
  app/build/outputs/apk/release/app-release.apk
```

A signed release APK was built and signature-verified on 2026-12-08. Installing
it over the debug build requires uninstalling first because the signatures
differ; that clears the TV's encrypted config and requires re-pairing.

## Backend deployment notes

The pairing API is additive. Apply the migration with the production environment loaded:

```bash
sudo -u nyota-control bash -lc 'set -a; . <config-dir>/nyota.env; set +a; cd <install-dir> && .venv/bin/alembic upgrade head'
sudo systemctl restart nyota-control
```

## Acceptance results

**2026-12-08 — Mi TV Stick (`MiTV-AESP0`, Android 9), debug APK**

| Check | Result |
|---|---|
| Fresh install shows Not configured | Pass |
| TV requests pairing and shows code | Pass (`C78Y-CTQG`) |
| Admin authorisation and token delivery | Pass (live admin Devices page; Authorize clicked in browser) |
| TV redeems and saves config | Pass |
| VPN consent and tunnel start | Pass |
| WireGuard handshake | Pass (server and client handshake observed) |
| DNS probe through tunnel | Pass (Protection screen shows DNS Connected; blocked domain resolves to 127.0.0.1) |
| Non-DNS traffic bypass | Pass (1.1.1.1 via wlan0; only 10.67.0.1/32 via tun0) |
| Reboot recovery | Pass (service reconnected and handshake observed after reboot) |
| Network-change recovery | Pass (Wi-Fi off/on; fresh handshake and tun0 route restored) |
| Another VPN conflict | Not triggered on Android 9: the OS replaces the active VPN; failure mapping is covered by unit test |
| Revocation blocks reconnect | Pass (server peer removal + credential revocation → Revoked; restored for further testing) |
| Private key/token absent from logs | Pass (logcat and decrypted-prefs scan found no secret markers; prefs hold only ciphertext) |
| 720p/1080p/4K layout | 720p, 1080p and 4K pass |
| Release APK signed with local keystore | Pass (signature verified) |
| Release APK installed and re-paired | Pass (10.67.0.3; debug identity revoked) |
