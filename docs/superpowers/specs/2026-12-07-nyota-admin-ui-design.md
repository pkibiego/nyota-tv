# Nyota Admin UI Design

**Date:** 2026-12-07
**Status:** Draft for user review
**Sub-project:** 3 of 6
**Hostname:** `https://nyota.tands.co.ke/admin`
**Distribution constraint:** sideloaded Android APK only; no Google Play

## 1. Context and scope

Nyota Admin is the private family web interface for Nyota Control. It reuses the
backend sessions and CSRF model and adds the admin-facing features that were
previously deferred: TOTP MFA, admin-user management, allowlist management,
system health and an owner-only opt-in query view.

This spec covers sub-project 3. Live AdGuard writes, live query data, VPS
deployment and release signing remain in sub-projects 4 and 6, but the
interfaces and UI seams are defined here.

Program constraints:

- Existing production server services must not be interrupted; no deployment occurs
  in this sub-project.
- Server hostname: `nyota.tands.co.ke`.
- Android distribution is sideload-only. Do not add Google Play listings, Play
  App Signing, AAB publishing or Play Console workflows.
- Query histories are disabled by default and, when enabled, are owner-only,
  read live from AdGuard, capped at 24 hours and never stored in Nyota's
  database.

## 2. Goals

1. A private, usable admin UI for the family owner and admins.
2. TOTP MFA on the admin login, with recovery codes and replay protection.
3. Owner-controlled admin-user management without lockout risk.
4. Audited allowlist management and a real system-health view.
5. An owner-only, opt-in 24-hour query view with no Nyota persistence.
6. Server-rendered pages that work without JavaScript and improve with HTMX.
7. Tests for every privileged action and UI route.

## 3. Architecture

Jinja2 templates + a vendored HTMX asset. Ordinary form POST + redirect is the
baseline; HTMX enhances selected actions with partial responses. No frontend
build pipeline and no CDN assets.

```text
backend/src/nyota_control/
├── admin/
│   ├── routes.py                 page routes and form actions
│   ├── auth.py                   page login, MFA, password change, CSRF form dep
│   ├── views.py                  view-model builders
│   ├── csrf.py                   form CSRF dependency
│   └── owner.py                  owner-only page dependency
├── api/admin/
│   ├── allowlist.py              allowlist JSON API
│   ├── system.py                 read-only system status API
│   ├── users.py                  admin-user management API
│   ├── mfa.py                    TOTP enrollment/verification API
│   └── query_log.py              owner-only query-log API
├── services/
│   ├── allowlist.py
│   ├── system_status.py
│   ├── admin_users.py
│   ├── mfa.py
│   └── query_log.py
├── templates/admin/
│   ├── base.html
│   ├── login.html
│   ├── login_mfa.html
│   ├── password_change.html
│   ├── security.html
│   ├── overview.html
│   ├── devices.html
│   ├── device_detail.html
│   ├── tokens.html
│   ├── policies.html
│   ├── allowlist.html
│   ├── system.html
│   ├── audit.html
│   ├── query_log.html
│   ├── users.html
│   └── partials/
│       ├── device_rows.html
│       ├── allowlist_rows.html
│       ├── token_result.html
│       └── system_metrics.html
└── static/admin/
    ├── admin.css
    └── htmx.min.js               vendored and pinned
```

New Python dependencies: `jinja2`, `python-multipart`, `pyotp`,
`cryptography`, `segno`. HTMX is a vendored static asset with its license.

### 3.1 AdGuard interface

The existing read-only interface is extended with write/query methods:

```python
from typing import Protocol


class AdGuardUnavailable(Exception):
    pass


class AdGuardClient(Protocol):
    def health(self) -> bool: ...
    def statistics(self) -> dict: ...
    def filtering_status(self) -> dict: ...
    def apply_allowlist(self, domains: list[str]) -> None: ...
    def recent_queries(self, since_epoch: int, limit: int) -> list[dict]: ...
    def clear_query_log(self) -> None: ...
```

`FakeAdGuardClient` implements the methods for tests. The live HTTP client
arrives in sub-project 4; until then, write/query calls raise
`AdGuardUnavailable`, which the UI reports honestly.

HTMX is configured with `allowEval=false` and no inline scripts so the CSP can
remain `default-src 'self'`.

## 4. Authentication, MFA and sessions

### Login flow
1. `GET /admin/login` renders username/password.
2. Password check calls the existing `authenticate` service.
3. If MFA is disabled, create the normal session cookie and redirect.
4. If MFA is enabled, create a short-lived `MfaChallenge` (5 minutes, max 5
   attempts) and render the TOTP form with the challenge token.
5. `POST /admin/login/mfa` verifies TOTP or a one-time recovery code, consumes
   the challenge, creates the real session, and redirects.

API clients use the same contract:

- `POST /api/v1/admin/auth/login` returns `mfa_required: true` and a
  `challenge_token` when MFA is enabled.
- `POST /api/v1/admin/auth/mfa/verify` accepts the challenge token and code.

### TOTP
- `AdminUser` gains `mfa_enabled`, `totp_secret_encrypted`,
  `totp_pending_secret_encrypted`, `last_totp_step`, and
  `must_change_password`.
- Secrets are encrypted with Fernet using
  `NYOTA_MFA_ENCRYPTION_KEY` (base64 32-byte key, required in production).
- TOTP uses a ±1 step/30-second window. The stored `last_totp_step` rejects
  replay of a previously accepted code.
- Enrollment: generate a pending secret, show the `otpauth://` URI and a QR
  rendered locally as inline SVG with `segno`, then require a valid code to
  enable. Recovery codes are generated at confirmation and shown once.
- Recovery codes: 10 codes, stored as SHA-256 hashes, single-use.
- Disable MFA requires the current password and a valid TOTP code (or recovery
  code); the owner can reset another admin's MFA.
- `MfaChallenge`: `id`, `admin_user_id`, `token_hash`, `created_at`,
  `expires_at`, `attempts`, `consumed_at`.

### Password policy
- New and reset passwords are server-generated, shown once and at least 16
  characters.
- `must_change_password` forces the change page after login.
- Changing a password revokes all other sessions and rotates the current one.
- Owner password reset also revokes sessions and requires a change at next
  login.

### Page auth and CSRF
- `require_admin_page` redirects anonymous users to
  `/admin/login?next=<safe-path>`.
- `next` must start with `/admin`; external or absolute URLs are ignored.
- Every state-changing form includes a hidden `csrf_token`; a form dependency
  compares it to the session. HTMX forms include the same field.
- Admin pages send `Cache-Control: no-store`, CSP `default-src 'self'`,
  `frame-ancestors 'none'`, and the existing security headers.

## 5. Admin-user management

Owner-only API and pages:

- `GET /api/v1/admin/users`
- `POST /api/v1/admin/users` — username, role (`owner`/`admin`); server
  generates a temporary password and returns it once.
- `PATCH /api/v1/admin/users/{id}` — rename, role, active state.
- `POST /api/v1/admin/users/{id}/reset-password` — temporary password once.
- `POST /api/v1/admin/users/{id}/reset-mfa` — clears TOTP and recovery codes.

Guards, enforced in the service layer:

- An owner cannot deactivate themselves.
- The last active owner cannot be demoted or deactivated.
- Usernames are unique and case-insensitive.
- Every change is audited without passwords, secrets or hashes.
- Only `owner` can access these routes/pages; `admin` cannot.

## 6. Allowlist

`AllowlistEntry`: `id`, `domain` (normalized FQDN, unique), `reason`,
`created_by_admin_id`, `created_at`, `sync_state`
(`pending`/`applied`/`error`).

- Normalize: trim, lowercase, strip one trailing dot; accept exact FQDNs only
  (no wildcards, schemes or paths); validate labels with IDNA encoding.
- Reason is required, 5–500 characters.
- Duplicate domains return 409.
- API: `GET/POST /api/v1/admin/allowlist`,
  `DELETE /api/v1/admin/allowlist/{id}`,
  `POST /api/v1/admin/allowlist/apply`.
- `apply` calls the `AdGuardClient` write interface. When no live AdGuard is
  configured, it returns 503 and leaves entries `pending`; no fake success.
- Audit create/delete/apply with domain and reason (no secrets).
- UI shows pending/applied/error honestly. Live application is wired in
  sub-project 4.

## 7. System health

`GET /api/v1/admin/system` returns real local data:

- API: version, process uptime.
- Database: reachable, file size (SQLite) or `unknown` for non-SQLite.
- WireGuard: interface name, peer count, healthy/degraded.
- AdGuard: healthy/degraded, aggregate query/block counts when available.
- Host: memory total/available from `/proc/meminfo`, disk total/free from
  `shutil.disk_usage("/")`, 1-minute load average, CPU count.
- Backup and upstream DNS: `not_configured`/`unknown` until sub-project 4
  reports them. Never fabricate values.

No `psutil` dependency. The metrics service is a pure-ish module testable with
injected paths/values.

`AdminDeviceDetail` gains `peer_present: bool` computed from the peer manager.
Last handshake is shown as “not available” until the live WireGuard runtime
reports it.

## 8. Owner-only query view

`QueryLogSettings`: singleton row (`id=1`), `enabled`, `retention_hours` fixed
at 24, `enabled_by_admin_id`, `enabled_at`, `updated_at`.

- `GET/POST /api/v1/admin/query-log/settings` — owner-only; enable/disable.
- `GET /api/v1/admin/query-log` — owner-only; 409 when disabled; reads live
  from `AdGuardClient.recent_queries(since=now-24h, limit=200)`; never writes
  query rows to Nyota's database.
- `DELETE /api/v1/admin/query-log` — clears the AdGuard query log; audited.
- The UI page explains that only the last 24 hours are shown, access is
  owner-only, and no history is retained by Nyota.
- Enable, disable, clear and each data view are audited. Live data arrives in
  sub-project 4; the fake client is used in tests.

## 9. UI routes and screens

Page routes under `/admin`:

| Route | Screen |
|---|---|
| `GET/POST /admin/login` | Password login |
| `GET/POST /admin/login/mfa` | TOTP/recovery challenge |
| `POST /admin/logout` | Sign out |
| `GET/POST /admin/password` | Forced/voluntary password change |
| `GET /admin` | Overview |
| `GET /admin/devices` | Device list |
| `GET /admin/devices/{id}` | Device detail and actions |
| `GET/POST /admin/tokens` | Create token + token list |
| `GET/POST /admin/policies` | Policy/category management |
| `GET/POST /admin/allowlist` | Allowlist table + add/delete/apply |
| `GET /admin/system` | System health |
| `GET /admin/audit` | Audit log |
| `GET/POST /admin/security` | MFA enrollment/disable/recovery |
| `GET /admin/users` | Owner-only admin users |
| `GET /admin/query-log` | Owner-only opt-in query view |

HTMX partial responses are returned when `HX-Request: true`; otherwise the
route redirects or renders the full page.

## 10. Visual design

Dark Nyota admin:

- Background `#101319`; surfaces `#191F29`/`#222B38`; gold `#F5C65B` accent.
- System font stack; no external fonts.
- 240 px left sidebar (Overview, Devices, Tokens, Policies, Allowlist, System,
  Audit, Users, Query Log as permitted); top bar shows the signed-in user and
  logout.
- Cards, status pills and tables; tables scroll horizontally at narrow widths.
- Below 900 px the sidebar becomes a horizontal top navigation.
- Destructive actions use a confirmation step and explain consequences.
- Status colours always have text labels, not colour alone.

## 11. Testing

### Unit
- TOTP secret encryption, verification window, replay rejection and recovery
  codes.
- Domain normalization, IDNA/label validation, duplicate detection.
- Last-owner and self-deactivation guards.
- System metrics mapping and `not_configured` states.
- Query-log settings singleton behaviour.

### Integration
- Password-only login, MFA-required login, TOTP success/failure, recovery-code
  use, challenge expiry/attempt limits.
- MFA enrollment/confirm/disable and owner reset.
- Password change gate and session revocation.
- Admin-user create/rename/deactivate/reset with owner-only enforcement and
  last-owner guard.
- Allowlist create/duplicate/delete/apply-unavailable/audit.
- Query-log disable-by-default, owner-only, 409 disabled, clear audit.
- System endpoint shape and peer presence.
- UI anonymous redirects, `next` safety, CSRF rejection, all screens, one-time
  token reveal, device actions, policy form, allowlist form, HTMX partial vs
  full response, logout.
- Migration from empty database.

### Manual
- Run locally, enroll TOTP with an authenticator app, log in with password +
  code, exercise every page, and verify no external network assets.

## 12. Acceptance criteria

Sub-project 3 is complete when:

1. Admin login supports TOTP MFA and recovery codes; challenges expire and
   cannot be replayed.
2. Owner/admin management works with last-owner and self-deactivation guards.
3. Admins can create users, reset passwords/MFA and change their own password.
4. Every specified admin page renders and enforces session/CSRF/role checks.
5. Allowlist entries can be added/deleted and are audited; applying without a
   live AdGuard fails safely and leaves entries pending.
6. System health shows real local metrics and honest unavailable values.
7. Query view is disabled by default, owner-only, 24-hour-capped and never
   persists query rows in Nyota.
8. HTMX actions work and fall back to normal form posts.
9. `uv run pytest` passes.
10. No Google Play, VPS deployment or live AdGuard writes are introduced.

## 13. Out of scope for this sub-project

- Live AdGuard writes and live query data (interfaces/fakes only; sub-project 4).
- VPS deployment and the production server changes (sub-project 4).
- Passkeys/WebAuthn (future enhancement).
- Raw-history retention beyond 24 hours.
- Release signing and Play publication (release signing belongs to sub-project
  6; Google Play is prohibited entirely).
