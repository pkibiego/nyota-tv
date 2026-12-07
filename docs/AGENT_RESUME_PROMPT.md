# Prompt: Resume and Complete Nyota TV

You are taking over an existing software project named **Nyota TV**. Your task is to continue from the supplied `nyota-tv-stage-1` Android Studio source and implement the remaining product end-to-end.

Read `docs/HANDOFF_AND_IMPLEMENTATION_PLAN.md` completely before coding. It is the source of truth for product decisions, architecture, security requirements, acceptance criteria and milestones.

## Product decisions — do not silently change
- Product: Nyota TV, a dark, minimal Android TV launcher with a restrained gold star identity.
- Android minimum: Android 9 / API 28.
- Distribution: sideloaded APK.
- Initial VPN: DNS-only WireGuard tunnel. Only DNS traffic should traverse the VPS; video and ordinary application traffic must bypass it.
- DNS engine: AdGuard Home.
- Backend: FastAPI + SQLite initially.
- VPS target: approximately 1 vCPU / 1 GB RAM; prefer native systemd services over Docker initially.
- No root requirement on Android TV.
- Remote/D-pad-first UX.
- Each TV must have its own WireGuard keypair and peer identity.

## Existing work
The supplied Stage 1 source archive contains the Android project foundation:
- Kotlin/Gradle project, `com.nyota.tv`.
- minSdk 28, compile/target SDK 35.
- Android HOME/DEFAULT/LEANBACK launcher registration.
- Leanback application discovery and launching.
- Basic favourites persistence.
- Focusable app tiles and initial D-pad behaviour.
- Nyota dark palette and basic star wordmark.
- README and one minimal unit test.

The archive has not yet been compiled in a verified Android SDK/Gradle environment. First import it, build it, fix defects and test it. Do not assume it compiles. Preserve and improve existing working code rather than replacing it wholesale.

## Your work

### A. Stabilise Stage 1
1. Inspect every existing source/configuration file.
2. Add a verified Gradle wrapper.
3. Perform Gradle sync and debug build.
4. Fix compile warnings/errors and runtime defects.
5. Test launcher registration, app discovery, app launching, favourites and remote focus.
6. Validate Android 9 compatibility and newer Android behaviour, especially target SDK 35 edge-to-edge/insets.
7. Add meaningful unit/instrumentation tests.
8. Update README with exact build and sideload instructions.

### B. Implement Nyota Control backend
Build a production-conscious FastAPI backend using Pydantic, SQLAlchemy 2.x, Alembic and SQLite. Use typed models, service/repository separation, structured logs and tests.

Implement:
- Admin login/session/logout and roles.
- Secure password hashing (Argon2id or current equivalent).
- Secure HttpOnly/SameSite cookies and CSRF protection for browser sessions.
- One-time, short-lived, single-use enrolment tokens stored as hashes.
- Device registration using a device-generated WireGuard public key.
- Unique device IDs and unique tunnel addresses.
- Per-device revocable API credentials; store only hashes.
- Heartbeats and last-seen status.
- Device configuration/policy version retrieval.
- Device revocation.
- WireGuard peer add/update/remove/reconciliation.
- AdGuard health/config/statistics integration through private local interfaces only.
- Audit events for privileged actions.
- `/health/live` and `/health/ready`.
- Versioned `/api/v1` API and complete OpenAPI documentation.

Never receive or store client WireGuard private keys. Never construct shell commands from user input. Do not expose AdGuard's management API or WireGuard management socket publicly.

Use the schema and endpoint guidance in the handoff. You may improve naming/normalisation, but document any changes and keep Android/backend contracts synchronised.

### C. Implement Nyota DNS infrastructure
Deploy AdGuard Home on the VPS:
- DNS listener only on the WireGuard private interface.
- Firewall prevents public UDP/TCP 53 access.
- Configure and test upstream DNS.
- Add Hagezi Pro++ only after verifying its current official source, update policy and resource footprint.
- Add controlled category policy and allowlist workflow.
- Configure retention/privacy; do not build detailed family browsing-history views.
- Expose only required aggregate health/statistics to Nyota Control.
- Test UDP and TCP DNS, blocked domains, allowlisted domains and upstream failure.

### D. Implement Nyota Protect on Android
Use a maintained official WireGuard Android integration/library. Verify current official integration instructions, dependency coordinates, licence and min API. Do not invent dependency coordinates or use abandoned wrappers.

Implement:
- Device keypair generation on-device.
- Android Keystore-backed storage for private key and sensitive configuration.
- VPN consent via Android `VpnService` flow.
- Foreground service and persistent notification as required.
- Explicit tunnel lifecycle and truthful state machine.
- Device enrolment against Nyota Control.
- Config retrieval and policy sync.
- DNS-only routing to the AdGuard resolver.
- Reconnection on network changes and reboot where Android permits.
- Tunnel handshake and DNS reachability checks.
- Conflict handling when another VPN is active.
- Diagnostics that redact secrets.
- Protection status observable by launcher UI.

DNS-only tunnel requirements:
- Configure Android DNS server as the private WireGuard resolver address.
- WireGuard AllowedIPs should include only the DNS resolver host route, not `0.0.0.0/0` or `::/0`.
- Ensure UDP and TCP DNS use the tunnel.
- Ensure ordinary streaming/application traffic bypasses the VPS.
- Test IPv4 and IPv6 DNS leakage.
- Detect/explain Android Private DNS and application DoH/DoT limitations.
- Do not claim all ads can be blocked; first-party/in-stream ads and encrypted resolver bypasses are limitations.
- Do not claim connected until handshake and DNS checks succeed.
- Support Android Always-on VPN / lockdown guidance, but do not claim the app can silently toggle restricted OS settings.

### E. Build Nyota Admin
Prefer FastAPI/Jinja2/HTMX or a small frontend to keep the 1 GB VPS footprint low.

Screens:
1. Secure login.
2. Overview with device count, last-seen state, WireGuard/AdGuard/API health and aggregate DNS statistics.
3. Device list and device detail.
4. Create enrolment token.
5. Rename/revoke device.
6. Policy and filtering category management.
7. Allowlist management with reasons and audit.
8. System health.
9. Audit log.

The dashboard must be private/restricted. Do not expose it or AdGuard's UI openly. All privileged actions require server-side authorisation and audit logging.

### F. Integrate launcher UX
Complete the five sections:
- Home
- All Apps
- Protection
- Quick Settings
- System Settings

Implement the screen details, D-pad/focus requirements, remote Back behaviour, safe areas and responsive 720p/1080p/4K layouts from the handoff.

Do not fake device settings or protection states. Use real Android APIs where permitted; otherwise open the relevant native settings screen and clearly explain limitations.

### G. Deployment and documentation
Provide:
- Reproducible Android build.
- Backend tests.
- Android tests.
- VPS install scripts/configuration.
- systemd units.
- Caddy/TLS configuration.
- Firewall rules for IPv4 and IPv6.
- AdGuard configuration guidance.
- SQLite migration and encrypted backup/restore procedure.
- Secrets/configuration examples with no real credentials.
- Threat model, API documentation and troubleshooting runbook.
- Deployment and device-enrolment instructions.

For the small VPS, measure resource consumption. If the services do not fit safely in 1 GB RAM, document the measured issue and recommend an appropriate upgrade; do not conceal it.

## Mandatory security and privacy rules
- No client private keys on the server.
- No public open DNS resolver.
- No public AdGuard admin API.
- No unauthenticated administration endpoints.
- No secrets in source control or logs.
- No shell injection or arbitrary remote shell capability.
- Rate-limit authentication and enrolment.
- Use short-lived single-use enrolment tokens.
- Per-device credentials must be revocable.
- Admin changes must be audited.
- Do not collect raw domain histories by default.
- Use least privilege for services and firewall rules.
- Clearly distinguish VPN tunnel health, DNS filtering health and backend health.

## Working method
1. Start by inspecting the repository and producing a concise gap analysis against the handoff.
2. Create a milestone checklist and identify any assumptions.
3. Work in small, reviewable milestones. Do not skip tests.
4. Do not mark work complete unless the code, tests and relevant build/deployment checks exist.
5. Keep a `CHANGELOG.md` and update architecture/API docs when decisions change.
6. At the end of each milestone, report:
   - files added/changed;
   - features implemented;
   - commands run and their actual results;
   - tests passed/failed/not run;
   - security decisions;
   - remaining work and blockers.
7. Do not claim a build, test, deployment or device test succeeded unless you actually ran it and observed success.
8. If you cannot access a physical Android TV or VPS, state that clearly and provide reproducible commands for the owner to run.

## Definition of done
The project is ready for a first family pilot only when a clean sideloaded TV can be enrolled from the admin interface, generates its own unique keypair, connects a DNS-only WireGuard tunnel, sends DNS to AdGuard Home, receives filtering, routes ordinary video traffic directly, reports truthful protection state, and can be revoked from the admin dashboard. The launcher must remain usable when the VPS is unavailable. All important flows must be tested and documented.

Begin with the repository inspection and Stage 1 build verification. Do not jump straight to the VPN implementation before establishing a reproducible Android build.


## Visual assets supplied — do not generate replacements

The updated Stage 1 source already contains a Nyota visual asset pack. Read `design-assets/ASSET_GUIDE.md` before changing the UI. Reuse the supplied wallpaper, Android TV banner, adaptive app icon, vector star, status icons, palette and optional animated-vector pulse. The launcher root is already wired to the wallpaper, and the manifest references the Nyota icon and TV banner.

Do not introduce a Lottie dependency or continuous animated wallpaper. Use `nyota_star_pulse.xml` only for a brief `CONNECTING`/loading state, explicitly start/stop it with the view lifecycle, and respect system animation duration settings. Use actual installed app icons for app tiles. Check the generated banner on real TV launchers because OEM cropping varies. Test all assets at 720p, 1080p and 4K.
