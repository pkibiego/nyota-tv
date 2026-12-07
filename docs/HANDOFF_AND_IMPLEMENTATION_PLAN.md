# Nyota TV — Project Handoff and Implementation Plan

**Project:** Nyota TV  
**Handoff version:** 1.0  
**Date:** 6 December 2026  
**Purpose:** Give a second development agent enough context and implementation direction to complete the VPN/DNS protection, backend and administration components, and integrate them with the existing Android launcher.

---

# 1. Executive overview

Nyota TV is a lightweight Android TV launcher with integrated DNS privacy protection delivered through a WireGuard tunnel, plus a small central management service for family-owned TVs.

The intended first release:
- Runs on ordinary Android TV devices without root.
- Supports Android 9 (API 28) and later.
- Is distributed by sideloaded APK.
- Uses a **DNS-only WireGuard tunnel** by default: DNS requests go to the family VPS and AdGuard Home; ordinary streaming/application traffic goes directly to the internet.
- Uses a small VPS, initially planned around 1 vCPU / 1 GB RAM.
- Supports multiple family TVs, each with its own WireGuard identity and configuration.
- Keeps the launcher useful when the VPS or management API is temporarily unavailable.
- Uses a dark, minimal visual design with a restrained gold star identity.

Product name: **Nyota TV** (“nyota” means “star” in Swahili).  
Design direction: dark / minimal / star branding.  
Product promise: “Your TV. Your space.”

## 1.1 Main product components

1. **Nyota Launcher (Android):** home screen, app discovery, favourites, app library, remote navigation, quick settings and settings entry points.
2. **Nyota Protect (Android networking component):** WireGuard tunnel lifecycle, DNS routing, VPN status, reconnection, diagnostics and user-facing protection state.
3. **Nyota DNS (VPS):** AdGuard Home, upstream DNS, blocklists, allowlists and aggregate filtering statistics.
4. **Nyota Control (VPS):** FastAPI management API, device enrolment, per-device configuration, health status and administration.
5. **Nyota Admin (web):** private family administration interface for enrolled devices, configuration, policy and operational status.

Keep these components modular. The launcher must not own the VPN lifecycle. A launcher process restart must not unnecessarily stop protection.

---

# 2. Decisions already made

| Area | Decision |
|---|---|
| Product name | Nyota TV |
| Brand | Four-point/geometric star; subtle gold accent |
| UI | Dark, minimal, uncluttered |
| Android minimum | Android 9 / API 28 |
| Distribution | Sideload APK |
| Initial tunnel mode | DNS-only WireGuard tunnel |
| VPN transport | WireGuard |
| DNS filtering | AdGuard Home |
| Initial primary blocklist | Hagezi Pro++ (validate current list URL and suitability before deployment) |
| Backend | FastAPI |
| Initial database | SQLite |
| VPS target | Small VPS, approximately 1 vCPU / 1 GB RAM |
| Root requirement | None on TV |
| Primary interaction | D-pad / Android TV remote |
| Deployment philosophy | Native system services initially; avoid Docker on the 1 GB VPS until resource use is measured |

The first implementation should not silently switch to full-tunnel VPN. Full-tunnel mode is a possible future option, but is outside the agreed initial scope.

---

# 3. Work already completed — Stage 1

A starter Android Studio project has been created and packaged as `nyota-tv-stage-1-source.zip`.

It contains 15 files:

```text
nyota-tv-stage-1/
├── README.md
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
└── app/
    ├── build.gradle.kts
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── java/com/nyota/tv/
        │   │   ├── MainActivity.kt
        │   │   ├── data/
        │   │   │   ├── AppInfo.kt
        │   │   │   ├── AppRepository.kt
        │   │   │   └── FavoritesStore.kt
        │   │   ├── ui/
        │   │   │   └── AppTileView.kt
        │   │   └── res/values/
        │   │       ├── colors.xml
        │   │       ├── strings.xml
        │   │       └── styles.xml
        └── test/java/com/nyota/tv/data/
            └── FavoritesStoreTest.kt
```

### Implemented in Stage 1
- Android Gradle Kotlin DSL project foundation.
- Application ID / namespace: `com.nyota.tv`.
- Minimum SDK 28 (Android 9).
- Compile SDK 35 and target SDK 35.
- Android TV HOME / DEFAULT / LEANBACK launcher manifest intent filters.
- Leanback launchable application discovery using package manager queries.
- Application labels and icons.
- Application launching.
- Favourite package persistence using SharedPreferences.
- Focusable app tiles and basic D-pad focus treatment.
- Long-press / MENU / BUTTON_Y favourite toggle.
- Refresh action.
- Dark Nyota palette, gold star wordmark and basic home layout.
- README with Android Studio and sideload instructions.
- A minimal unit test for stable preference keys.

### Stage 1 limitations / verification status
- The ZIP was checked for archive integrity. It has not yet been built with Gradle or Android SDK in the environment where it was generated.
- The next agent must import the project into Android Studio, sync Gradle, compile, fix any build/runtime defects and test on an Android TV emulator/device before treating Stage 1 as complete.
- The current screen is a foundation, not the final approved UX. It does not yet implement the complete five-section navigation design.
- No VPN, DNS, backend, admin dashboard, device enrolment, telemetry, or production security code exists yet.
- The Stage 1 project currently has a basic test only; meaningful unit, instrumentation and device tests are still required.
- Inspect the current implementation rather than assuming it is production-ready. In particular, validate app discovery visibility, remote long-press behaviour, layout sizing/focus restoration, and behaviour on Android 9 and Android 15+.
- The source includes no generated Gradle wrapper. Generate one with a compatible Gradle distribution or add a verified wrapper and commit its wrapper JAR and properties.

**Important:** Continue from the supplied Stage 1 source. Do not replace the project with a new unrelated starter or discard existing functionality without a documented reason.

---

# 4. Target architecture

## 4.1 Android device

```text
Nyota TV Android application
│
├── Launcher UI
│   ├── Home
│   ├── All Apps
│   ├── Protection Centre
│   ├── Quick Settings
│   └── System Settings
│
├── Application layer
│   ├── App discovery / launch
│   ├── Favourites / preferences
│   ├── Navigation / D-pad focus
│   └── Status presentation
│
├── Nyota Protect
│   ├── VPN permission and lifecycle
│   ├── WireGuard tunnel controller
│   ├── DNS route configuration
│   ├── Reconnect / network-change handling
│   ├── Local configuration cache
│   └── Protection diagnostics
│
└── Nyota Control client
    ├── Device enrolment
    ├── Authenticated API client
    ├── Configuration sync
    └── Health heartbeat
```

The VPN component should be a separate Android service/module with a narrow interface to the UI. The UI reads state and issues authorised commands; it must not be responsible for maintaining the tunnel itself.

## 4.2 VPS

```text
Internet
  │
  ├── HTTPS :443
  │     └── Reverse proxy (Caddy or equivalent)
  │           └── FastAPI / Nyota Control
  │                 └── SQLite
  │
  └── WireGuard UDP :51820
        └── WireGuard interface (e.g. wg0)
              └── AdGuard Home DNS :53
                    └── Configured upstream resolvers
```

Only the required ports should be exposed. The AdGuard Home admin UI and DNS service must not be exposed publicly. DNS should listen on the WireGuard interface/private VPN address. The admin UI should be private (reachable over an administrative VPN, private network, or a carefully restricted management path).

---

# 5. VPN implementation plan — Nyota Protect

## 5.1 Required behaviour

Implement a real WireGuard client on Android 9+ without root, using Android's `VpnService` model and a maintained, official WireGuard Android integration/library. Before selecting the dependency, verify the current official integration instructions, artifact coordinates, minimum API and licensing. Do not invent or rely on an abandoned third-party wrapper.

Android permits only one active VPN service per user/profile. Detect/report conflicts with another VPN instead of silently claiming protection is active.

The application must:
- Explain why VPN permission is required.
- Request the system VPN consent through the supported Android flow.
- Start/stop the tunnel through a dedicated service/controller.
- Run as a foreground service with a persistent notification where required.
- Reconnect after network changes and device reboot where Android permits.
- Support Android Always-on VPN and “Block connections without VPN” (lockdown) as user-configurable OS settings, but do not claim the app can silently enable these restricted settings itself.
- Expose truthful states: `NOT_CONFIGURED`, `PERMISSION_REQUIRED`, `DISCONNECTED`, `CONNECTING`, `CONNECTED`, `RECONNECTING`, `ERROR`, `VPN_CONFLICT`.
- Preserve the last known valid configuration encrypted at rest.
- Keep the tunnel working if the launcher activity is destroyed.
- Provide clear failure reasons and diagnostics without exposing private keys.

## 5.2 DNS-only tunnel design

The agreed initial design is **split tunnelling for DNS only**.

Suggested addressing (illustrative; choose a non-conflicting private range after checking the VPS/network):
- WireGuard server tunnel address: `10.66.0.1/24`
- Each TV: unique `10.66.0.x/32`
- DNS resolver presented to Android: `10.66.0.1`
- WireGuard client AllowedIPs: only `10.66.0.1/32`
- DNS traffic: UDP and TCP port 53 to the resolver address
- All other destination traffic: direct through the TV's normal network, not routed through the VPS.

Do not copy these example addresses blindly. Make address allocation configurable and detect collisions.

The Android VPN interface must advertise the DNS server address to the OS and establish only the route required to reach that DNS address. WireGuard AllowedIPs must be restricted to the DNS resolver host route. The server must not forward general client traffic to the public internet.

The implementation agent must verify the exact behaviour of the selected WireGuard Android library and Android `VpnService` implementation. In particular:
- Confirm the system resolver sends ordinary DNS queries to the VPN-provided DNS address.
- Confirm UDP and TCP DNS work.
- Confirm non-DNS traffic bypasses the tunnel.
- Confirm DNS queries cannot accidentally escape through the physical interface during tunnel failure if the product is showing “protected”.
- Test IPv4 and IPv6 behaviour. Do not leave an IPv6 DNS leak path while claiming DNS protection.
- Test captive portals, DHCP changes, Wi-Fi/Ethernet transitions and sleep/resume.
- Be explicit about Android Private DNS / DNS-over-TLS behaviour and device-manufacturer differences.

A DNS-only tunnel is not a full privacy VPN. The UI must state that web/video traffic is not routed through the VPS.

## 5.3 DNS bypass and limitation handling

DNS filtering cannot guarantee blocking:
- Ads served from the same domains as content.
- Ads embedded directly in video streams.
- Hard-coded IP connections.
- Application-level DNS-over-HTTPS (DoH).
- Application-level DNS-over-TLS (DoT).
- Apps using their own encrypted proxy/resolver.

Android Private DNS can supersede ordinary DNS in some configurations. Detect and communicate this where feasible. Do not promise that all DoH/DoT can be disabled on unrooted stock Android TV. Maintain a curated list of known public DoH endpoints as an optional policy, but explain that blocking these endpoints can break applications and is not comprehensive. Any endpoint blocking must be separately tested and disabled by default until validated.

Do not use broad IP blocks for advertising networks as the primary mechanism; shared CDN/cloud IPs can cause collateral damage.

## 5.4 Key management and provisioning

- Generate a unique WireGuard keypair on each TV, preferably on-device.
- The private key must never be sent to the backend or written to logs.
- The backend receives the public key and allocates a unique tunnel address.
- Server peer configuration is generated server-side.
- The client receives only its own configuration fields: server public key, endpoint, assigned address, DNS resolver, AllowedIPs and keepalive settings.
- Store the client private key and resulting sensitive configuration using Android Keystore-backed encryption.
- Support device revocation: remove the server peer and invalidate API credentials.
- Never share a single WireGuard peer/key among multiple TVs.
- Ensure provisioning tokens are single-use, short-lived and rate-limited.

## 5.5 Android implementation deliverables

Create a clean package/module such as:

```text
android/app/src/main/java/com/nyota/tv/protection/
├── model/
│   ├── ProtectionState.kt
│   ├── TunnelConfig.kt
│   └── ProtectionStats.kt
├── vpn/
│   ├── WireGuardController.kt
│   ├── NyotaVpnService.kt
│   ├── TunnelRepository.kt
│   ├── NetworkChangeReceiver.kt
│   └── BootReceiver.kt
├── config/
│   ├── SecureConfigStore.kt
│   └── DeviceIdentityStore.kt
├── api/
│   └── NyotaControlClient.kt
└── diagnostics/
    └── ProtectionDiagnostics.kt
```

This is a suggested structure, not a requirement to create empty files. Implement meaningful classes and tests.

Provide:
- Foreground notification with connection state and a return-to-app action.
- Explicit start/stop/reconnect controls.
- Boot/network-change handling subject to Android background execution rules.
- State observation for the Protection Centre.
- Safe handling of VPN permission denial and another active VPN.
- No private-key logging.
- No false “connected” status based only on a service-start event. Confirm tunnel handshake and DNS reachability.

## 5.6 VPN acceptance tests

1. Fresh install: VPN state is unconfigured and UI explains setup.
2. User grants permission: tunnel establishes and handshake is observed.
3. User denies permission: app reports permission required; no false connected state.
4. Reboot: configured tunnel reconnects where OS policy allows.
5. Wi-Fi disconnect/reconnect: tunnel recovers.
6. Wi-Fi to Ethernet transition: tunnel recovers.
7. VPS unreachable: state changes to error/disconnected; UI does not claim protection.
8. DNS query to test domain reaches AdGuard Home through WireGuard.
9. HTTP/streaming traffic does not traverse the VPS in DNS-only mode.
10. DNS over UDP and TCP is tested.
11. IPv6 DNS behaviour is tested.
12. Another VPN active: clear conflict state.
13. Private key never appears in logs, crash reports or API requests.
14. Revoked device cannot re-establish its tunnel.

---

# 6. DNS implementation plan — Nyota DNS / AdGuard Home

## 6.1 Responsibilities

Use AdGuard Home as the DNS filtering engine rather than implementing a DNS proxy/blocklist engine from scratch.

Nyota Control should manage a constrained set of AdGuard settings and retrieve health/aggregate statistics. Do not expose the AdGuard Home admin API directly to Android clients or the public internet.

## 6.2 Initial policy

Initial primary list: Hagezi Pro++ (verify the current official list URL, update cadence, licensing/usage terms and resource footprint before activation).

Start with a controlled set of categories:
- Advertising
- Tracking
- Analytics
- Telemetry
- Malware
- Phishing

Use a small, curated allowlist workflow for false positives. Avoid stacking many overlapping blocklists before measuring memory, DNS latency and false-positive rates.

Provide policy profiles only if needed:
- `standard`
- `aggressive` (initial family choice)
- `custom`

The agreed preference is aggressive filtering, but the UI must still make breakage recovery easy.

## 6.3 DNS server configuration

- Bind DNS listeners to the WireGuard interface/private VPN address.
- Permit DNS requests only from known WireGuard client subnet/peers.
- Firewall public interface so UDP/TCP 53 is not open to the internet.
- Configure reliable upstream resolvers (DoH/DoT or standard DNS, chosen and documented).
- Enable upstream health checks and sensible timeouts.
- Keep AdGuard Home web administration private.
- Persist configuration and list state with secure filesystem permissions.
- Ensure the AdGuard process starts after network/WireGuard dependencies where necessary.

## 6.4 Statistics and privacy

Display:
- DNS queries processed.
- Queries blocked.
- Block rate.
- Breakdown by block category if reliably available.
- AdGuard health and last successful DNS response.

Do not expose detailed per-domain browsing histories in the family dashboard by default. Prefer aggregate counters and short-lived diagnostic logs. Set and document log retention. Provide a way to disable or clear diagnostic logging.

The interface must distinguish:
- Queries seen by the DNS resolver.
- Queries blocked by filtering.
- Tunnel health.
- Backend/API health.

These are separate signals.

## 6.5 DNS acceptance tests

- Resolver is reachable from an enrolled WireGuard peer.
- Resolver is not reachable from arbitrary public internet clients.
- Known test advertising/tracker domains are blocked.
- Allowlisted test domain resolves.
- False-positive recovery works.
- UDP and TCP DNS both function.
- Upstream failure is visible and handled.
- AdGuard restart recovers without manual intervention.
- DNS statistics are accurately labelled and aggregated.
- No public open resolver is created.

---

# 7. Backend implementation plan — Nyota Control

## 7.1 Technology

- Python 3.12+ (verify VPS distribution support).
- FastAPI.
- Pydantic.
- SQLAlchemy 2.x.
- SQLite initially, with Alembic migrations.
- Uvicorn behind Caddy or another maintained TLS reverse proxy.
- systemd services.
- Avoid Redis, Kubernetes and unnecessary services.
- Do not require Docker on the initial 1 GB VPS.

Use typed request/response models, service/repository separation, structured logging and automated tests.

## 7.2 Core backend responsibilities

1. Admin authentication and session management.
2. Device enrolment and revocation.
3. Device identity and public-key registration.
4. WireGuard peer allocation and configuration.
5. AdGuard Home configuration/status integration.
6. Device configuration and policy distribution.
7. Device health heartbeat and last-seen status.
8. Aggregate DNS/protection statistics.
9. Audit trail for administrative actions.
10. Health and readiness endpoints.

The backend must not receive or store a device's WireGuard private key.

## 7.3 Suggested API surface

Version all endpoints under `/api/v1`.

### Enrolment
- `POST /api/v1/enrolment/redeem` — redeem a one-time enrolment token.
- `POST /api/v1/devices/register` — register device metadata and WireGuard public key.
- `POST /api/v1/devices/{device_id}/rotate-key` — rotate public key through an authenticated flow.
- `POST /api/v1/devices/{device_id}/revoke` — administrative revocation.

### Device client
- `GET /api/v1/device/config` — retrieve the authenticated device's desired configuration/version.
- `POST /api/v1/device/heartbeat` — report app version, OS version, current state and timestamp.
- `GET /api/v1/device/status` — retrieve minimal status relevant to that device.
- `POST /api/v1/device/diagnostics` — submit redacted diagnostic events, with strict size and rate limits.

### Administration
- `POST /api/v1/admin/auth/login`
- `POST /api/v1/admin/auth/logout`
- `GET /api/v1/admin/me`
- `GET /api/v1/admin/devices`
- `GET /api/v1/admin/devices/{device_id}`
- `PATCH /api/v1/admin/devices/{device_id}`
- `POST /api/v1/admin/devices/{device_id}/revoke`
- `GET /api/v1/admin/policies`
- `PUT /api/v1/admin/policies/{policy_id}`
- `GET /api/v1/admin/overview`
- `GET /api/v1/admin/audit`

### Operations
- `GET /health/live`
- `GET /health/ready`

The final agent may adjust endpoint naming, but must document the final OpenAPI contract and keep Android client and server in sync.

## 7.4 Device enrolment flow

Recommended flow:
1. Administrator creates a short-lived, single-use enrolment token for a named TV.
2. User opens Nyota Protect setup on TV and enters/scans the token.
3. TV generates its own WireGuard keypair locally.
4. TV submits the token, public key and minimal device metadata over HTTPS.
5. Backend validates token, allocates device ID and unique tunnel address, registers the WireGuard peer, and creates a device API credential.
6. Backend returns the server public key, endpoint, client address, DNS address, AllowedIPs and configuration version.
7. TV encrypts sensitive configuration locally and starts the tunnel after VPN permission is granted.
8. Token is consumed and cannot be reused.
9. Admin dashboard shows the new device and last-seen status.

Protect against replay, brute force, token leakage, duplicate registration and race conditions.

## 7.5 WireGuard peer management

The backend must implement safe, idempotent peer management:
- Unique device ID and unique tunnel address.
- Unique public key per device.
- Validate public-key format.
- Add/update/remove peer through a controlled mechanism.
- Do not interpolate user input into shell commands.
- Prefer a maintained WireGuard management API/library or carefully controlled `wg`/`wg-quick` integration using argument arrays and strict validation.
- Avoid rewriting the active interface config unsafely.
- Persist desired peer state in SQLite and reconcile it with live WireGuard state.
- Ensure revocation removes peer access promptly.
- Record administrative changes in audit log.

A periodic reconciliation task may compare database desired state with WireGuard live state. It must be idempotent and safe after reboot.

## 7.6 Database entities

At minimum:

**AdminUser**
- id
- username/email
- password_hash
- role
- is_active
- created_at
- last_login_at

**Device**
- id (UUID)
- display_name
- device_public_key
- tunnel_address
- status
- app_version
- android_version
- policy_id
- created_at
- last_seen_at
- revoked_at

**EnrollmentToken**
- id
- token_hash (never store plaintext token)
- display_name
- expires_at
- redeemed_at
- created_by

**DeviceCredential**
- id
- device_id
- credential_hash
- created_at
- expires_at
- revoked_at
- last_used_at

**Policy**
- id
- name
- filtering_profile
- enabled_categories (structured JSON)
- config_version
- is_default
- updated_at

**AuditEvent**
- id
- actor_admin_id
- action
- target_type
- target_id
- redacted_metadata
- created_at

**DeviceHeartbeat**
- id
- device_id
- app_version
- android_version
- vpn_state
- dns_state
- observed_at

Avoid storing raw domain histories in Nyota's own database. AdGuard may have its own query log; configure retention and privacy settings explicitly.

## 7.7 Security requirements

- HTTPS only for public API.
- Admin password hashes using Argon2id or another current password-hashing standard.
- Secure, HttpOnly, SameSite cookies for browser sessions.
- CSRF protection for cookie-authenticated state-changing browser requests.
- Rate limiting on login and enrolment.
- Short-lived, single-use enrolment tokens stored hashed.
- Random, revocable per-device API credentials; store only credential hashes server-side.
- Role-based authorisation, at least `owner` and `admin` (read-only role optional).
- Audit all privileged changes.
- Strict Pydantic validation and request size limits.
- No secrets in source control or logs.
- Secrets supplied through protected environment/config files with restrictive permissions.
- SQLite file permissions restricted to service account.
- Database backups encrypted and tested.
- Dependency pinning and vulnerability review.
- CORS disabled unless an explicitly configured frontend origin requires it.
- Do not expose AdGuard admin API or WireGuard management socket publicly.
- Never run the API as root.
- WireGuard peer operations should use a narrowly privileged helper or service boundary.
- Avoid shell injection and unsafe subprocess use.
- Document threat model and incident/revocation procedure.

## 7.8 Backend tests

- Unit tests for enrolment token lifecycle and expiry.
- Duplicate/replayed token rejection.
- Device credential authentication and revocation.
- Per-device authorisation isolation.
- Address allocation uniqueness and exhaustion.
- Public-key validation.
- Peer create/update/revoke idempotency.
- Policy versioning and sync.
- Heartbeat validation and rate limiting.
- Admin role enforcement.
- CSRF/session security.
- Audit event creation.
- API integration tests with temporary SQLite database.
- Migration tests from empty database to current schema.

---

# 8. Administration interface — Nyota Admin

## 8.1 Recommended approach

For the initial release, prefer a server-rendered FastAPI/Jinja2 + HTMX interface or a very small frontend. Do not introduce a large SPA build pipeline unless there is a clear benefit. The admin UI is a private family tool, not a public SaaS product.

The dashboard should be responsive for desktop and tablet. It is not required to run on the television.

## 8.2 Screens

### Login
- Username/email and password.
- Clear invalid-login response without revealing whether account exists.
- Rate limiting.
- Optional TOTP MFA as a follow-on security enhancement.
- Secure session handling.

### Overview
- Total registered TVs.
- Online/recently seen devices.
- Devices with VPN disconnected or errors.
- DNS resolver health.
- AdGuard Home health.
- Aggregate DNS requests and blocked count.
- VPS/service health.

Do not label a device “protected” based only on a recent heartbeat. Protection state should be based on recent client-reported tunnel state plus server-side WireGuard handshake/DNS reachability checks, with timestamp and confidence shown.

### Devices
- List device name, status, last seen, app version and assigned policy.
- Device detail page with public key fingerprint (never private key), tunnel address, last handshake, policy, configuration version and recent redacted events.
- Rename device.
- Revoke device.
- Regenerate enrolment token.
- View connection diagnostics.
- No remote arbitrary shell or command execution.

### Policies
- Select default policy.
- Configure filtering categories.
- Manage allowlist entries with reason and audit trail.
- Enable/disable a category.
- Publish new configuration version.
- Show last successful sync per device.

### System status
- WireGuard service status.
- AdGuard Home status.
- API status.
- Disk and memory usage.
- Last backup.
- Last successful upstream DNS check.
- Recent operational errors.

### Audit log
- Admin logins.
- Enrolment token creation/redemption.
- Device registration/revocation.
- Policy changes.
- Allowlist modifications.
- Configuration publishing.

## 8.3 Admin UX requirements

- Dark, minimal visual design consistent with Nyota branding.
- Clear status labels and timestamps.
- Confirm before revoking devices or making disruptive policy changes.
- Explain consequences of allowlist/blocklist changes.
- Avoid presenting raw DNS histories by default.
- All privileged actions require server-side authorisation; hiding buttons is not security.

---

# 9. VPS deployment and operations

## 9.1 Initial host

Target approximately 1 vCPU / 1 GB RAM. Use a current supported Debian or Ubuntu LTS image. Measure real memory usage before adding services. If AdGuard, WireGuard, API and reverse proxy exceed the available headroom, recommend a larger VPS rather than relying on swap as a substitute for adequate RAM.

For the first deployment:
- Install services natively under systemd.
- Use Caddy (or a maintained reverse proxy) for HTTPS.
- Use SQLite with scheduled encrypted backups.
- Keep AdGuard admin interface private.
- Keep SSH key-only and restrict source IP where practical.
- Enable security updates and a host firewall.
- Monitor disk, memory and service health.
- Document restore and peer-reconciliation procedures.

## 9.2 Network exposure

Example port policy (adjust to selected deployment):
- TCP 22: SSH, restricted to administrator IPs where possible.
- UDP 51820: WireGuard.
- TCP 443: HTTPS API/admin reverse proxy.
- TCP 80: only if needed for ACME HTTP challenge/redirect; otherwise use DNS challenge.
- UDP/TCP 53: **not public**; allow only from WireGuard interface/subnet.
- AdGuard admin port: private interface/admin-only.
- No public SQLite, metrics, debug or internal management ports.

Use IPv4 and IPv6 firewall policy deliberately. Do not assume an IPv4-only firewall protects IPv6.

## 9.3 Services

Suggested services:
- `wg-quick@wg0` or equivalent WireGuard service.
- `AdGuardHome`.
- `nyota-api` (Uvicorn under dedicated unprivileged service user).
- `caddy`.
- A small scheduled backup/reconciliation job if needed.

Use systemd restart policies, service dependencies and journal logging with rotation. Do not run the FastAPI application as root.

## 9.4 Backups and recovery

Back up:
- SQLite database using a consistent SQLite backup mechanism.
- AdGuard configuration and required persistent state.
- WireGuard server configuration/private key (encrypted and access-restricted).
- Application configuration and deployment manifests.

Never include client private keys because the server should not possess them. Test restoration to a clean host. Document how to revoke/rotate server keys and re-enrol devices.

---

# 10. Android launcher work still required

The Stage 1 launcher is not the full UX specification. Complete these areas while integrating the protection component:

1. Five-section navigation: Home, All Apps, Protection, Quick Settings, System Settings.
2. Home screen favourites and protection summary.
3. All Apps grid, search, sort A–Z/Z–A, filters (All/Favourites/Other).
4. Persistent top status: Wi-Fi/Ethernet, VPN state, time/date.
5. Protection Centre with accurate separate VPN/DNS/backend states.
6. Quick Settings shortcuts that invoke supported Android settings intents; do not pretend restricted system controls can be toggled programmatically.
7. System Settings category launcher.
8. Remote focus restoration, Back handling and predictable D-pad navigation.
9. TV safe areas and layout validation at 720p, 1080p and 4K.
10. Accessibility descriptions and readable contrast.

Avoid adding unnecessary dependencies. Keep UI and networking layers independently testable.

---

# 11. Delivery milestones and definition of done

## Milestone 0 — Stabilise Stage 1
- Open supplied project in Android Studio.
- Gradle sync and debug build succeed.
- Fix compile/runtime defects.
- Install on Android TV emulator and at least one physical target if available.
- Verify HOME selection, app discovery, app launching, favourites and remote navigation.
- Add a reproducible Gradle wrapper and document build commands.

## Milestone 1 — Backend and data model
- FastAPI app, SQLAlchemy models, migrations and tests.
- Admin authentication and role checks.
- One-time enrolment tokens.
- Device registration, credentials, heartbeat and revocation.
- OpenAPI documentation.

## Milestone 2 — VPS network foundation
- WireGuard server.
- Private AdGuard DNS listener.
- Firewall restrictions.
- DNS upstream and filtering list.
- Service supervision and backups.
- DNS-only routing proven with a test peer.

## Milestone 3 — Android protection
- Official/maintained WireGuard Android integration.
- VPN consent and foreground service.
- On-device key generation and secure storage.
- Enrolment and config retrieval.
- DNS-only route and accurate state machine.
- Network-change/reboot recovery.

## Milestone 4 — Admin dashboard
- Login/session security.
- Overview, devices, policies, system status and audit log.
- Device revoke and enrolment workflows.
- Responsive dark Nyota design.

## Milestone 5 — Integration and hardening
- End-to-end enrolment from dashboard to TV.
- Per-device peer provisioning.
- DNS filtering and allowlisting.
- Tunnel/DNS diagnostics.
- Failure/recovery tests.
- Privacy review, dependency audit and deployment runbook.

### Release acceptance
A release is not complete until:
- A clean TV can be enrolled without manual server-side peer edits.
- Each TV has a unique key and tunnel address.
- DNS queries are filtered through AdGuard over WireGuard.
- Non-DNS traffic bypasses the VPS in DNS-only mode.
- No public open DNS resolver exists.
- Revocation prevents a device reconnecting.
- Admin actions are authenticated, authorised and audited.
- The launcher remains usable during backend outage.
- VPN/DNS states are truthful and distinguishable.
- Build, test, installation, upgrade, backup and restore steps are documented.

---

# 12. Explicit non-goals for this release

- Rooting or modifying Android firmware.
- Guaranteed removal of in-stream or first-party video advertisements.
- Full-device traffic routing through VPS by default.
- Capturing or displaying a family's detailed browsing history.
- Public multi-tenant SaaS registration.
- Remote arbitrary shell execution on TVs.
- Silent activation of restricted Android system settings.
- Claiming that DNS-only filtering provides complete anonymity or full VPN protection.

---

# 13. Handoff instruction

Use the companion file `docs/AGENT_RESUME_PROMPT.md` as the direct task prompt. Treat this document as the product and technical source of truth. Where implementation details need to change, explain the reason, update the architecture/API documentation and keep the agreed Android 9+, sideload, DNS-only initial scope intact.


# Visual asset pack (added 7 December 2026)

The handoff now includes a ready-to-use visual asset pack; the receiving agent does not need image-generation capability for the initial branded launcher.

- `app/src/main/res/drawable-nodpi/nyota_wallpaper.webp`: dark 16:9 Nyota night-sky wallpaper.
- `app/src/main/res/drawable-nodpi/nyota_tv_banner.webp`: 16:9 Android TV banner with Nyota TV wordmark.
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml`: adaptive launcher icons.
- `app/src/main/res/drawable/nyota_star_mark.xml`: scalable geometric gold star.
- `app/src/main/res/drawable/nyota_star_pulse.xml` plus `res/animator/nyota_star_pulse*.xml`: optional slow 8% pulse for a connecting/loading state.
- `app/src/main/res/drawable/ic_shield_check.xml`, `ic_shield_alert.xml`, `ic_wifi.xml`, `ic_lock.xml`: status glyphs.
- `design-assets/brand/nyota-star.svg`, `nyota-wordmark.svg`, `palette.json`, and `design-assets/ASSET_GUIDE.md`: reusable brand files and usage guidance.

The Stage 1 manifest now references the Nyota adaptive icon and TV banner, and the home root uses the wallpaper. The generated image is an atmospheric background only; keep app tiles and system status symbols native/vector-based. Do not use a looping animated background. Use the pulse only for a meaningful transient state and stop it when no longer visible. Respect system animation settings. Verify banner cropping and wallpaper contrast on 720p, 1080p and 4K televisions.
