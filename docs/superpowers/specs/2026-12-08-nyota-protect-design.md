# Nyota Protect Design

**Date:** 2026-12-08
**Status:** Draft for user review
**Sub-project:** 5 of 6
**Distribution:** sideloaded Android APK only; no Google Play

## 1. Context and scope

Nyota Protect is the Android networking component that enrols a TV with Nyota
Control, stores its WireGuard identity securely, runs a DNS-only WireGuard
tunnel, and reports truthful protection states to the launcher.

This spec covers sub-project 5:

- TV-initiated pairing with admin authorisation.
- Backend pairing records and endpoints.
- Official WireGuard Android integration.
- On-device key generation and Android Keystore storage.
- Enrolment, config retrieval, heartbeats and policy-version sync.
- DNS-only route enforcement.
- Foreground service lifecycle, network-change and boot recovery.
- Protection Centre integration with real state.

It does not cover full-tunnel mode, per-device policy selection, QR pairing,
release signing or Google Play. Release signing remains sub-project 6.

Program constraints:

- Existing `production server` services must not be interrupted.
- Server hostname: `https://nyota.tands.co.ke`.
- Admin access remains Tailscale-restricted.
- Sideloaded APK only; do not add Play Console, Play App Signing or in-app
  billing workflows.
- The launcher must remain usable when the backend or tunnel is unavailable.

## 2. Goals

1. A clean TV can be enrolled without editing the server by hand.
2. Each TV gets a unique WireGuard keypair and tunnel address.
3. The private key never leaves the TV and is encrypted at rest.
4. DNS traffic goes through AdGuard over WireGuard; non-DNS traffic stays
   direct.
5. The UI never claims protection from a service-start event alone.
6. The tunnel recovers from network changes and reboot where Android permits.
7. A revoked device cannot reconnect.
8. Pairing is unusable without an authenticated admin authorisation.

## 3. Decisions

| Area | Decision |
|---|---|
| WireGuard integration | Official `com.wireguard.android:tunnel:1.0.20260102` with `GoBackend` |
| Pairing style | TV displays a short code; admin authorises the pending device |
| Admin UI | Pending-device section on the existing Devices page |
| Tunnel mode | DNS-only: one `/32` route to the resolver |
| Key storage | Non-exportable AES-GCM key in Android Keystore |
| Config storage | Encrypted SharedPreferences blob |
| API client | `HttpsURLConnection` + `org.json`; no HTTP dependency |
| Async model | Single-thread executor + main-thread listeners; no coroutine dependency |
| VPN service ownership | Library owns `VpnService`; app runs a foreground `ProtectionService` |
| Revocation | API `401` stops the tunnel and requires re-pairing |

The library is Apache-2.0, maintained, and bundles the userspace `wg-go`
fallback for TVs without a usable kernel WireGuard module.

## 4. Architecture

### 4.1 Android

```text
NyotaApplication
└── ProtectionManager (process singleton)
    ├── SecureConfigStore        Keystore-backed AES-GCM blob
    ├── DeviceIdentityStore      keypair + device identity
    ├── NyotaControlClient       HTTPS + bearer auth
    ├── PairingCoordinator       code request, poll, redeem
    ├── NyotaTunnel              com.wireguard.android.backend.Tunnel
    ├── GoBackend                library VpnService and wg-go
    ├── DnsProbe                 UDP DNS reachability check
    └── ProtectionSnapshot       observed state for UI and status bar

ProtectionService (foreground, specialUse/vpn)
├── owns connect/disconnect/reconnect commands
├── registers network callback
├── sends heartbeats and checks config_version
└── publishes state through ProtectionManager

MainActivity / ProtectionScreenView
└── observes ProtectionSnapshot and PairingSnapshot
```

`ProtectionManager` is the only component that starts or stops `GoBackend`.
The activity never calls the WireGuard library directly.

### 4.2 Backend

```text
backend/src/nyota_control/
├── api/enrolment.py             pairing request/status + redeem
├── api/admin/pairings.py        list/approve/deny
├── api/admin/devices.py         existing device administration
├── db/models.py                 DevicePairing
├── schemas/pairing.py           request/status/admin schemas
├── services/pairing.py          code creation, polling, approval
├── services/enrolment.py        existing token redemption and peer creation
├── admin/routes.py              pending-device UI actions
└── templates/admin/
    ├── devices.html             pending section
    └── partials/device_rows.html
```

Pairing reuses the existing enrolment-token redemption path. Approval does not
create a device; the TV's redeem call does, so peer creation and address
allocation stay in one place.

## 5. Pairing protocol

### 5.1 Request a pairing

`POST /api/v1/enrolment/pairings`

```json
{
  "display_name": "Living Room TV",
  "device_public_key": "<44-character WireGuard public key>",
  "app_version": "0.2.0",
  "android_version": "9"
}
```

Response `201`:

```json
{
  "code": "K7M4-P9Q2",
  "poll_token": "<43-character URL-safe token>",
  "expires_at": "2026-12-08T21:40:00Z"
}
```

Rules:

- `display_name` is 1–64 characters.
- `device_public_key` uses the existing WireGuard key validator.
- The code uses the Crockford alphabet (`0123456789ABCDEFGHJKMNPQRSTVWXYZ`),
  eight characters formatted as `XXXX-XXXX`.
- The poll token is `secrets.token_urlsafe(32)`; only its SHA-256 hash is stored.
- Code uniqueness is enforced among non-expired pairings.
- TTL is 10 minutes.
- Request rate limit: `NYOTA_RATE_LIMIT_PAIR_REQUEST`, default `10/15m` per IP.
- Expired pairings older than 24 hours are pruned when a new pairing is
  requested.

### 5.2 Poll a pairing

`GET /api/v1/enrolment/pairings/{code}`

Header: `Authorization: Bearer <poll_token>`

Responses:

```json
{"status": "pending", "expires_at": "..."}
{"status": "approved", "enrolment_token": "...", "expires_at": "..."}
{"status": "delivered"}
{"status": "denied"}
{"status": "expired"}
```

Rules:

- A wrong code or wrong poll token returns `404` to avoid distinguishing valid
  codes from invalid ones.
- A valid poll token for an expired pairing returns `200` with
  `{"status": "expired"}`.
- Status polling is rate-limited separately: `NYOTA_RATE_LIMIT_PAIR_STATUS`,
  default `120/m` per IP.
- The first poll after approval creates a one-time enrolment token with a
  5-minute TTL, marks `delivered_at`, and returns it once.
- A later poll returns `delivered` with no token. If the TV loses that token,
  it must start a new pairing.
- `denied` and `expired` are terminal.

### 5.3 Admin approval

`GET /api/v1/admin/pairings?status=pending`

Returns pending rows with `id`, `code`, `display_name`, `app_version`,
`android_version`, `created_at` and `expires_at`.

`POST /api/v1/admin/pairings/{id}/approve`

```json
{"display_name": "Living Room TV"}
```

`display_name` is optional; the TV-provided name is used when omitted.

`POST /api/v1/admin/pairings/{id}/deny` returns the denied row.

Both actions require the existing admin session and CSRF header. Approval:

- Rejects expired, denied or already-approved rows with `409`.
- Rejects a public key already registered to a device with `409`.
- Records `approved_at`, `approved_by_admin_id` and the optional display name.
- Writes an audit event `device_pairing.approve` or `device_pairing.deny`.
- Does not create a device or WireGuard peer.

### 5.4 Admin UI

The Devices page gains a **Pending devices** section above the device table.
Each row shows:

- The code, formatted for visual comparison with the TV.
- Requested display name, app version, Android version and request time.
- **Authorize** and **Deny** form buttons.

The section uses the existing form-POST + redirect pattern and form CSRF
dependency. A pending row is removed from the section after approval or denial.
The admin does not type the code; it is shown only so the admin can match the
physical TV to the request.

### 5.5 Redeem

After receiving the one-time token, the TV calls the existing
`POST /api/v1/enrolment/redeem` with:

```json
{
  "token": "<enrolment_token>",
  "display_name": "Living Room TV",
  "device_public_key": "<same public key used for pairing>",
  "app_version": "0.2.0",
  "android_version": "9"
}
```

The backend allocates the tunnel address, adds the peer, returns the device
API token and tunnel config, and marks the enrolment token redeemed.

## 6. Backend data model

```text
device_pairings
├── id                      string(36) primary key
├── code                    string(9) unique, e.g. K7M4-P9Q2
├── poll_token_hash         string(64) indexed
├── display_name            string(64)
├── device_public_key       string(128)
├── app_version             string(32) nullable
├── android_version         string(32) nullable
├── created_at              datetime
├── expires_at              datetime indexed
├── approved_at             datetime nullable
├── approved_by_admin_id    FK admin_users.id nullable
├── denied_at               datetime nullable
└── delivered_at            datetime nullable
```

Alembic adds the table and indexes. No existing table changes are required.
`approved_at`, `denied_at` and `delivered_at` are mutually consistent;
`status` is derived:

- `denied` if `denied_at` is set.
- `expired` if `expires_at <= now` and not approved.
- `delivered` if `delivered_at` is set.
- `approved` if `approved_at` is set.
- `pending` otherwise.

## 7. Android components

### 7.1 `SecureConfigStore`

- Creates or loads a 256-bit AES key in Android Keystore with alias
  `nyota.protection.v1`.
- AES/GCM/NoPadding; random 12-byte IV per write; stores `iv + ciphertext` as
  Base64 in a dedicated SharedPreferences file.
- Encrypts one JSON blob containing the API token, tunnel config and auto-connect
  flag.
- Deletes the blob when protection is reset or the device is revoked.
- Never returns the private key or API token to UI code.

### 7.2 `DeviceIdentityStore`

- Generates `com.wireguard.crypto.KeyPair()` on first pairing.
- Sends only `publicKey.toBase64()` to the backend.
- Stores the private key inside the encrypted config blob.
- Reuses the keypair for pairing retries until a pairing succeeds or expires.
- Generates a fresh keypair for a new pairing after reset or re-pair.

### 7.3 `NyotaControlClient`

Base URL comes from `BuildConfig.NYOTA_API_BASE_URL`, default
`https://nyota.tands.co.ke`. All calls use HTTPS and a 15-second connect/read
timeout.

Methods:

- `requestPairing(displayName, publicKey, appVersion, androidVersion)`
- `pollPairing(code, pollToken)`
- `redeem(token, displayName, publicKey, appVersion, androidVersion)`
- `fetchConfig(apiToken)`
- `sendHeartbeat(apiToken, vpnState, dnsState)`
- `fetchStatus(apiToken)`

JSON errors map to typed failures: `Unauthorized`, `NotFound`, `Conflict`,
`RateLimited`, `ServerError`, `NetworkError`, `MalformedResponse`.

No request or response body containing a secret is logged.

### 7.4 `PairingCoordinator`

- Generates the keypair and calls `requestPairing`.
- Persists code, poll token and expiry encrypted so a process restart can resume
  polling.
- Polls every 3 seconds with a 10-minute cap and a 3-second network backoff.
- Stops on `denied`, `expired`, `delivered` without a token, or cancellation.
- On `approved`, calls `redeem`, saves the returned config, then requests VPN
  consent before starting the service.
- Exposes `PairingSnapshot` to the Protection screen.

### 7.5 `NyotaTunnel` and `ProtectionManager`

`NyotaTunnel` implements `com.wireguard.android.backend.Tunnel` with name
`nyota` and forwards `onStateChange` to `ProtectionManager`.

`ProtectionManager`:

- Holds one stable `GoBackend` and `NyotaTunnel` for the process lifetime.
- Builds `Config` with `Config.Builder`:
  - interface address from `address`
  - DNS server from `dns`
  - private key from `SecureConfigStore`
  - peer public key from `server_public_key`
  - endpoint from `endpoint`
  - allowed IP from `allowed_ips`
  - keepalive from `persistent_keepalive`
- Calls `GoBackend.setState(tunnel, State.UP, config)` on the executor.
- Calls `GoBackend.setState(tunnel, State.DOWN, null)` to disconnect.
- Maps `BackendException.Reason.VPN_NOT_AUTHORIZED` to
  `PERMISSION_REQUIRED`; a VPN transport already present while our tunnel is
  down maps to `VPN_CONFLICT`; other start failures map to `ERROR`.
- Publishes state changes on the main thread.

### 7.6 DNS-only enforcement

Before saving or applying a config, the client validates:

- `allowed_ips` parses as exactly one IPv4 `/32`.
- `dns` parses as an IPv4 address equal to the host in `allowed_ips`.
- `address` parses as an IPv4 `/32`.
- `server_public_key` is a valid WireGuard key.
- `endpoint` is `host:port` with port `1–65535`.
- `persistent_keepalive` is `0–65535`.

Any broader route, IPv6 route, DNS outside the route, or malformed field is a
config error. The app never applies it and reports `ERROR` with a safe detail.
This prevents a compromised backend from silently enabling a full tunnel.

### 7.7 `DnsProbe`

Sends a minimal UDP DNS A query for `example.com` to the configured resolver
with a 3-second timeout. A response with any DNS header and matching
transaction ID means the DNS path is reachable. A blocked answer such as
`0.0.0.0` still counts as reachable because AdGuard responded.

The probe runs after the tunnel reports `UP` and after reconnect. It is not run
while the tunnel is down. A failed probe keeps the tunnel state `CONNECTED` only
if the handshake is fresh, but sets DNS state to `ERROR`; the UI must show
filtering as unavailable.

## 8. State model

`ProtectionState` keeps its current values and adds `REVOKED`:

```text
NOT_CONFIGURED, PERMISSION_REQUIRED, DISCONNECTED, CONNECTING,
CONNECTED, RECONNECTING, ERROR, VPN_CONFLICT, REVOKED
```

`REVOKED` displays the label `Revoked`.

`ProtectionSnapshot` keeps `tunnel`, `dns`, `backend`, `detail`,
`lastUpdatedMillis` and adds:

- `configVersion: Int?`
- `policy: String?`
- `assignedAddress: String?`
- `endpoint: String?`
- `lastHandshakeMillis: Long?`

Rules:

- `NOT_CONFIGURED`: no saved config.
- `PERMISSION_REQUIRED`: config exists but `VpnService.prepare()` returned a
  consent intent, or the backend rejected the start for missing consent.
- `CONNECTING`: start requested, no fresh handshake yet.
- `CONNECTED`: `GoBackend` reports `UP` and the peer handshake is within 180
  seconds.
- `RECONNECTING`: retry after network change or transient failure.
- `ERROR`: start, config, handshake or DNS failure that needs attention.
- `VPN_CONFLICT`: another VPN is active and Nyota cannot own the VPN.
- `REVOKED`: the API returned `401`; the tunnel is stopped and the config is
  marked unusable until reset.

`dns` is `CONNECTED` only after a successful probe; otherwise it is
`DISCONNECTED`, `ERROR` or `NOT_CONFIGURED` with a safe detail.

`backend` is `CONNECTED` after a successful config fetch or heartbeat within the
last 120 seconds, `ERROR` after a network/server failure, and `NOT_CONFIGURED`
before enrolment.

## 9. Service lifecycle

`ProtectionService` is a foreground service with
`foregroundServiceType="specialUse"` and
`android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE="vpn"`.

Commands:

- `ACTION_CONNECT`
- `ACTION_DISCONNECT`
- `ACTION_RECONNECT`
- `ACTION_SYNC`

Behaviour:

- `onStartCommand` handles commands on a single-thread executor and returns
  `START_STICKY`.
- `startForeground` uses the special-use type on API 34+ and the two-argument
  form below that. Failures are caught and surfaced as `ERROR`, never silently
  ignored.
- The notification shows the current tunnel/DNS state, a return-to-app
  `PendingIntent` and a Disconnect action.
- A registered `ConnectivityManager.NetworkCallback` triggers reconnect on
  available/default-network changes with a 2-second debounce.
- Heartbeats run every 60 seconds while the service is active. The heartbeat
  response's `config_version` is compared with the saved config; a change
  fetches `/device/config`, saves it and reconnects.
- Backoff is 2s, 4s, 8s, 16s, 30s, then 30s cap while the app is in the
  foreground-service state. A `401` stops retries and enters `REVOKED`.
- `ACTION_DISCONNECT` sets `autoConnect=false`, brings the tunnel down and stops
  the foreground service. `ACTION_CONNECT` sets `autoConnect=true`.

`BootReceiver` listens for `BOOT_COMPLETED` and starts the service only when a
config exists and `autoConnect` is true. It catches
`ForegroundServiceStartNotAllowedException` and other start failures.

`NyotaApplication` registers `GoBackend.setAlwaysOnCallback` and starts the
service when the OS activates Nyota as an Always-on VPN. The app does not try to
enable Always-on or lockdown itself; the Protection screen explains the system
setting and opens the relevant Android VPN settings page where supported.

## 10. UI

### 10.1 Protection screen

The screen replaces the disabled placeholder with:

- **Pair this TV** button when not configured.
- Pairing panel: code in large text, “Waiting for an administrator”, expiry
  countdown and Cancel.
- **Allow VPN** button when permission is missing.
- A notification-permission request on API 33+ before the first foreground
  service start; denial does not block the tunnel but the persistent
  notification remains visible in the system task manager.
- Tunnel, DNS-filtering and backend rows using `ProtectionState.label`.
- Connect, Disconnect and Retry actions based on state.
- Safe detail text, e.g. “Another VPN is active” or “Device revoked”.
- “Reset protection” action after revocation or for re-pairing. Reset deletes
  the encrypted blob and keypair; it does not claim to revoke the server peer.

The status bar and Home protection summary use the same snapshot. No screen
shows “Connected” unless the snapshot says so.

### 10.2 Accessibility and TV constraints

- All actions are D-pad focusable in a deterministic order.
- Code text uses a monospace font and a minimum 24sp size.
- State changes are announced with `View.announceForAccessibility`.
- The layout remains usable at 720p with the existing scroll container.
- Notification text never includes keys, tokens or full config.

## 11. Security and privacy

- Private key generated on-device; only the public key is transmitted.
- API token and private key encrypted with a non-exportable Keystore key.
- Pairing poll token stored as a hash server-side; code alone cannot retrieve
  the enrolment token.
- Pairing code is an identifier, not an authorisation secret; approval requires
  an authenticated admin session and CSRF.
- All pairing, approval, denial and redemption attempts are rate-limited.
- Enrolment tokens remain single-use, hashed and short-lived.
- Admin approval does not create a peer; redemption remains the single
  provisioning point.
- Device revocation removes the peer and invalidates credentials; the app stops
  on `401`.
- Logs redact authorization headers, API tokens, poll tokens, private keys and
  full configs.
- `allowBackup` remains `false`; no protection secret enters Android backup.
- No query history, browsing data or DNS query contents are stored on the TV or
  sent to Nyota Control.

## 12. Dependencies and build

Add to `app/build.gradle.kts`:

```kotlin
compileOptions {
    isCoreLibraryDesugaringEnabled = true
}

dependencies {
    implementation("com.wireguard.android:tunnel:1.0.20260102")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.3")
}
```

Add `buildConfigField("String", "NYOTA_API_BASE_URL", "\"https://nyota.tands.co.ke\"")`.
Allow a Gradle property override for local testing without changing source.

Manifest additions:

- `INTERNET`
- `ACCESS_NETWORK_STATE` (already present)
- `FOREGROUND_SERVICE`
- `FOREGROUND_SERVICE_SPECIAL_USE`
- `POST_NOTIFICATIONS`
- `RECEIVE_BOOT_COMPLETED`
- `android:name=".NyotaApplication"`
- `ProtectionService` with `exported="false"` and the special-use subtype
- `BootReceiver` with the boot intent filter

No other runtime dependency is added.

## 13. Error handling

- Pairing request failure: show retry with a safe reason; do not display raw
  server bodies.
- Approval timeout: show expired and offer a new code.
- Redeem conflict (duplicate key): discard the keypair and start a new pairing.
- Config validation failure: do not apply; show `ERROR`.
- VPN consent denied: `PERMISSION_REQUIRED`; config stays saved.
- Another VPN active: `VPN_CONFLICT`; explain that only one VPN can run.
- Backend unreachable: keep an established tunnel running, mark backend
  `ERROR`, retry heartbeat with backoff.
- Revoked device: `REVOKED`, tunnel stopped, credentials cleared, re-pair
  required.
- Secure-store corruption: clear the blob, show `NOT_CONFIGURED` and require
  re-pairing.

## 14. Testing

### 14.1 Backend

- Pairing request creates a pending row, returns a formatted code and stores
  only the poll-token hash.
- Code uniqueness and expiry.
- Wrong poll token and unknown code return `404`.
- Pending, approved, denied, expired and delivered status transitions.
- Approval requires admin session and CSRF.
- Approval rejects expired rows and duplicate public keys.
- First poll after approval returns a token once; second poll returns
  `delivered`.
- Redeem creates the device, address and peer exactly once.
- Pairing rate limits.
- Migration upgrades an empty database and preserves existing tables.

### 14.2 Android unit tests

- Config validator accepts the backend's DNS-only shape and rejects broader
  routes, mismatched DNS, IPv6 routes and malformed endpoints.
- State mapping for every `ProtectionState`, including conflict and revoked.
- Pairing code formatting and expiry countdown.
- API JSON parsing and typed error mapping.
- Secure-store round trip with a fake cipher; no plaintext private key or API
  token in preferences.
- DNS probe parser accepts a valid response and rejects timeouts/malformed
  packets.

### 14.3 Android instrumentation

- Protection screen states for not configured, pairing, permission required,
  connected, error and revoked.
- Pairing flow with a fake API: code displayed, approval polled, redeem called,
  config saved.
- Status bar and Home summary update from the same snapshot.
- D-pad focus order remains deterministic.
- No screen claims “Connected” before a connected snapshot.

### 14.4 Real-device acceptance

1. Clean install shows `NOT_CONFIGURED`.
2. TV requests pairing; admin sees the same code and authorises.
3. TV redeems, requests VPN consent, connects, and reports a fresh handshake.
4. DNS query reaches AdGuard; filtering is observed.
5. Non-DNS traffic does not traverse the VPS.
6. DNS over UDP and TCP works.
7. Permission denial shows `PERMISSION_REQUIRED`.
8. Reboot reconnects when auto-connect is enabled and Android permits.
9. Wi-Fi disconnect/reconnect and Wi-Fi/Ethernet transition recover.
10. Backend outage leaves the tunnel usable and marks backend `ERROR`.
11. Another VPN active shows `VPN_CONFLICT`.
12. Revoked device cannot reconnect and shows `REVOKED`.
13. Private key and API token do not appear in logcat or crash output.
14. Layout and focus work at 720p, 1080p and 4K.

## 15. Out of scope

- Full-tunnel VPN mode.
- Per-device policy selection.
- QR-code pairing.
- Google Play or AAB publishing.
- Release signing and versioned release APK (sub-project 6).
- Live AdGuard query contents on the TV.
- Automatic enabling of Android Always-on VPN or lockdown.
