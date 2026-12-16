# Nyota Control Backend Design

**Date:** 2026-12-07
**Status:** Draft for user review
**Sub-project:** 2 of 6
**Hostname:** `nyota.tands.co.ke`
**Target:** FastAPI on a small VPS, additive alongside existing production server services

## 1. Context and scope

Nyota Control is the central management service for Nyota TV. It enrols TVs,
issues per-device credentials and WireGuard configuration, tracks heartbeats,
manages policies, reconciles WireGuard peers and audits administrative actions.

This spec covers sub-project 2: the **API, database, security model and
operations**. It does not deploy to the production server, run AdGuard, build the admin
HTML UI or implement the Android Protect client.

Program constraints from the approved roadmap:

- Server hostname: `nyota.tands.co.ke`.
- Existing services on the production server must not be stopped, reconfigured or
  replaced. Nyota resources are additive and isolated.
- Admin HTML (Jinja2/HTMX) is sub-project 3.
- AdGuard deployment and writes are sub-project 4.
- Android Protect, policy sync and real protection states are sub-project 5.
- Release signing is sub-project 6.

## 2. Goals

1. A production-conscious FastAPI service with typed models, clear layers and
   tests.
2. Secure admin authentication, server-side sessions, CSRF and roles.
3. Single-use, short-lived enrolment tokens stored as hashes.
4. Per-device identities, credentials, tunnel addresses and revocation.
5. Idempotent WireGuard peer reconciliation on a dedicated interface.
6. Policy metadata and versioning for later AdGuard sync.
7. Auditability, rate limiting, health/readiness and OpenAPI documentation.
8. Local development and tests without touching the production server.

## 3. Technology and layout

- Python 3.12, managed with `uv`.
- Runtime dependencies: FastAPI, Uvicorn, Pydantic v2, pydantic-settings,
  SQLAlchemy 2.x, Alembic, `pwdlib[argon2]`.
- Development dependencies: pytest, httpx/TestClient, temporary SQLite
  databases.
- One Uvicorn worker initially.
- Sync SQLAlchemy is deliberate: SQLite writes serialize, the service is
  small, and threadpool endpoints keep the code and tests simple.

```text
backend/
├── pyproject.toml
├── uv.lock
├── alembic.ini
├── alembic/
│   └── versions/
├── src/nyota_control/
│   ├── main.py                  app factory, middleware, lifespan
│   ├── config.py                environment-backed settings
│   ├── logging.py               structured JSON logging
│   ├── cli.py                   create-admin, seed-policies, reconcile
│   ├── db/
│   │   ├── base.py              SQLAlchemy base
│   │   ├── session.py           engine/session factory, SQLite pragmas
│   │   └── models.py            ORM entities
│   ├── schemas/                 Pydantic request/response models
│   ├── api/
│   │   ├── deps.py              DB, admin session, device auth, CSRF deps
│   │   ├── health.py
│   │   ├── enrolment.py
│   │   ├── device.py
│   │   └── admin/               auth, devices, tokens, policies, overview, audit
│   ├── services/
│   │   ├── auth.py
│   │   ├── enrolment.py
│   │   ├── devices.py
│   │   ├── policies.py
│   │   ├── audit.py
│   │   ├── rate_limit.py
│   │   └── overview.py
│   ├── peers/
│   │   ├── base.py              PeerManager protocol
│   │   ├── wg_cli.py            wg CLI implementation
│   │   └── fake.py              in-memory implementation
│   └── adguard/
│       ├── base.py              read-only AdGuardClient protocol
│       └── fake.py
├── tests/
│   ├── unit/
│   └── integration/
└── deploy/
    ├── nyota-control.service
    ├── nyota-control.env.example
    ├── Caddyfile.example
    └── README.md
```

## 4. Configuration

Settings come from environment variables (or a systemd `EnvironmentFile`):

| Variable | Default | Purpose |
|---|---|---|
| `NYOTA_ENV` | `development` | `development` or `production` |
| `NYOTA_DATABASE_URL` | `sqlite+pysqlite:///./nyota.db` | SQLite path |
| `NYOTA_PUBLIC_BASE_URL` | `https://nyota.tands.co.ke` | API base in docs/config |
| `NYOTA_TUNNEL_SUBNET` | `10.66.0.0/24` | Client address pool |
| `NYOTA_SERVER_TUNNEL_IP` | `10.66.0.1` | Resolver/server address |
| `NYOTA_WG_INTERFACE` | `wg-nyota` | Dedicated WireGuard interface |
| `NYOTA_WG_ENDPOINT` | `nyota.tands.co.ke:51821` | Client endpoint |
| `NYOTA_WG_SERVER_PUBLIC_KEY` | empty, required in production | Server public key |
| `NYOTA_DNS_ADDRESS` | `10.66.0.1` | DNS address advertised to Android |
| `NYOTA_SESSION_TTL_MINUTES` | `720` | Admin session lifetime |
| `NYOTA_COOKIE_SECURE` | `true` in production | Session cookie Secure flag |
| `NYOTA_ADGUARD_URL` | `http://127.0.0.1:3000` | Read-only AdGuard API base |
| `NYOTA_RATE_LIMIT_LOGIN` | `5/15m` | Login attempts per IP+username |
| `NYOTA_RATE_LIMIT_ENROL` | `10/15m` | Redemption attempts per IP |
| `NYOTA_RATE_LIMIT_HEARTBEAT` | `120/m` | Heartbeats per device |

Production requires `NYOTA_WG_SERVER_PUBLIC_KEY`; local tests use a fixture.
Secrets are supplied via the environment file with restrictive permissions and
are never committed.

## 5. Data model

All timestamps are UTC. IDs are UUID4 strings except integer audit/rate-limit
rows.

### AdminUser
`id`, `username` (unique, case-insensitive), `password_hash`, `role`
(`owner`/`admin`), `is_active`, `created_at`, `last_login_at`.

### AdminSession
`id`, `admin_user_id`, `token_hash` (unique SHA-256), `csrf_token` (per-session
plaintext token, restricted by DB file permissions), `created_at`, `expires_at`,
`last_seen_at`, `revoked_at`.

### EnrolmentToken
`id`, `token_hash` (unique SHA-256), `display_name`, `created_by_admin_id`,
`created_at`, `expires_at`, `redeemed_at`.

### Device
`id`, `display_name`, `device_public_key` (unique), `tunnel_address` (unique),
`status` (`active`/`peer_error`/`revoked`), `app_version`, `android_version`,
`policy_id`, `created_at`, `last_seen_at`, `revoked_at`.

### DeviceCredential
`id`, `device_id`, `credential_hash` (unique SHA-256), `created_at`,
`expires_at`, `revoked_at`, `last_used_at`.

### Policy
`id`, `name` (unique), `filtering_profile`, `enabled_categories` (JSON),
`config_version`, `is_default`, `updated_at`. A partial unique index enforces one
default policy.

### AuditEvent
`id`, `actor_admin_id` (nullable), `action`, `target_type`, `target_id`,
`metadata` (JSON, redacted), `created_at`.

### DeviceHeartbeat
`id`, `device_id`, `app_version`, `android_version`, `vpn_state`, `dns_state`,
`observed_at`. The default retention is 90 days with a purge command; no domain
histories are stored.

### RateLimit
`id`, `bucket`, `key_hash`, `window_start`, `count`. `key_hash` is SHA-256 of
the bucket key (IP and/or username/device id); raw IPs are not stored.

## 6. API surface

All business endpoints are under `/api/v1`. OpenAPI is generated at `/docs` and
`/openapi.json`.

### Enrolment
`POST /api/v1/enrolment/redeem` (unauthenticated, rate-limited)

Request:

```json
{
  "token": "one-time-token",
  "display_name": "Living Room",
  "device_public_key": "base64-32-byte-wireguard-key",
  "app_version": "0.1.0",
  "android_version": "9"
}
```

Response 201:

```json
{
  "device_id": "uuid",
  "api_token": "one-time-device-credential",
  "config": {
    "server_public_key": "...",
    "endpoint": "nyota.tands.co.ke:51821",
    "address": "10.66.0.2/32",
    "dns": "10.66.0.1",
    "allowed_ips": "10.66.0.1/32",
    "persistent_keepalive": 25,
    "config_version": 1,
    "policy": "aggressive"
  }
}
```

Errors: invalid, expired and already-redeemed tokens all return the same generic
400 response so tokens cannot be probed; duplicate public key → 409; address
exhaustion → 503; invalid key → 422; rate limited → 429. The token is consumed
only when the transaction commits. Peer creation is attempted inside the
transaction; if peer creation fails, the DB transaction rolls back and
reconciliation removes any orphan peer.

This single-step flow replaces the handoff’s suggested
`/enrolment/redeem` + `/devices/register` pair. The OpenAPI contract is the
source of truth for the Android client.

### Device client (Bearer credential)
- `GET /api/v1/device/config` — current config/policy version and tunnel fields.
- `POST /api/v1/device/heartbeat` — app/Android versions, VPN/DNS state.
- `GET /api/v1/device/status` — minimal device status and last config version.

Revoked credentials return 401 with a generic message.

### Admin auth (session + CSRF)
- `POST /api/v1/admin/auth/login` — JSON username/password; sets the session
  cookie; returns `{ "csrf_token": "...", "user": {...} }`.
- `POST /api/v1/admin/auth/logout` — requires session + CSRF; revokes session.
- `GET /api/v1/admin/me` — current user and the session CSRF token, so a
  reloaded admin page can continue issuing state-changing requests.

### Admin devices
- `GET /api/v1/admin/devices?limit=&offset=`
- `GET /api/v1/admin/devices/{device_id}`
- `PATCH /api/v1/admin/devices/{device_id}` — rename only.
- `POST /api/v1/admin/devices/{device_id}/revoke`
- `POST /api/v1/admin/devices/{device_id}/rotate-key` — new public key.

### Admin enrolment tokens
- `POST /api/v1/admin/enrolment-tokens` — returns plaintext token once.
- `GET /api/v1/admin/enrolment-tokens?limit=&offset=`

### Policies
- `GET /api/v1/admin/policies`
- `PUT /api/v1/admin/policies/{policy_id}` — categories/profile/default;
  increments `config_version`.

### Operations
- `GET /api/v1/admin/overview` — device counts, recent heartbeats, WireGuard
  peer count/health, AdGuard health/aggregate stats, policy summary.
- `GET /api/v1/admin/audit?limit=&offset=`
- `POST /api/v1/admin/reconcile` — trigger peer reconciliation.
- `GET /health/live` — 200 while the process is alive.
- `GET /health/ready` — 200 when the DB and migrations are usable; includes
  `wireguard` and `adguard` checks in the body. Returns 503 if the DB or
  migration state is unhealthy.

## 7. Authentication and security

### Admin
- Argon2id password hashes via `pwdlib`.
- Login compares against a dummy hash for unknown users to reduce timing
  differences and returns a generic invalid-credentials message.
- 32-byte random session token; only its SHA-256 hash is stored.
- Cookie `nyota_session`: `HttpOnly`, `SameSite=Strict`, `Secure` when enabled,
  `Path=/`.
- CSRF token: 32 random bytes, stored in the session and returned at login and
  by `GET /api/v1/admin/me`; required in `X-CSRF-Token` for every state-changing
  admin request.
- Session rotation on login; logout revokes; expired/revoked sessions rejected.
- Roles: `owner` and `admin`. Both can manage devices, tokens and policies;
  only `owner` may create additional admin users (CLI only in this sub-project).
- Login rate limit: 5 attempts per 15 minutes per IP+username hash.

### Device
- 32-byte random credential; SHA-256 hash stored; returned once at enrolment.
- `Authorization: Bearer <token>`; lookup by hash, active credential, active
  device, not revoked.
- `last_used_at` updated on use.
- Revocation removes the peer, revokes all credentials for the device and
  prevents config/heartbeat access.
- Heartbeat rate limit: 120/minute per device.

### General
- No CORS unless explicitly configured (default off).
- Trusted host middleware for `nyota.tands.co.ke` and configured dev hosts.
- Proxy headers enabled when behind Caddy.
- Request size limit: 64 KB for JSON bodies.
- Security headers on API responses: `X-Content-Type-Options: nosniff`,
  `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`.
- Structured JSON logs with request IDs; passwords, tokens, credential hashes,
  private keys and AdGuard credentials are never logged.
- Audit events for login success/failure, logout, token creation/redemption,
  device create/rename/revoke/key rotation, policy update, reconciliation and
  admin CLI actions.
- Errors do not reveal whether a username, token or device exists.

## 8. Enrolment and address allocation

1. Admin creates a token with a display name and 15-minute expiry.
2. TV generates its WireGuard keypair locally and calls redeem with the public
   key and metadata.
3. The service validates the token hash, expiry, unredeemed state and public
   key (base64, exactly 32 bytes).
4. It allocates the lowest free host address in the configured subnet from
   `.2` through the last usable host, excluding the server address and existing
   assignments.
5. It creates the device, credential, peer and audit event in one transaction.
6. On success it returns the one-time credential and client config; the token
   is marked redeemed.
7. Replay, duplicate key, address exhaustion and peer failure are rejected
   safely.

Allocation uses a unique constraint and retries on race; SQLite serializes
writes, so exhaustion is deterministic.

## 9. WireGuard peer management

```python
from typing import Protocol


class PeerManager(Protocol):
    def add_peer(self, public_key: str, allowed_ip: str) -> None: ...
    def remove_peer(self, public_key: str) -> None: ...
    def list_peers(self) -> set[str]: ...
    def reconcile(self, desired: dict[str, str]) -> None: ...
```

Production `WgCliPeerManager`:

- Interface name validated against `^[a-zA-Z0-9_=+.-]{1,15}$`; default
  `wg-nyota`.
- Public key validated as base64 32 bytes.
- Commands use `subprocess.run([...], timeout=…)` with argument arrays; no
  shell, no interpolation of user input.
- Add: `wg set <iface> peer <pub> allowed-ips <ip>/32`.
- Remove: `wg set <iface> peer <pub> remove`.
- List: `wg show <iface> dump` parsed for peer keys.
- Reconcile: add desired peers missing live; remove live peers not desired;
  never touches another interface.
- If `wg` is unavailable or permission-denied, health reports degraded; the API
  remains usable and reconciliation can be retried.

`FakePeerManager` is used in all tests. Reconciliation runs at startup, through
the CLI and via the admin endpoint; a systemd timer is added in deployment.

The server private key lives in `<wireguard-config>` (operator-owned)
and is never read into the database or returned by the API.

## 10. AdGuard integration

A read-only `AdGuardClient` protocol exposes:

- `health()`
- `statistics()` — aggregate query/blocked counts, block rate.
- `filteringStatus()` — enabled categories/list metadata, read-only.

A fake implementation is used in tests. The live HTTP client, authentication
and AdGuard deployment arrive in sub-project 4. `/overview` reports AdGuard as
unavailable/degraded rather than claiming filtering is active.

## 11. Policies

Seed two policies:

- `standard` — advertising, tracking, analytics.
- `aggressive` — advertising, tracking, analytics, telemetry, malware, phishing;
  default.

Updating a policy increments `config_version`, marks the default atomically and
audits the change. Device config responses include the policy name/version.
AdGuard writes are deferred to sub-project 4.

## 12. Rate limiting

SQLite-backed fixed windows: bucket, key hash, window start, count. A request
over the limit returns 429 with `Retry-After`. Limits are configurable. The
implementation uses a single transaction per check and is safe for one Uvicorn
worker; multi-worker deployment is out of scope until the VPS measurement.

## 13. Observability and health

- JSON logs with request id, method, path, status, duration and actor/device id
  where safe.
- `/health/live`: process alive.
- `/health/ready`: DB query + Alembic version check; body includes
  `database`, `wireguard`, `adguard` statuses. 503 only for database/migration
  failure.
- `/api/v1/admin/overview`: device totals, recently seen count, revoked count,
  peer count/health, AdGuard health and aggregate stats, default policy.
- No detailed per-domain history stored in Nyota’s database.

## 14. Deployment artifacts (not deployed in this sub-project)

- `deploy/nyota-control.service`: dedicated `nyota-control` user, working
  directory, `EnvironmentFile=<config-dir>/nyota.env`, Uvicorn bound to
  `127.0.0.1:8000`, restart policy.
- `deploy/nyota-control.env.example`: no real secrets.
- `deploy/Caddyfile.example`: additive site block for `nyota.tands.co.ke`,
  reverse proxy to `127.0.0.1:8000`, TLS via Caddy.
- `deploy/README.md`: inspect the production server first; never stop/replace existing
  services; choose an unused WireGuard interface/port; back up before changes;
  document rollback.

Deployment to the production server is in sub-project 4 after the backend and admin UI
are ready.

## 15. Testing

### Unit
- Argon2 hashing and password verification.
- Token/session/CSRF generation, hashing and expiry.
- Public-key validation and address allocation (including exhaustion).
- Rate-limit window logic.
- Policy version increments and default-policy invariant.
- `wg` command argument construction with a fake runner.

### Integration (temporary SQLite + migrations)
- Admin login/logout/me; session cookie attributes; CSRF rejection.
- Role enforcement and generic login errors.
- Enrolment token create/redeem/replay/expiry/rate limit.
- Device registration, config, heartbeat, credential auth and revocation.
- Duplicate public key and address exhaustion.
- Policy update and config-version propagation.
- Audit event creation and redaction.
- Overview and health/readiness with fake AdGuard/peer managers.
- Migration from empty database to head; second migration run is a no-op.

### Manual/local
- Run Uvicorn against a temp SQLite DB.
- OpenAPI renders and matches the documented contract.
- No real WireGuard or AdGuard is required for tests.

## 16. Acceptance criteria

Sub-project 2 is complete when:

1. A fresh temporary database migrates to head and the service starts.
2. An admin can log in, receive a session/CSRF token, access admin endpoints and
   log out.
3. An admin can create a one-time token; a device redeem call creates a unique
   device, credential and fake peer and returns a config without private keys.
4. Replay, expiry, duplicate key and exhaustion are rejected.
5. Heartbeat and config endpoints work with the device credential and fail
   after revocation.
6. Peer reconciliation adds missing peers and removes revoked/unknown peers on
   the dedicated interface.
7. Policy updates increment config version and are audited.
8. Login/enrolment/heartbeat rate limits return 429.
9. `/health/live` and `/health/ready` behave as specified.
10. Unit and integration tests pass locally; OpenAPI is complete.
11. No admin HTML, AdGuard deployment, server changes or release signing are
    included.

## 17. Risks and assumptions

- the production server is not inspected during this sub-project; defaults are
  configurable and deployment is deferred.
- The existing server may already use `wg0` or UDP 51820; Nyota uses a dedicated
  interface and port, and will be adjusted after read-only inspection.
- SQLite is sufficient for the initial single-worker deployment; multi-worker
  or Postgres is out of scope.
- `wg` must be installed and the service user must have narrowly scoped
  permission to manage the dedicated interface at deployment time.
- AdGuard is represented by an interface only; no filtering claims are made
  until sub-project 4.
