# Nyota Protect Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Enrol a TV through a short pairing code, run a DNS-only WireGuard tunnel with on-device Keystore-backed keys, and show truthful protection states in the launcher.

**Architecture:** The FastAPI backend gains a short-lived `device_pairings` table and endpoints; admin approval issues a one-time enrolment token which the TV redeems through the existing enrolment path. The Android app uses the official `com.wireguard.android:tunnel` library, a foreground service owning a stable `GoBackend`, encrypted config storage, and a state snapshot shared by the Protection screen and status bar.

**Tech Stack:** Python 3.12, FastAPI, SQLAlchemy 2.x, Alembic, pytest; Kotlin 2.0.21, AGP 8.7.3, minSdk 28/targetSdk 35, WireGuard Android tunnel `1.0.20260102`, Java 17, core library desugaring.

## Global Constraints

- Sideloaded APK only; no Google Play, AAB publishing, Play App Signing or Play Console workflows.
- Server hostname is `https://nyota.tands.co.ke`; admin remains Tailscale-only.
- Do not stop, reconfigure or replace existing `production server` services.
- DNS-only tunnel: `allowed_ips` must be exactly one IPv4 `/32` equal to the DNS resolver host. Never apply `0.0.0.0/0` or an IPv6 default route.
- Private WireGuard keys are generated on-device and never sent to the backend or written to logs.
- API tokens, poll tokens and private keys must never appear in logcat, notifications, crash output, test output or diagnostics.
- Use the existing admin session and CSRF protections for every admin action.
- Keep the launcher usable when the backend or tunnel is unavailable.
- Do not claim `CONNECTED` from a service-start event; require a fresh WireGuard handshake.
- Backend tests run from `backend/` with `uv run pytest`.
- Android unit tests run with `./gradlew testDebugUnitTest`; instrumentation with `./gradlew connectedDebugAndroidTest`.

## File Structure

```text
backend/
├── alembic/versions/<new>_device_pairings.py
├── src/nyota_control/
│   ├── api/enrolment.py                 add pairing routes
│   ├── api/admin/pairings.py            admin list/approve/deny
│   ├── api/admin/__init__.py            export pairings router
│   ├── schemas/pairing.py               request/status/admin schemas
│   ├── services/pairing.py              code/status/approval logic
│   ├── db/models.py                     DevicePairing
│   ├── main.py                          include admin pairings router
│   ├── config.py                        pairing rate settings
│   ├── admin/routes.py                  pending UI + form actions
│   ├── templates/admin/devices.html     pending section
│   └── templates/admin/partials/pairing_rows.html
└── tests/
    ├── unit/test_pairing.py
    └── integration/test_pairing_api.py

app/src/main/java/com/nyota/tv/
├── NyotaApplication.kt
├── MainActivity.kt                      protection observer + actions
├── protection/
│   ├── model/ProtectionState.kt         add REVOKED
│   ├── model/ProtectionSnapshot.kt      diagnostics fields
│   ├── model/TunnelConfig.kt
│   ├── model/PairingSnapshot.kt
│   ├── config/SecureConfigStore.kt
│   ├── config/DeviceIdentityStore.kt
│   ├── api/NyotaControlClient.kt
│   ├── api/ApiModels.kt
│   ├── pairing/PairingCoordinator.kt
│   ├── vpn/ProtectionManager.kt
│   ├── vpn/NyotaTunnel.kt
│   ├── vpn/ProtectionService.kt
│   ├── vpn/BootReceiver.kt
│   ├── vpn/DnsProbe.kt
│   └── diagnostics/ProtectionDiagnostics.kt
└── ui/screens/ProtectionScreenView.kt   real states and actions
```

---

### Task 1: Add the `DevicePairing` model and migration

**Files:**
- Modify: `backend/src/nyota_control/db/models.py`
- Create: `backend/alembic/versions/<generated>_device_pairings.py`
- Modify: `backend/tests/integration/test_migrations.py`
- Test: `backend/tests/unit/test_pairing.py`

**Interfaces:**
- Produces: `DevicePairing` ORM class with fields `id`, `code`, `poll_token_hash`, `display_name`, `device_public_key`, `app_version`, `android_version`, `created_at`, `expires_at`, `approved_at`, `approved_by_admin_id`, `denied_at`, `delivered_at`.
- Produces: table `device_pairings` at Alembic head.

- [ ] **Step 1: Write the failing migration assertion**

Add `"device_pairings"` to the expected table set in `backend/tests/integration/test_migrations.py`.

- [ ] **Step 2: Run the migration test to verify it fails**

Run: `cd backend && uv run pytest tests/integration/test_migrations.py -v`
Expected: FAIL because `device_pairings` is absent.

- [ ] **Step 3: Add the model**

Append to `backend/src/nyota_control/db/models.py` after `EnrolmentToken`:

```python
class DevicePairing(Base):
    __tablename__ = "device_pairings"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    code: Mapped[str] = mapped_column(String(9), unique=True, index=True)
    poll_token_hash: Mapped[str] = mapped_column(String(64), index=True)
    display_name: Mapped[str] = mapped_column(String(64))
    device_public_key: Mapped[str] = mapped_column(String(128))
    app_version: Mapped[str | None] = mapped_column(String(32), nullable=True)
    android_version: Mapped[str | None] = mapped_column(String(32), nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    expires_at: Mapped[datetime] = mapped_column(DateTime, index=True)
    approved_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    approved_by_admin_id: Mapped[str | None] = mapped_column(
        ForeignKey("admin_users.id"), nullable=True
    )
    denied_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    delivered_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
```

- [ ] **Step 4: Generate and inspect the migration**

Run:
```bash
cd backend
uv run alembic revision --autogenerate -m "device pairings"
```
Confirm the new revision only creates `device_pairings` and its indexes. Set `down_revision` to `9d7ef9d9e3a0` if autogenerate does not.

- [ ] **Step 5: Run migration tests**

Run: `cd backend && uv run pytest tests/integration/test_migrations.py -v`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add backend/src/nyota_control/db/models.py backend/alembic/versions backend/tests/integration/test_migrations.py
git commit -m "feat: add device pairing model and migration"
```

---

### Task 2: Pairing service and schemas

**Files:**
- Create: `backend/src/nyota_control/schemas/pairing.py`
- Create: `backend/src/nyota_control/services/pairing.py`
- Test: `backend/tests/unit/test_pairing.py`

**Interfaces:**
- Produces: `PairingRequest`, `PairingCreated`, `PairingStatus`, `AdminPairingSummary` Pydantic models.
- Produces: `create_pairing(session, payload) -> tuple[DevicePairing, str]`
- Produces: `pairing_status(session, code, poll_token, now=None) -> tuple[DevicePairing, str | None]`
- Produces: `approve_pairing(session, pairing_id, admin_id, display_name=None) -> DevicePairing`
- Produces: `deny_pairing(session, pairing_id, admin_id) -> DevicePairing`
- Consumes: `DevicePairing`, `new_token`, `hash_token`, `new_id`, `utcnow`.

- [ ] **Step 1: Write failing service tests**

Create `backend/tests/unit/test_pairing.py` with tests for code format, hash-only storage, approval, denial, duplicate key, expiry, and one-time delivery. Use an in-memory SQLite session:

```python
from datetime import timedelta

from sqlalchemy import create_engine
from sqlalchemy.orm import Session

from nyota_control.db.base import Base, utcnow
from nyota_control.db.models import AdminUser, Device
from nyota_control.schemas.pairing import PairingRequest
from nyota_control.security import hash_password, hash_token
from nyota_control.services.pairing import (
    PairingError,
    approve_pairing,
    create_pairing,
    deny_pairing,
    pairing_status,
)

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


def _session():
    engine = create_engine("sqlite+pysqlite:///:memory:")
    Base.metadata.create_all(engine)
    return Session(engine)


def _admin(session):
    admin = AdminUser(username="owner", password_hash=hash_password("x"), role="owner")
    session.add(admin)
    session.commit()
    return admin


def _request():
    return PairingRequest(
        display_name="Living Room",
        device_public_key=KEY,
        app_version="0.2.0",
        android_version="9",
    )


def test_create_pairing_returns_code_and_stores_only_hash():
    session = _session()
    pairing, poll_token = create_pairing(session, _request())
    assert len(pairing.code) == 9
    assert pairing.code[4] == "-"
    assert pairing.poll_token_hash == hash_token(poll_token)
    assert poll_token not in pairing.poll_token_hash


def test_approval_then_first_poll_returns_token_once():
    session = _session()
    admin = _admin(session)
    pairing, poll_token = create_pairing(session, _request())
    approve_pairing(session, pairing.id, admin.id)
    assert pairing_status(session, pairing.code, poll_token)[0] == "approved"
    assert pairing_status(session, pairing.code, poll_token)[1] is not None
    assert pairing_status(session, pairing.code, poll_token)[0] == "delivered"


def test_wrong_poll_token_is_not_found():
    session = _session()
    pairing, _ = create_pairing(session, _request())
    try:
        pairing_status(session, pairing.code, "wrong")
    except PairingError as error:
        assert error.status_code == 404
    else:
        raise AssertionError("expected PairingError")


def test_approve_rejects_duplicate_public_key():
    session = _session()
    admin = _admin(session)
    session.add(Device(display_name="Old", device_public_key=KEY, tunnel_address="10.66.0.9"))
    session.commit()
    pairing, _ = create_pairing(session, _request())
    try:
        approve_pairing(session, pairing.id, admin.id)
    except PairingError as error:
        assert error.status_code == 409
    else:
        raise AssertionError("expected PairingError")


def test_expired_pairing_is_expired_and_denied_is_terminal():
    session = _session()
    admin = _admin(session)
    pairing, poll_token = create_pairing(session, _request())
    pairing.expires_at = utcnow() - timedelta(seconds=1)
    session.commit()
    assert pairing_status(session, pairing.code, poll_token)[0] == "expired"
    pairing2, poll_token2 = create_pairing(session, _request())
    deny_pairing(session, pairing2.id, admin.id)
    assert pairing_status(session, pairing2.code, poll_token2)[0] == "denied"
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd backend && uv run pytest tests/unit/test_pairing.py -v`
Expected: FAIL with import errors.

- [ ] **Step 3: Add schemas**

Create `backend/src/nyota_control/schemas/pairing.py`:

```python
from datetime import datetime

from pydantic import BaseModel, Field, field_validator

from nyota_control.security import validate_wireguard_key


class PairingRequest(BaseModel):
    display_name: str = Field(min_length=1, max_length=64)
    device_public_key: str = Field(min_length=40, max_length=128)
    app_version: str | None = Field(default=None, max_length=32)
    android_version: str | None = Field(default=None, max_length=32)

    @field_validator("device_public_key")
    @classmethod
    def validate_key(cls, value: str) -> str:
        return validate_wireguard_key(value)


class PairingCreated(BaseModel):
    code: str
    poll_token: str
    expires_at: datetime


class PairingStatus(BaseModel):
    status: str
    expires_at: datetime | None = None
    enrolment_token: str | None = None


class AdminPairingSummary(BaseModel):
    id: str
    code: str
    display_name: str
    app_version: str | None
    android_version: str | None
    created_at: datetime
    expires_at: datetime
    status: str
```

- [ ] **Step 4: Implement the service**

Create `backend/src/nyota_control/services/pairing.py`:

```python
import secrets
from datetime import timedelta

from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from nyota_control.db.base import new_id, utcnow
from nyota_control.db.models import Device, DevicePairing
from nyota_control.schemas.pairing import PairingRequest
from nyota_control.security import hash_token, new_token
from nyota_control.services.audit import record_audit
from nyota_control.services.enrolment import create_enrolment_token

ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
PAIRING_TTL = timedelta(minutes=10)
PRUNE_AFTER = timedelta(days=1)


class PairingError(Exception):
    def __init__(self, message: str, status_code: int = 400):
        super().__init__(message)
        self.status_code = status_code


def _new_code(session: Session) -> str:
    for _ in range(20):
        raw = "".join(secrets.choice(ALPHABET) for _ in range(8))
        code = raw[:4] + "-" + raw[4:]
        if session.scalar(select(DevicePairing).where(DevicePairing.code == code)) is None:
            return code
    raise PairingError("Could not allocate a pairing code", 503)


def create_pairing(session: Session, payload: PairingRequest) -> tuple[DevicePairing, str]:
    now = utcnow()
    session.execute(
        delete(DevicePairing).where(DevicePairing.expires_at < now - PRUNE_AFTER)
    )
    poll_token = new_token()
    pairing = DevicePairing(
        id=new_id(),
        code=_new_code(session),
        poll_token_hash=hash_token(poll_token),
        display_name=payload.display_name,
        device_public_key=payload.device_public_key,
        app_version=payload.app_version,
        android_version=payload.android_version,
        created_at=now,
        expires_at=now + PAIRING_TTL,
    )
    session.add(pairing)
    session.commit()
    return pairing, poll_token


def _find(session: Session, code: str, poll_token: str) -> DevicePairing:
    pairing = session.scalar(
        select(DevicePairing).where(
            DevicePairing.code == code,
            DevicePairing.poll_token_hash == hash_token(poll_token),
        )
    )
    if pairing is None:
        raise PairingError("Pairing not found", 404)
    return pairing


def pairing_status(
    session: Session, code: str, poll_token: str, now=None
) -> tuple[str, str | None]:
    now = now or utcnow()
    pairing = _find(session, code, poll_token)
    if pairing.denied_at is not None:
        return "denied", None
    if pairing.expires_at <= now and pairing.approved_at is None:
        return "expired", None
    if pairing.delivered_at is not None:
        return "delivered", None
    if pairing.approved_at is None:
        return "pending", None
    token, _ = create_enrolment_token(
        session,
        pairing.approved_by_admin_id,
        pairing.display_name,
        ttl_minutes=5,
    )
    pairing.delivered_at = now
    session.commit()
    return "approved", token


def approve_pairing(
    session: Session, pairing_id: str, admin_id: str, display_name: str | None = None
) -> DevicePairing:
    now = utcnow()
    pairing = session.get(DevicePairing, pairing_id)
    if pairing is None:
        raise PairingError("Pairing not found", 404)
    if pairing.denied_at is not None or pairing.approved_at is not None:
        raise PairingError("Pairing is no longer pending", 409)
    if pairing.expires_at <= now:
        raise PairingError("Pairing has expired", 409)
    duplicate = session.scalar(
        select(Device).where(Device.device_public_key == pairing.device_public_key)
    )
    if duplicate is not None:
        raise PairingError("Device key already registered", 409)
    pairing.approved_at = now
    pairing.approved_by_admin_id = admin_id
    if display_name:
        pairing.display_name = display_name.strip()
    record_audit(
        session,
        "device_pairing.approve",
        "device_pairing",
        actor_admin_id=admin_id,
        target_id=pairing.id,
        metadata={"display_name": pairing.display_name},
    )
    session.commit()
    return pairing


def deny_pairing(session: Session, pairing_id: str, admin_id: str) -> DevicePairing:
    pairing = session.get(DevicePairing, pairing_id)
    if pairing is None:
        raise PairingError("Pairing not found", 404)
    if pairing.approved_at is not None or pairing.denied_at is not None:
        raise PairingError("Pairing is no longer pending", 409)
    pairing.denied_at = utcnow()
    record_audit(
        session,
        "device_pairing.deny",
        "device_pairing",
        actor_admin_id=admin_id,
        target_id=pairing.id,
    )
    session.commit()
    return pairing
```

- [ ] **Step 5: Run tests**

Run: `cd backend && uv run pytest tests/unit/test_pairing.py -v`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add backend/src/nyota_control/schemas/pairing.py backend/src/nyota_control/services/pairing.py backend/tests/unit/test_pairing.py
git commit -m "feat: add pairing service"
```

---

### Task 3: Public pairing endpoints and settings

**Files:**
- Modify: `backend/src/nyota_control/api/enrolment.py`
- Modify: `backend/src/nyota_control/config.py`
- Modify: `backend/.env.example`
- Modify: `backend/deploy/nyota-control.env.example`
- Test: `backend/tests/integration/test_pairing_api.py`

**Interfaces:**
- Produces: `POST /api/v1/enrolment/pairings`
- Produces: `GET /api/v1/enrolment/pairings/{code}`
- Consumes: `create_pairing`, `pairing_status`, `PairingError`.

- [ ] **Step 1: Write failing API tests**

Create `backend/tests/integration/test_pairing_api.py`:

```python
KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


def test_pairing_request_and_poll(client):
    created = client.post(
        "/api/v1/enrolment/pairings",
        json={"display_name": "Living Room", "device_public_key": KEY},
    )
    assert created.status_code == 201
    body = created.json()
    assert body["code"][4] == "-"
    assert len(body["poll_token"]) >= 40

    pending = client.get(
        f"/api/v1/enrolment/pairings/{body['code']}",
        headers={"Authorization": f"Bearer {body['poll_token']}"},
    )
    assert pending.status_code == 200
    assert pending.json()["status"] == "pending"


def test_pairing_poll_rejects_wrong_token(client):
    created = client.post(
        "/api/v1/enrolment/pairings",
        json={"display_name": "Living Room", "device_public_key": KEY},
    ).json()
    response = client.get(
        f"/api/v1/enrolment/pairings/{created['code']}",
        headers={"Authorization": "Bearer wrong"},
    )
    assert response.status_code == 404
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd backend && uv run pytest tests/integration/test_pairing_api.py -v`
Expected: FAIL with 404 for the new routes.

- [ ] **Step 3: Add settings**

In `backend/src/nyota_control/config.py` add:

```python
    rate_limit_pair_request: str = "10/15m"
    rate_limit_pair_status: str = "120/m"
```

Add matching lines to `backend/.env.example` and `backend/deploy/nyota-control.env.example`:

```dotenv
NYOTA_RATE_LIMIT_PAIR_REQUEST=10/15m
NYOTA_RATE_LIMIT_PAIR_STATUS=120/m
```

- [ ] **Step 4: Add routes**

In `backend/src/nyota_control/api/enrolment.py`, import `PairingRequest`, `PairingCreated`, `PairingStatus`, `create_pairing`, `pairing_status`, `PairingError`, and add before `redeem`:

```python
@router.post("/pairings", response_model=PairingCreated, status_code=status.HTTP_201_CREATED)
def request_pairing(
    payload: PairingRequest,
    request: Request,
    db: Session = Depends(get_db),
) -> PairingCreated:
    settings = request.app.state.settings
    ip = request.client.host if request.client else "unknown"
    try:
        check_rate_limit(
            db,
            "pairing_request",
            rate_key(ip),
            parse_rate(settings.rate_limit_pair_request),
        )
    except RateLimitExceeded as error:
        raise HTTPException(
            status_code=429,
            detail="Too many pairing attempts",
            headers={"Retry-After": str(error.retry_after)},
        ) from error
    pairing, poll_token = create_pairing(db, payload)
    return PairingCreated(
        code=pairing.code,
        poll_token=poll_token,
        expires_at=pairing.expires_at,
    )


@router.get("/pairings/{code}", response_model=PairingStatus)
def poll_pairing(
    code: str,
    request: Request,
    db: Session = Depends(get_db),
) -> PairingStatus:
    settings = request.app.state.settings
    ip = request.client.host if request.client else "unknown"
    try:
        check_rate_limit(
            db,
            "pairing_status",
            rate_key(ip),
            parse_rate(settings.rate_limit_pair_status),
        )
    except RateLimitExceeded as error:
        raise HTTPException(
            status_code=429,
            detail="Too many pairing status checks",
            headers={"Retry-After": str(error.retry_after)},
        ) from error
    header = request.headers.get("Authorization", "")
    scheme, _, poll_token = header.partition(" ")
    if scheme.lower() != "bearer" or not poll_token:
        raise HTTPException(status_code=404, detail="Pairing not found")
    try:
        state, enrolment_token = pairing_status(db, code, poll_token)
    except PairingError as error:
        raise HTTPException(status_code=error.status_code, detail=str(error)) from error
    pairing = db.scalar(
        select(DevicePairing).where(DevicePairing.code == code)
    )
    return PairingStatus(
        status=state,
        expires_at=pairing.expires_at if pairing else None,
        enrolment_token=enrolment_token,
    )
```

Add imports `select`, `DevicePairing`, pairing schemas/service.

- [ ] **Step 5: Run API tests**

Run: `cd backend && uv run pytest tests/integration/test_pairing_api.py -v`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add backend/src/nyota_control/api/enrolment.py backend/src/nyota_control/config.py backend/.env.example backend/deploy/nyota-control.env.example backend/tests/integration/test_pairing_api.py
git commit -m "feat: add public pairing endpoints"
```

---

### Task 4: Admin pairing API

**Files:**
- Create: `backend/src/nyota_control/api/admin/pairings.py`
- Modify: `backend/src/nyota_control/main.py`
- Test: `backend/tests/integration/test_pairing_api.py`

**Interfaces:**
- Produces: `GET /api/v1/admin/pairings?status=pending`
- Produces: `POST /api/v1/admin/pairings/{pairing_id}/approve`
- Produces: `POST /api/v1/admin/pairings/{pairing_id}/deny`
- Consumes: `approve_pairing`, `deny_pairing`, `PairingError`, `AdminPairingSummary`.

- [ ] **Step 1: Write failing admin API tests**

Append to `backend/tests/integration/test_pairing_api.py`:

```python
from nyota_control.db.models import AdminUser
from nyota_control.security import hash_password


def _login(client, db_session):
    db_session.add(
        AdminUser(
            username="owner",
            password_hash=hash_password("correct horse"),
            role="owner",
        )
    )
    db_session.commit()
    response = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    )
    assert response.status_code == 200
    return response.json()["csrf_token"]


def test_admin_lists_and_approves_pairing(client, db_session):
    csrf = _login(client, db_session)
    created = client.post(
        "/api/v1/enrolment/pairings",
        json={"display_name": "Living Room", "device_public_key": KEY},
    ).json()
    pending = client.get("/api/v1/admin/pairings?status=pending").json()
    assert len(pending) == 1
    assert pending[0]["code"] == created["code"]

    approved = client.post(
        f"/api/v1/admin/pairings/{pending[0]['id']}/approve",
        json={"display_name": "Lounge TV"},
        headers={"X-CSRF-Token": csrf},
    )
    assert approved.status_code == 200
    assert approved.json()["status"] == "approved"

    polled = client.get(
        f"/api/v1/enrolment/pairings/{created['code']}",
        headers={"Authorization": f"Bearer {created['poll_token']}"},
    )
    assert polled.status_code == 200
    assert polled.json()["status"] == "approved"
    assert polled.json()["enrolment_token"]


def test_admin_denies_pairing_and_requires_csrf(client, db_session):
    _login(client, db_session)
    created = client.post(
        "/api/v1/enrolment/pairings",
        json={"display_name": "Bedroom", "device_public_key": KEY},
    ).json()
    pairing_id = client.get("/api/v1/admin/pairings").json()[0]["id"]
    assert client.post(f"/api/v1/admin/pairings/{pairing_id}/deny").status_code == 403
    denied = client.post(
        f"/api/v1/admin/pairings/{pairing_id}/deny",
        headers={"X-CSRF-Token": _csrf(client)},
    )
    assert denied.status_code == 200
    assert denied.json()["status"] == "denied"


def _csrf(client):
    response = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    )
    return response.json()["csrf_token"]
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd backend && uv run pytest tests/integration/test_pairing_api.py -v`
Expected: FAIL with 404 for admin pairing routes.

- [ ] **Step 3: Implement the router**

Create `backend/src/nyota_control/api/admin/pairings.py`:

```python
from fastapi import APIRouter, Depends, HTTPException, Query
from pydantic import BaseModel, Field
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin, require_csrf
from nyota_control.db.models import DevicePairing
from nyota_control.db.session import get_db
from nyota_control.schemas.pairing import AdminPairingSummary
from nyota_control.services.pairing import (
    PairingError,
    approve_pairing,
    deny_pairing,
)

router = APIRouter(prefix="/admin/pairings", tags=["admin-pairings"])


class PairingApproveRequest(BaseModel):
    display_name: str | None = Field(default=None, min_length=1, max_length=64)


def _status(pairing: DevicePairing, now) -> str:
    if pairing.denied_at is not None:
        return "denied"
    if pairing.expires_at <= now and pairing.approved_at is None:
        return "expired"
    if pairing.delivered_at is not None:
        return "delivered"
    if pairing.approved_at is not None:
        return "approved"
    return "pending"


def _summary(pairing: DevicePairing, now) -> AdminPairingSummary:
    return AdminPairingSummary(
        id=pairing.id,
        code=pairing.code,
        display_name=pairing.display_name,
        app_version=pairing.app_version,
        android_version=pairing.android_version,
        created_at=pairing.created_at,
        expires_at=pairing.expires_at,
        status=_status(pairing, now),
    )


@router.get("", response_model=list[AdminPairingSummary])
def list_pairings(
    status: str | None = Query(default=None),
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
):
    from nyota_control.db.base import utcnow

    now = utcnow()
    records = db.scalars(
        select(DevicePairing).order_by(DevicePairing.created_at.desc())
    ).all()
    summaries = [_summary(record, now) for record in records]
    if status:
        summaries = [item for item in summaries if item.status == status]
    return summaries


@router.post("/{pairing_id}/approve", response_model=AdminPairingSummary)
def approve(
    pairing_id: str,
    payload: PairingApproveRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
):
    from nyota_control.db.base import utcnow

    try:
        pairing = approve_pairing(
            db, pairing_id, context.user.id, payload.display_name
        )
    except PairingError as error:
        raise HTTPException(status_code=error.status_code, detail=str(error)) from error
    return _summary(pairing, utcnow())


@router.post("/{pairing_id}/deny", response_model=AdminPairingSummary)
def deny(
    pairing_id: str,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
):
    from nyota_control.db.base import utcnow

    try:
        pairing = deny_pairing(db, pairing_id, context.user.id)
    except PairingError as error:
        raise HTTPException(status_code=error.status_code, detail=str(error)) from error
    return _summary(pairing, utcnow())
```

- [ ] **Step 4: Register the router**

In `backend/src/nyota_control/main.py`, add:

```python
from nyota_control.api.admin.pairings import router as admin_pairings_router
...
app.include_router(admin_pairings_router, prefix="/api/v1")
```

- [ ] **Step 5: Run pairing tests**

Run: `cd backend && uv run pytest tests/integration/test_pairing_api.py -v`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add backend/src/nyota_control/api/admin/pairings.py backend/src/nyota_control/main.py backend/src/nyota_control/schemas/pairing.py backend/tests/integration/test_pairing_api.py
git commit -m "feat: add admin pairing API"
```

---

### Task 5: Admin pending-device UI and docs

**Files:**
- Modify: `backend/src/nyota_control/admin/routes.py`
- Modify: `backend/src/nyota_control/templates/admin/devices.html`
- Create: `backend/src/nyota_control/templates/admin/partials/pairing_rows.html`
- Modify: `backend/tests/integration/test_admin_ui_pages.py`
- Modify: `backend/README.md`

**Interfaces:**
- Produces: pending section on `GET /admin/devices`.
- Produces: `POST /admin/pairings/{pairing_id}/approve` and `/deny` form routes.
- Consumes: `approve_pairing`, `deny_pairing`, `DevicePairing`.

- [ ] **Step 1: Write failing admin UI test**

Append to `backend/tests/integration/test_admin_ui_pages.py`:

```python
from nyota_control.db.base import utcnow
from nyota_control.db.models import DevicePairing
from nyota_control.security import hash_token


def test_pending_pairing_is_shown_and_approved(client, db_session):
    _seed(db_session)
    db_session.add(
        DevicePairing(
            id="pair-1",
            code="K7M4-P9Q2",
            poll_token_hash=hash_token("poll"),
            display_name="Living Room",
            device_public_key="MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDE=",
            created_at=utcnow(),
            expires_at=utcnow() + __import__("datetime").timedelta(minutes=10),
        )
    )
    db_session.commit()
    _login(client)

    page = client.get("/admin/devices")
    assert page.status_code == 200
    assert "K7M4-P9Q2" in page.text
    assert "Authorize" in page.text

    response = client.post(
        "/admin/pairings/pair-1/approve",
        data={"csrf_token": _form_csrf(client)},
        follow_redirects=False,
    )
    assert response.status_code == 303
    db_session.expire_all()
    assert db_session.get(DevicePairing, "pair-1").approved_at is not None


def _form_csrf(client):
    page = client.get("/admin/devices")
    marker = 'name="csrf_token" value="'
    start = page.text.index(marker) + len(marker)
    return page.text[start:page.text.index('"', start)]
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && uv run pytest tests/integration/test_admin_ui_pages.py -v`
Expected: FAIL because the pending section is absent.

- [ ] **Step 3: Add admin routes**

In `backend/src/nyota_control/admin/routes.py`, import `DevicePairing` and `approve_pairing`, `deny_pairing`, `PairingError`. In `devices()`, load:

```python
    pending = [
        pairing
        for pairing in db.scalars(
            select(DevicePairing).order_by(DevicePairing.created_at.desc())
        ).all()
        if pairing.approved_at is None
        and pairing.denied_at is None
        and pairing.expires_at > utcnow()
    ]
```

Pass `pending=pending` to the template context. Add routes:

```python
@router.post("/pairings/{pairing_id}/approve")
def pairing_approve(
    pairing_id: str,
    display_name: str = Form(""),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    try:
        approve_pairing(
            db,
            pairing_id,
            context.user.id,
            display_name.strip() or None,
        )
    except PairingError as error:
        raise HTTPException(status_code=error.status_code, detail=str(error)) from error
    return RedirectResponse("/admin/devices", status_code=303)


@router.post("/pairings/{pairing_id}/deny")
def pairing_deny(
    pairing_id: str,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    try:
        deny_pairing(db, pairing_id, context.user.id)
    except PairingError as error:
        raise HTTPException(status_code=error.status_code, detail=str(error)) from error
    return RedirectResponse("/admin/devices", status_code=303)
```

Import `utcnow` from `nyota_control.db.base`.

- [ ] **Step 4: Add templates**

Create `backend/src/nyota_control/templates/admin/partials/pairing_rows.html`:

```html
{% for pairing in pending %}
<tr>
  <td><strong>{{ pairing.code }}</strong></td>
  <td>{{ pairing.display_name }}</td>
  <td>{{ pairing.app_version or '—' }} / {{ pairing.android_version or '—' }}</td>
  <td>{{ pairing.created_at | dt }}</td>
  <td>
    <form method="post" action="/admin/pairings/{{ pairing.id }}/approve" style="display:inline">
      <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
      <button class="primary" type="submit">Authorize</button>
    </form>
    <form method="post" action="/admin/pairings/{{ pairing.id }}/deny" style="display:inline">
      <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
      <button class="danger" type="submit">Deny</button>
    </form>
  </td>
</tr>
{% else %}
<tr><td colspan="5" class="muted">No devices waiting for pairing.</td></tr>
{% endfor %}
```

In `devices.html`, add before the device table:

```html
<h2>Pending devices</h2>
<p class="muted">Compare the code with the TV, then authorize it.</p>
<table>
  <thead><tr><th>Code</th><th>Name</th><th>App / Android</th><th>Requested</th><th></th></tr></thead>
  <tbody>{% include "admin/partials/pairing_rows.html" %}</tbody>
</table>
```

- [ ] **Step 5: Update README**

Add a short section to `backend/README.md`:

```markdown
## Pairing a TV

Open **Devices** in the admin UI after the TV requests pairing. Compare the code
shown on the TV with the pending row, then choose **Authorize**. The TV receives
a one-time enrolment token and completes enrolment automatically. Pairing codes
expire after 10 minutes.
```

- [ ] **Step 6: Run admin UI tests and full backend suite**

Run:
```bash
cd backend
uv run pytest tests/integration/test_admin_ui_pages.py -v
uv run pytest
```
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add backend/src/nyota_control/admin/routes.py backend/src/nyota_control/templates/admin backend/tests/integration/test_admin_ui_pages.py backend/README.md
git commit -m "feat: add admin pairing UI"
```

---

### Task 6: Android WireGuard dependency, manifest and application class

**Files:**
- Modify: `app/build.gradle.kts`
- Modify: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/java/com/nyota/tv/NyotaApplication.kt`
- Test: `./gradlew :app:assembleDebug`

**Interfaces:**
- Produces: `BuildConfig.NYOTA_API_BASE_URL`.
- Produces: `NyotaApplication` with a process-wide `ProtectionManager`.
- Produces: library `GoBackend` and its `VpnService` on the classpath.

- [ ] **Step 1: Add the dependency and desugaring**

In `app/build.gradle.kts`:

```kotlin
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    defaultConfig {
        // ...existing fields...
        val apiBaseUrl = providers.gradleProperty("nyotaApiBaseUrl")
            .orElse("https://nyota.tands.co.ke")
            .get()
        buildConfigField("String", "NYOTA_API_BASE_URL", "\"$apiBaseUrl\"")
    }
```

Add to dependencies:

```kotlin
    implementation("com.wireguard.android:tunnel:1.0.20260102")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.3")
    testImplementation("org.json:json:20240303")
```

- [ ] **Step 2: Add manifest declarations**

In `app/src/main/AndroidManifest.xml`, add permissions:

```xml
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
```

Set `android:name=".NyotaApplication"` on `<application>`. Add inside `<application>`:

```xml
        <service
            android:name=".protection.vpn.ProtectionService"
            android:exported="false"
            android:foregroundServiceType="specialUse">
            <property
                android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                android:value="vpn" />
        </service>

        <receiver
            android:name=".protection.vpn.BootReceiver"
            android:enabled="true"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.BOOT_COMPLETED" />
            </intent-filter>
        </receiver>
```

- [ ] **Step 3: Add the application class**

Create `app/src/main/java/com/nyota/tv/NyotaApplication.kt`:

```kotlin
package com.nyota.tv

import android.app.Application
import com.nyota.tv.protection.vpn.ProtectionManager

class NyotaApplication : Application() {
    lateinit var protectionManager: ProtectionManager
        private set

    override fun onCreate() {
        super.onCreate()
        protectionManager = ProtectionManager(this)
        protectionManager.registerAlwaysOnCallback()
    }
}
```

`ProtectionManager` is implemented in Task 11. Until then, add a temporary empty class if needed to keep the build green, then replace it.

- [ ] **Step 4: Build**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL; the WireGuard AAR is resolved from Maven Central.

- [ ] **Step 5: Commit**

```bash
git add app/build.gradle.kts app/src/main/AndroidManifest.xml app/src/main/java/com/nyota/tv/NyotaApplication.kt app/src/main/java/com/nyota/tv/protection/vpn/ProtectionManager.kt
git commit -m "feat: add WireGuard dependency and application shell"
```

---

### Task 7: Protection models, config validation and state mapping

**Files:**
- Modify: `app/src/main/java/com/nyota/tv/protection/ProtectionState.kt`
- Modify: `app/src/main/java/com/nyota/tv/protection/ProtectionSnapshot.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/model/TunnelConfig.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/model/PairingSnapshot.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/model/ConfigValidator.kt`
- Test: `app/src/test/java/com/nyota/tv/protection/ProtectionModelTest.kt`
- Modify: `app/src/test/java/com/nyota/tv/protection/ProtectionSnapshotTest.kt`

**Interfaces:**
- Produces: `data class TunnelConfig(serverPublicKey, endpoint, address, dns, allowedIps, persistentKeepalive, configVersion, policy)`
- Produces: `ConfigValidator.validate(config): String?` returning `null` when valid.
- Produces: `PairingSnapshot(code, status, expiresAtMillis, detail)` and `PairingStatus`.
- Produces: `ProtectionState.REVOKED`.

- [ ] **Step 1: Write failing unit tests**

Create `app/src/test/java/com/nyota/tv/protection/ProtectionModelTest.kt`:

```kotlin
package com.nyota.tv.protection

import com.nyota.tv.protection.model.ConfigValidator
import com.nyota.tv.protection.model.TunnelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class ProtectionModelTest {

    private fun config(
        allowedIps: String = "10.67.0.1/32",
        dns: String = "10.67.0.1"
    ) = TunnelConfig(
        serverPublicKey = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=",
        endpoint = "nyota.tands.co.ke:51821",
        address = "10.67.0.2/32",
        dns = dns,
        allowedIps = allowedIps,
        persistentKeepalive = 25,
        configVersion = 1,
        policy = "aggressive"
    )

    @Test
    fun acceptsDnsOnlyConfig() {
        assertNull(ConfigValidator.validate(config()))
    }

    @Test
    fun rejectsFullTunnelAndMismatchedDns() {
        assertNotNull(ConfigValidator.validate(config(allowedIps = "0.0.0.0/0")))
        assertNotNull(ConfigValidator.validate(config(dns = "1.1.1.1")))
    }

    @Test
    fun rejectsBadAddressAndEndpoint() {
        assertNotNull(ConfigValidator.validate(config().copy(address = "10.67.0.2/24")))
        assertNotNull(ConfigValidator.validate(config().copy(endpoint = "no-port")))
    }

    @Test
    fun revokedHasLabel() {
        assertEquals("Revoked", ProtectionState.REVOKED.label)
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests '*ProtectionModelTest'`
Expected: FAIL with unresolved references.

- [ ] **Step 3: Add `TunnelConfig` and validator**

Create `app/src/main/java/com/nyota/tv/protection/model/TunnelConfig.kt`:

```kotlin
package com.nyota.tv.protection.model

import java.net.InetAddress

data class TunnelConfig(
    val serverPublicKey: String,
    val endpoint: String,
    val address: String,
    val dns: String,
    val allowedIps: String,
    val persistentKeepalive: Int,
    val configVersion: Int,
    val policy: String
)
```

Create `app/src/main/java/com/nyota/tv/protection/model/ConfigValidator.kt`:

```kotlin
package com.nyota.tv.protection.model

private val KEY = Regex("^[A-Za-z0-9+/]{43}=$")

object ConfigValidator {

    fun validate(config: TunnelConfig): String? {
        if (!KEY.matches(config.serverPublicKey)) return "Invalid server key"
        if (config.persistentKeepalive !in 0..65535) return "Invalid keepalive"
        val address = parseV4Cidr(config.address) ?: return "Invalid tunnel address"
        if (address.second != 32) return "Tunnel address must be /32"

        val allowed = parseV4Cidr(config.allowedIps) ?: return "Invalid allowed IPs"
        if (allowed.second != 32) return "Allowed IPs must be a single /32"
        if (allowed.first != config.dns) return "DNS must be inside the allowed route"

        val dns = runCatching { InetAddress.getByName(config.dns) }.getOrNull()
            ?: return "Invalid DNS address"
        if (dns.address.size != 4) return "DNS must be IPv4"

        val host = config.endpoint.substringBeforeLast(':', "")
        val port = config.endpoint.substringAfterLast(':', "").toIntOrNull()
        if (host.isBlank() || port !in 1..65535) return "Invalid endpoint"
        return null
    }

    private fun parseV4Cidr(value: String): Pair<String, Int>? {
        val parts = value.split("/")
        if (parts.size != 2) return null
        val prefix = parts[1].toIntOrNull() ?: return null
        if (prefix !in 0..32) return null
        val address = runCatching { InetAddress.getByName(parts[0]) }.getOrNull() ?: return null
        if (address.address.size != 4) return null
        return parts[0] to prefix
    }
}
```

- [ ] **Step 4: Extend state and snapshot**

Change `ProtectionState` to add:

```kotlin
    REVOKED("Revoked")
```

Replace `ProtectionSnapshot.kt` with:

```kotlin
package com.nyota.tv.protection

data class ProtectionSnapshot(
    val tunnel: ProtectionState = ProtectionState.NOT_CONFIGURED,
    val dns: ProtectionState = ProtectionState.NOT_CONFIGURED,
    val backend: ProtectionState = ProtectionState.NOT_CONFIGURED,
    val detail: String? = null,
    val lastUpdatedMillis: Long? = null,
    val configVersion: Int? = null,
    val policy: String? = null,
    val assignedAddress: String? = null,
    val endpoint: String? = null,
    val lastHandshakeMillis: Long? = null,
    val pairing: com.nyota.tv.protection.model.PairingSnapshot =
        com.nyota.tv.protection.model.PairingSnapshot()
)
```

Create `PairingSnapshot.kt`:

```kotlin
package com.nyota.tv.protection.model

enum class PairingStatus {
    IDLE, REQUESTING, WAITING_FOR_ADMIN, APPROVED, DENIED, EXPIRED, ERROR
}

data class PairingSnapshot(
    val code: String? = null,
    val status: PairingStatus = PairingStatus.IDLE,
    val expiresAtMillis: Long? = null,
    val detail: String? = null
)
```

- [ ] **Step 5: Run unit tests**

Run: `./gradlew testDebugUnitTest --tests '*ProtectionModelTest' --tests '*ProtectionSnapshotTest'`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/nyota/tv/protection app/src/test/java/com/nyota/tv/protection
git commit -m "feat: add protection models and DNS-only config validation"
```

---

### Task 8: Keystore-backed config and device identity stores

**Files:**
- Create: `app/src/main/java/com/nyota/tv/protection/config/SecretCipher.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/config/AndroidKeystoreCipher.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/config/SecureConfigStore.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/config/DeviceIdentityStore.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/model/StoredProtection.kt`
- Test: `app/src/test/java/com/nyota/tv/protection/SecureConfigStoreTest.kt`

**Interfaces:**
- Produces: `StoredProtection(apiToken, privateKey, config, autoConnect)`
- Produces: `SecureConfigStore.save(StoredProtection)`, `load(): StoredProtection?`, `clear()`.
- Produces: `DeviceIdentityStore.keyPair(): KeyPair`, `clear()`.
- Consumes: `TunnelConfig`.

- [ ] **Step 1: Write the failing store test**

Create `app/src/test/java/com/nyota/tv/protection/SecureConfigStoreTest.kt`:

```kotlin
package com.nyota.tv.protection

import com.nyota.tv.protection.config.InMemorySecretStore
import com.nyota.tv.protection.config.SecretCipher
import com.nyota.tv.protection.config.SecureConfigStore
import com.nyota.tv.protection.model.StoredProtection
import com.nyota.tv.protection.model.TunnelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureConfigStoreTest {

    private val backing = InMemorySecretStore()
    private val store = SecureConfigStore(backing, InMemoryCipher())

    private val config = TunnelConfig(
        "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=",
        "nyota.tands.co.ke:51821",
        "10.67.0.2/32",
        "10.67.0.1",
        "10.67.0.1/32",
        25,
        1,
        "aggressive"
    )

    @Test
    fun roundTripAndClear() {
        store.clear()
        assertNull(store.load())
        store.save(StoredProtection("api-token", "private-key", config, true))
        val loaded = store.load()!!
        assertEquals("api-token", loaded.apiToken)
        assertEquals(config, loaded.config)
        assertTrue(loaded.autoConnect)
        assertFalse(backing.read("blob").isNullOrBlank())
        store.clear()
        assertNull(store.load())
    }
}

class InMemoryCipher : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray = plain.reversedArray()
    override fun decrypt(cipher: ByteArray): ByteArray = cipher.reversedArray()
}
```

Add `InMemorySecretStore` to the test file as well:

```kotlin
class InMemorySecretStore : SecretStore {
    private val values = mutableMapOf<String, String>()
    override fun read(key: String): String? = values[key]
    override fun write(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }
}
```

Import `SecretStore` from `com.nyota.tv.protection.config`.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests '*SecureConfigStoreTest'`
Expected: FAIL with unresolved references.

- [ ] **Step 3: Add the cipher and stored model**

Create `SecretCipher.kt`:

```kotlin
package com.nyota.tv.protection.config

interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(cipher: ByteArray): ByteArray
}
```

Create `AndroidKeystoreCipher.kt`:

```kotlin
package com.nyota.tv.protection.config

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AndroidKeystoreCipher : SecretCipher {
    private val alias = "nyota.protection.v1"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    override fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return cipher.iv + cipher.doFinal(plain)
    }

    override fun decrypt(cipherText: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            key(),
            GCMParameterSpec(128, cipherText.copyOfRange(0, 12))
        )
        return cipher.doFinal(cipherText.copyOfRange(12, cipherText.size))
    }
}
```

Create `StoredProtection.kt`:

```kotlin
package com.nyota.tv.protection.model

data class StoredProtection(
    val apiToken: String,
    val privateKey: String,
    val config: TunnelConfig,
    val autoConnect: Boolean
)
```

- [ ] **Step 4: Implement the stores**

Create `SecureConfigStore.kt`:

```kotlin
package com.nyota.tv.protection.config

import android.content.Context
import android.util.Base64
import com.nyota.tv.protection.model.StoredProtection
import com.nyota.tv.protection.model.TunnelConfig
import org.json.JSONObject

interface SecretStore {
    fun read(key: String): String?
    fun write(key: String, value: String?)
}

class SharedPreferencesSecretStore(context: Context) : SecretStore {
    private val prefs = context.getSharedPreferences("nyota_protection", Context.MODE_PRIVATE)
    override fun read(key: String): String? = prefs.getString(key, null)
    override fun write(key: String, value: String?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }
}

class SecureConfigStore(
    private val store: SecretStore,
    private val cipher: SecretCipher = AndroidKeystoreCipher()
) {
    constructor(context: Context) : this(SharedPreferencesSecretStore(context))

    fun save(value: StoredProtection) {
        val json = JSONObject()
            .put("api_token", value.apiToken)
            .put("private_key", value.privateKey)
            .put("auto_connect", value.autoConnect)
            .put("config", JSONObject()
                .put("server_public_key", value.config.serverPublicKey)
                .put("endpoint", value.config.endpoint)
                .put("address", value.config.address)
                .put("dns", value.config.dns)
                .put("allowed_ips", value.config.allowedIps)
                .put("persistent_keepalive", value.config.persistentKeepalive)
                .put("config_version", value.config.configVersion)
                .put("policy", value.config.policy))
        val encrypted = cipher.encrypt(json.toString().toByteArray(Charsets.UTF_8))
        store.write("blob", Base64.encodeToString(encrypted, Base64.NO_WRAP))
    }

    fun load(): StoredProtection? = runCatching {
        val blob = store.read("blob") ?: return null
        val json = JSONObject(String(cipher.decrypt(Base64.decode(blob, Base64.NO_WRAP))))
        val config = json.getJSONObject("config")
        StoredProtection(
            apiToken = json.getString("api_token"),
            privateKey = json.getString("private_key"),
            config = TunnelConfig(
                serverPublicKey = config.getString("server_public_key"),
                endpoint = config.getString("endpoint"),
                address = config.getString("address"),
                dns = config.getString("dns"),
                allowedIps = config.getString("allowed_ips"),
                persistentKeepalive = config.getInt("persistent_keepalive"),
                configVersion = config.getInt("config_version"),
                policy = config.getString("policy")
            ),
            autoConnect = json.getBoolean("auto_connect")
        )
    }.getOrElse {
        clear()
        null
    }

    fun clear() {
        store.write("blob", null)
    }
}
```

Create `DeviceIdentityStore.kt`:

```kotlin
package com.nyota.tv.protection.config

import com.wireguard.crypto.KeyPair

class DeviceIdentityStore {
    private var cached: KeyPair? = null

    fun keyPair(): KeyPair = cached ?: KeyPair().also { cached = it }

    fun clear() {
        cached = null
    }
}
```

The private key is persisted only inside `SecureConfigStore` after a successful redeem. The identity store keeps the pending keypair for the pairing attempt.

- [ ] **Step 5: Run tests**

Run: `./gradlew testDebugUnitTest --tests '*SecureConfigStoreTest'`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/nyota/tv/protection/config app/src/main/java/com/nyota/tv/protection/model/StoredProtection.kt app/src/test/java/com/nyota/tv/protection/SecureConfigStoreTest.kt
git commit -m "feat: add Keystore-backed protection storage"
```

---

### Task 9: Nyota Control API client

**Files:**
- Create: `app/src/main/java/com/nyota/tv/protection/api/NyotaApi.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/api/ApiModels.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/api/NyotaControlClient.kt`
- Test: `app/src/test/java/com/nyota/tv/protection/NyotaControlClientTest.kt`

**Interfaces:**
- Produces: `NyotaApi` interface.
- Produces: `PairingCreated`, `PairingPoll`, `EnrolmentResult`, `ApiException`.
- Produces: `NyotaControlClient(baseUrl, connectionFactory)` implementing `NyotaApi`.

- [ ] **Step 1: Write the failing client test**

Create `app/src/test/java/com/nyota/tv/protection/NyotaControlClientTest.kt` using a local `HttpServer`:

```kotlin
package com.nyota.tv.protection

import com.nyota.tv.protection.api.ApiException
import com.nyota.tv.protection.api.NyotaControlClient
import com.nyota.tv.protection.api.PairingPoll
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

class NyotaControlClientTest {
    private lateinit var server: HttpServer

    @After
    fun stop() {
        if (::server.isInitialized) server.stop(0)
    }

    private fun serve(body: String, status: Int = 200): String {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.sendResponseHeaders(status, body.toByteArray().size.toLong())
            exchange.responseBody.use { it.write(body.toByteArray()) }
        }
        server.start()
        return "http://127.0.0.1:${server.address.port}"
    }

    @Test
    fun requestsPairingAndParsesResult() {
        val base = serve("""{"code":"K7M4-P9Q2","poll_token":"poll","expires_at":"2026-12-08T21:40:00Z"}""")
        val result = NyotaControlClient(base).requestPairing("Living Room", "key", "0.2.0", "9")
        assertEquals("K7M4-P9Q2", result.code)
        assertEquals("poll", result.pollToken)
    }

    @Test
    fun parsesApprovedPoll() {
        val base = serve("""{"status":"approved","enrolment_token":"token","expires_at":"2026-12-08T21:40:00Z"}""")
        val result = NyotaControlClient(base).pollPairing("K7M4-P9Q2", "poll")
        assertTrue(result is PairingPoll.Approved)
        assertEquals("token", (result as PairingPoll.Approved).token)
    }

    @Test(expected = ApiException.Unauthorized::class)
    fun maps401ToUnauthorized() {
        val base = serve("""{"detail":"Not authenticated"}""", 401)
        NyotaControlClient(base).fetchConfig("bad")
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests '*NyotaControlClientTest'`
Expected: FAIL with unresolved references.

- [ ] **Step 3: Add interfaces and models**

Create `ApiModels.kt`:

```kotlin
package com.nyota.tv.protection.api

import com.nyota.tv.protection.model.TunnelConfig

data class PairingCreated(
    val code: String,
    val pollToken: String,
    val expiresAtMillis: Long
)

sealed class PairingPoll {
    data class Pending(val expiresAtMillis: Long) : PairingPoll()
    data class Approved(val token: String, val expiresAtMillis: Long) : PairingPoll()
    data object Delivered : PairingPoll()
    data object Denied : PairingPoll()
    data object Expired : PairingPoll()
}

data class EnrolmentResult(val apiToken: String, val config: TunnelConfig)

sealed class ApiException(message: String) : Exception(message) {
    class Unauthorized : ApiException("Unauthorized")
    class NotFound : ApiException("Not found")
    class Conflict : ApiException("Conflict")
    class RateLimited : ApiException("Rate limited")
    class ServerError : ApiException("Server error")
    class NetworkError : ApiException("Network error")
    class MalformedResponse : ApiException("Malformed response")
}
```

Create `NyotaApi.kt`:

```kotlin
package com.nyota.tv.protection.api

import com.nyota.tv.protection.model.TunnelConfig

interface NyotaApi {
    fun requestPairing(
        displayName: String,
        publicKey: String,
        appVersion: String,
        androidVersion: String
    ): PairingCreated

    fun pollPairing(code: String, pollToken: String): PairingPoll

    fun redeem(
        token: String,
        displayName: String,
        publicKey: String,
        appVersion: String,
        androidVersion: String
    ): EnrolmentResult

    fun fetchConfig(apiToken: String): TunnelConfig

    fun sendHeartbeat(apiToken: String, vpnState: String, dnsState: String): Int
}
```

- [ ] **Step 4: Implement the HTTP client**

Create `NyotaControlClient.kt`:

```kotlin
package com.nyota.tv.protection.api

import com.nyota.tv.protection.model.TunnelConfig
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class NyotaControlClient(
    private val baseUrl: String = com.nyota.tv.BuildConfig.NYOTA_API_BASE_URL
) : NyotaApi {

    private fun epochMillis(value: String): Long =
        java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli()

    private fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
        bearer: String? = null
    ): JSONObject {
        val connection = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Accept", "application/json")
            bearer?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use(BufferedReader::readText).orEmpty()
            when {
                status == 401 -> throw ApiException.Unauthorized()
                status == 404 -> throw ApiException.NotFound()
                status == 409 -> throw ApiException.Conflict()
                status == 429 -> throw ApiException.RateLimited()
                status in 500..599 -> throw ApiException.ServerError()
                status !in 200..299 -> throw ApiException.MalformedResponse()
            }
            return runCatching { JSONObject(text) }.getOrElse {
                throw ApiException.MalformedResponse()
            }
        } catch (error: ApiException) {
            throw error
        } catch (error: Exception) {
            throw ApiException.NetworkError()
        } finally {
            connection.disconnect()
        }
    }

    override fun requestPairing(
        displayName: String,
        publicKey: String,
        appVersion: String,
        androidVersion: String
    ): PairingCreated {
        val body = JSONObject()
            .put("display_name", displayName)
            .put("device_public_key", publicKey)
            .put("app_version", appVersion)
            .put("android_version", androidVersion)
        val json = request("POST", "/api/v1/enrolment/pairings", body)
        return PairingCreated(
            code = json.getString("code"),
            pollToken = json.getString("poll_token"),
            expiresAtMillis = epochMillis(json.getString("expires_at"))
        )
    }

    override fun pollPairing(code: String, pollToken: String): PairingPoll {
        val json = request("GET", "/api/v1/enrolment/pairings/$code", bearer = pollToken)
        val expires = json.optString("expires_at").takeIf { it.isNotBlank() }
            ?.let { epochMillis(it) } ?: 0L
        return when (json.getString("status")) {
            "pending" -> PairingPoll.Pending(expires)
            "approved" -> PairingPoll.Approved(json.getString("enrolment_token"), expires)
            "delivered" -> PairingPoll.Delivered
            "denied" -> PairingPoll.Denied
            "expired" -> PairingPoll.Expired
            else -> throw ApiException.MalformedResponse()
        }
    }

    override fun redeem(
        token: String,
        displayName: String,
        publicKey: String,
        appVersion: String,
        androidVersion: String
    ): EnrolmentResult {
        val body = JSONObject()
            .put("token", token)
            .put("display_name", displayName)
            .put("device_public_key", publicKey)
            .put("app_version", appVersion)
            .put("android_version", androidVersion)
        val json = request("POST", "/api/v1/enrolment/redeem", body)
        val config = json.getJSONObject("config")
        return EnrolmentResult(
            apiToken = json.getString("api_token"),
            config = TunnelConfig(
                serverPublicKey = config.getString("server_public_key"),
                endpoint = config.getString("endpoint"),
                address = config.getString("address"),
                dns = config.getString("dns"),
                allowedIps = config.getString("allowed_ips"),
                persistentKeepalive = config.getInt("persistent_keepalive"),
                configVersion = config.getInt("config_version"),
                policy = config.getString("policy")
            )
        )
    }

    override fun fetchConfig(apiToken: String): TunnelConfig {
        val json = request("GET", "/api/v1/device/config", bearer = apiToken)
        return TunnelConfig(
            serverPublicKey = json.getString("server_public_key"),
            endpoint = json.getString("endpoint"),
            address = json.getString("address"),
            dns = json.getString("dns"),
            allowedIps = json.getString("allowed_ips"),
            persistentKeepalive = json.getInt("persistent_keepalive"),
            configVersion = json.getInt("config_version"),
            policy = json.getString("policy")
        )
    }

    override fun sendHeartbeat(apiToken: String, vpnState: String, dnsState: String): Int {
        val body = JSONObject()
            .put("app_version", com.nyota.tv.BuildConfig.VERSION_NAME)
            .put("android_version", android.os.Build.VERSION.RELEASE)
            .put("vpn_state", vpnState)
            .put("dns_state", dnsState)
        return request("POST", "/api/v1/device/heartbeat", body, apiToken)
            .getInt("config_version")
    }
}
```

Unit tests use `http://`; production uses `https://`. `HttpURLConnection` handles both. Add `testImplementation("org.json:json:20240303")` to `app/build.gradle.kts` because Android's `org.json` is stubbed in local unit tests.

- [ ] **Step 5: Run tests**

Run: `./gradlew testDebugUnitTest --tests '*NyotaControlClientTest'`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/nyota/tv/protection/api app/src/test/java/com/nyota/tv/protection/NyotaControlClientTest.kt app/build.gradle.kts
git commit -m "feat: add Nyota Control API client"
```

---

### Task 10: Pairing coordinator

**Files:**
- Create: `app/src/main/java/com/nyota/tv/protection/model/PendingPairing.kt`
- Modify: `app/src/main/java/com/nyota/tv/protection/config/SecureConfigStore.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/pairing/PairingCoordinator.kt`
- Test: `app/src/test/java/com/nyota/tv/protection/PairingCoordinatorTest.kt`

**Interfaces:**
- Produces: `PendingPairing(code, pollToken, privateKey, displayName, expiresAtMillis)`
- Produces: `PairingCoordinator.start(displayName, appVersion, androidVersion)`, `resume()`, `cancel()`.
- Produces callbacks `onPairing(PairingSnapshot)`, `onEnrolled(StoredProtection)`, `onError(String)`.
- Consumes: `NyotaApi`, `SecureConfigStore`, `DeviceIdentityStore`, `ConfigValidator`.

- [ ] **Step 1: Write failing coordinator tests**

Create `app/src/test/java/com/nyota/tv/protection/PairingCoordinatorTest.kt`:

```kotlin
package com.nyota.tv.protection

import com.nyota.tv.protection.api.EnrolmentResult
import com.nyota.tv.protection.api.NyotaApi
import com.nyota.tv.protection.api.PairingCreated
import com.nyota.tv.protection.api.PairingPoll
import com.nyota.tv.protection.config.DeviceIdentityStore
import com.nyota.tv.protection.config.InMemorySecretStore
import com.nyota.tv.protection.config.SecureConfigStore
import com.nyota.tv.protection.model.PairingStatus
import com.nyota.tv.protection.model.TunnelConfig
import com.nyota.tv.protection.pairing.PairingCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCoordinatorTest {

    private val api = FakeApi()
    private val store = SecureConfigStore(InMemorySecretStore(), InMemoryCipher())
    private val done = java.util.concurrent.CountDownLatch(1)
    private var last = PairingStatus.IDLE
    private var enrolled: Boolean = false

    private fun coordinator() = PairingCoordinator(
        api = api,
        store = store,
        identity = DeviceIdentityStore(),
        onPairing = {
            last = it.status
            if (it.status == PairingStatus.DENIED) {
                done.countDown()
            }
        },
        onEnrolled = {
            enrolled = true
            done.countDown()
        },
        onError = { done.countDown() }
    )

    @Test
    fun approvedPairingRedeemsAndSavesConfig() {
        api.poll = PairingPoll.Approved("enrolment-token", 0)
        coordinator().start("Living Room", "0.2.0", "9")
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(PairingStatus.APPROVED, last)
        assertTrue(enrolled)
    }

    @Test
    fun deniedPairingStops() {
        api.poll = PairingPoll.Denied
        coordinator().start("Living Room", "0.2.0", "9")
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(PairingStatus.DENIED, last)
    }

    private class FakeApi : NyotaApi {
        var poll: PairingPoll = PairingPoll.Pending(System.currentTimeMillis() + 600_000)
        override fun requestPairing(
            displayName: String,
            publicKey: String,
            appVersion: String,
            androidVersion: String
        ) = PairingCreated("K7M4-P9Q2", "poll", System.currentTimeMillis() + 600_000)

        override fun pollPairing(code: String, pollToken: String) = poll

        override fun redeem(
            token: String,
            displayName: String,
            publicKey: String,
            appVersion: String,
            androidVersion: String
        ) = EnrolmentResult(
            "api-token",
            TunnelConfig(
                "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=",
                "nyota.tands.co.ke:51821",
                "10.67.0.2/32",
                "10.67.0.1",
                "10.67.0.1/32",
                25,
                1,
                "aggressive"
            )
        )

        override fun fetchConfig(apiToken: String) =
            redeem("", "", "", "", "").config

        override fun sendHeartbeat(apiToken: String, vpnState: String, dnsState: String) = 1
    }
}
```

`InMemorySecretStore` and `InMemoryCipher` are defined in `SecureConfigStoreTest.kt` in the same test source set.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests '*PairingCoordinatorTest'`
Expected: FAIL with unresolved references.

- [ ] **Step 3: Add pending model and store methods**

Create `PendingPairing.kt`:

```kotlin
package com.nyota.tv.protection.model

data class PendingPairing(
    val code: String,
    val pollToken: String,
    val privateKey: String,
    val displayName: String,
    val expiresAtMillis: Long
)
```

In `SecureConfigStore`, add a second encrypted preference key:

```kotlin
    fun savePending(value: PendingPairing) {
        val json = JSONObject()
            .put("code", value.code)
            .put("poll_token", value.pollToken)
            .put("private_key", value.privateKey)
            .put("display_name", value.displayName)
            .put("expires_at", value.expiresAtMillis)
        val encrypted = cipher.encrypt(json.toString().toByteArray(Charsets.UTF_8))
        store.write("pending", Base64.encodeToString(encrypted, Base64.NO_WRAP))
    }

    fun loadPending(): PendingPairing? = runCatching {
        val blob = store.read("pending") ?: return null
        val json = JSONObject(String(cipher.decrypt(Base64.decode(blob, Base64.NO_WRAP))))
        PendingPairing(
            json.getString("code"),
            json.getString("poll_token"),
            json.getString("private_key"),
            json.getString("display_name"),
            json.getLong("expires_at")
        )
    }.getOrElse {
        clearPending()
        null
    }

    fun clearPending() {
        store.write("pending", null)
    }
```

Also replace the `prefs.edit().putString("pending", ...)` line with
`store.write("pending", Base64.encodeToString(encrypted, Base64.NO_WRAP))`.

- [ ] **Step 4: Implement the coordinator**

Create `PairingCoordinator.kt`:

```kotlin
package com.nyota.tv.protection.pairing

import com.nyota.tv.BuildConfig
import com.nyota.tv.protection.api.ApiException
import com.nyota.tv.protection.api.NyotaApi
import com.nyota.tv.protection.api.PairingPoll
import com.nyota.tv.protection.config.DeviceIdentityStore
import com.nyota.tv.protection.config.SecureConfigStore
import com.nyota.tv.protection.model.ConfigValidator
import com.nyota.tv.protection.model.PairingSnapshot
import com.nyota.tv.protection.model.PairingStatus
import com.nyota.tv.protection.model.PendingPairing
import com.nyota.tv.protection.model.StoredProtection
import com.wireguard.crypto.Key
import com.wireguard.crypto.KeyPair
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class PairingCoordinator(
    private val api: NyotaApi,
    private val store: SecureConfigStore,
    private val identity: DeviceIdentityStore,
    private val onPairing: (PairingSnapshot) -> Unit,
    private val onEnrolled: (StoredProtection) -> Unit,
    private val onError: (String) -> Unit,
    private val pollMillis: Long = 3_000
) {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "nyota-pairing").apply { isDaemon = true }
    }
    private val cancelled = AtomicBoolean(false)

    fun start(displayName: String, appVersion: String, androidVersion: String) {
        cancelled.set(false)
        executor.execute {
            runCatching {
                onPairing(PairingSnapshot(status = PairingStatus.REQUESTING))
                val pair = identity.keyPair()
                val created = api.requestPairing(
                    displayName,
                    pair.publicKey.toBase64(),
                    appVersion,
                    androidVersion
                )
                val pending = PendingPairing(
                    created.code,
                    created.pollToken,
                    pair.privateKey.toBase64(),
                    displayName,
                    created.expiresAtMillis
                )
                store.savePending(pending)
                onPairing(PairingSnapshot(created.code, PairingStatus.WAITING_FOR_ADMIN, created.expiresAtMillis))
                poll(pending)
            }.onFailure { onError("Could not request a pairing code") }
        }
    }

    fun resume() {
        val pending = store.loadPending() ?: return
        if (pending.expiresAtMillis <= System.currentTimeMillis()) {
            store.clearPending()
            onPairing(PairingSnapshot(status = PairingStatus.EXPIRED))
            return
        }
        cancelled.set(false)
        executor.execute { poll(pending) }
    }

    fun cancel() {
        cancelled.set(true)
        store.clearPending()
        onPairing(PairingSnapshot(status = PairingStatus.IDLE))
    }

    private fun poll(pending: PendingPairing) {
        while (!cancelled.get() && System.currentTimeMillis() < pending.expiresAtMillis) {
            val polled = runCatching {
                api.pollPairing(pending.code, pending.pollToken)
            }
            if (polled.isFailure) {
                onPairing(PairingSnapshot(pending.code, PairingStatus.WAITING_FOR_ADMIN, pending.expiresAtMillis))
                Thread.sleep(pollMillis)
                continue
            }
            when (val result = polled.getOrThrow()) {
                is PairingPoll.Pending -> Unit
                is PairingPoll.Approved -> {
                    redeem(pending, result.token)
                    return
                }
                PairingPoll.Delivered -> {
                    store.clearPending()
                    onPairing(PairingSnapshot(status = PairingStatus.EXPIRED, detail = "Approval delivery expired"))
                    return
                }
                PairingPoll.Denied -> {
                    store.clearPending()
                    onPairing(PairingSnapshot(status = PairingStatus.DENIED))
                    return
                }
                PairingPoll.Expired -> {
                    store.clearPending()
                    onPairing(PairingSnapshot(status = PairingStatus.EXPIRED))
                    return
                }
            }
            Thread.sleep(pollMillis)
        }
        if (!cancelled.get()) {
            store.clearPending()
            onPairing(PairingSnapshot(status = PairingStatus.EXPIRED))
        }
    }

    private fun redeem(pending: PendingPairing, token: String) {
        runCatching {
            val keyPair = KeyPair(Key.fromBase64(pending.privateKey))
            val result = api.redeem(
                token,
                pending.displayName,
                keyPair.publicKey.toBase64(),
                BuildConfig.VERSION_NAME,
                android.os.Build.VERSION.RELEASE ?: "unknown"
            )
            val problem = ConfigValidator.validate(result.config)
            if (problem != null) throw IllegalStateException(problem)
            val stored = StoredProtection(
                apiToken = result.apiToken,
                privateKey = pending.privateKey,
                config = result.config,
                autoConnect = true
            )
            store.save(stored)
            store.clearPending()
            onPairing(PairingSnapshot(pending.code, PairingStatus.APPROVED, pending.expiresAtMillis))
            onEnrolled(stored)
        }.onFailure { onError("Could not complete enrolment") }
    }
}
```

The executor is daemon by default; keep it alive for the pairing attempt. The coordinator is held by `ProtectionManager` for the activity lifetime.

- [ ] **Step 5: Run tests**

Run: `./gradlew testDebugUnitTest --tests '*PairingCoordinatorTest' --tests '*SecureConfigStoreTest'`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/nyota/tv/protection/model/PendingPairing.kt app/src/main/java/com/nyota/tv/protection/config app/src/main/java/com/nyota/tv/protection/pairing app/src/test/java/com/nyota/tv/protection
git commit -m "feat: add TV-initiated pairing coordinator"
```

---

### Task 11: WireGuard manager, tunnel and DNS probe

**Files:**
- Create: `app/src/main/java/com/nyota/tv/protection/vpn/NyotaTunnel.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/vpn/ProtectionManager.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/vpn/DnsProbe.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/diagnostics/ProtectionDiagnostics.kt`
- Test: `app/src/test/java/com/nyota/tv/protection/DnsProbeTest.kt`

**Interfaces:**
- Produces: `ProtectionManager.snapshot()`, `addListener`, `removeListener`, `pair(...)`, `connect()`, `disconnect()`, `reset()`.
- Produces: `NyotaTunnel` naming the tunnel `nyota`.
- Produces: `DnsProbe.check(resolver): Boolean`.

- [ ] **Step 1: Write failing DNS probe tests**

Create `app/src/test/java/com/nyota/tv/protection/DnsProbeTest.kt`:

```kotlin
package com.nyota.tv.protection

import com.nyota.tv.protection.vpn.DnsProbe
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class DnsProbeTest {

    @Test
    fun validResponseIsReachable() {
        val socket = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val responder = Thread {
            val packet = DatagramPacket(ByteArray(512), 512)
            socket.receive(packet)
            val query = packet.data.copyOf(packet.length)
            val response = query.copyOf()
            response[2] = 0x81.toByte()
            response[3] = 0x80.toByte()
            socket.send(DatagramPacket(response, response.size, packet.socketAddress))
        }
        responder.start()
        assertTrue(DnsProbe.check("127.0.0.1", socket.localPort, timeoutMillis = 2_000))
        socket.close()
    }

    @Test
    fun timeoutIsUnreachable() {
        assertFalse(DnsProbe.check("127.0.0.1", 9, timeoutMillis = 200))
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests '*DnsProbeTest'`
Expected: FAIL with unresolved references.

- [ ] **Step 3: Implement the DNS probe**

Create `DnsProbe.kt`:

```kotlin
package com.nyota.tv.protection.vpn

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

object DnsProbe {
    fun check(resolver: String, port: Int = 53, timeoutMillis: Int = 3_000): Boolean {
        val id = (System.nanoTime() and 0xFFFF).toInt()
        val query = byteArrayOf(
            (id shr 8).toByte(), id.toByte(),
            0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            7, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(),
            'm'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
            3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0x00, 0x00, 0x01, 0x00, 0x01
        )
        return runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMillis
                val address = InetAddress.getByName(resolver)
                socket.send(DatagramPacket(query, query.size, address, port))
                val response = ByteArray(512)
                val packet = DatagramPacket(response, response.size)
                socket.receive(packet)
                packet.length >= 12 &&
                    response[0] == query[0] &&
                    response[1] == query[1] &&
                    (response[2].toInt() and 0x80) != 0
            }
        }.getOrDefault(false)
    }
}
```

- [ ] **Step 4: Implement tunnel and manager**

Create `NyotaTunnel.kt`:

```kotlin
package com.nyota.tv.protection.vpn

import com.wireguard.android.backend.Tunnel

class NyotaTunnel(
    private val onState: (Tunnel.State) -> Unit = {}
) : Tunnel {
    override fun getName(): String = "nyota"
    override fun onStateChange(newState: Tunnel.State) = onState(newState)
}
```

Create `ProtectionManager.kt`:

```kotlin
package com.nyota.tv.protection.vpn

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.nyota.tv.BuildConfig
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.api.ApiException
import com.nyota.tv.protection.api.NyotaApi
import com.nyota.tv.protection.api.NyotaControlClient
import com.nyota.tv.protection.config.DeviceIdentityStore
import com.nyota.tv.protection.config.SecureConfigStore
import com.nyota.tv.protection.model.ConfigValidator
import com.nyota.tv.protection.model.PairingSnapshot
import com.nyota.tv.protection.model.StoredProtection
import com.nyota.tv.protection.model.TunnelConfig
import com.nyota.tv.protection.pairing.PairingCoordinator
import com.wireguard.android.backend.Backend
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import com.wireguard.config.InetEndpoint
import com.wireguard.config.InetNetwork
import com.wireguard.crypto.Key
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

class ProtectionManager(context: Context) {
    private val appContext = context.applicationContext
    private val store = SecureConfigStore(appContext)
    private val identity = DeviceIdentityStore()
    val api: NyotaApi = NyotaControlClient(BuildConfig.NYOTA_API_BASE_URL)
    private val backend: Backend by lazy { GoBackend(appContext) }
    private val tunnel = NyotaTunnel { refreshState() }
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val listeners = CopyOnWriteArrayList<(ProtectionSnapshot) -> Unit>()
    private var pairingSnapshot = PairingSnapshot()
    private var snapshot = ProtectionSnapshot()

    val coordinator = PairingCoordinator(
        api, store, identity,
        onPairing = {
            pairingSnapshot = it
            publish(snapshot)
        },
        onEnrolled = {
            publish(ProtectionSnapshot(tunnel = ProtectionState.DISCONNECTED, backend = ProtectionState.CONNECTED))
        },
        onError = { detail ->
            publish(snapshot.copy(tunnel = ProtectionState.ERROR, detail = detail))
        }
    )

    fun snapshot(): ProtectionSnapshot = snapshot
    fun pairing(): PairingSnapshot = pairingSnapshot
    fun addListener(listener: (ProtectionSnapshot) -> Unit) = listeners.add(listener).also {
        listener(snapshot)
    }
    fun removeListener(listener: (ProtectionSnapshot) -> Unit) {
        listeners.remove(listener)
    }

    fun registerAlwaysOnCallback() {
        GoBackend.setAlwaysOnCallback {
            ProtectionService.start(appContext)
        }
    }

    fun pair(displayName: String) = coordinator.start(
        displayName, BuildConfig.VERSION_NAME, android.os.Build.VERSION.RELEASE ?: "unknown"
    )

    fun resumePairing() = coordinator.resume()
    fun cancelPairing() = coordinator.cancel()

    fun connect() {
        val stored = store.load() ?: run {
            publish(ProtectionSnapshot(tunnel = ProtectionState.NOT_CONFIGURED))
            return
        }
        store.save(stored.copy(autoConnect = true))
        val problem = ConfigValidator.validate(stored.config)
        if (problem != null) {
            publish(ProtectionSnapshot(ProtectionState.ERROR, ProtectionState.NOT_CONFIGURED, ProtectionState.ERROR, problem))
            return
        }
        publish(snapshot.copy(tunnel = ProtectionState.CONNECTING, detail = null))
        executor.execute {
            runCatching {
                backend.setState(tunnel, Tunnel.State.UP, buildConfig(stored))
                waitForHandshake(stored.config)
            }.onFailure { error ->
                val detail = when ((error as? BackendException)?.reason) {
                    BackendException.Reason.VPN_NOT_AUTHORIZED -> "VPN permission is required"
                    BackendException.Reason.UNABLE_TO_START_VPN -> "Another VPN is active"
                    else -> "Could not start the tunnel"
                }
                publish(snapshot.copy(
                    tunnel = if ((error as? BackendException)?.reason == BackendException.Reason.VPN_NOT_AUTHORIZED)
                        ProtectionState.PERMISSION_REQUIRED
                    else if ((error as? BackendException)?.reason == BackendException.Reason.UNABLE_TO_START_VPN)
                        ProtectionState.VPN_CONFLICT
                    else ProtectionState.ERROR,
                    detail = detail
                ))
            }
        }
    }

    fun disconnect() {
        store.load()?.let { store.save(it.copy(autoConnect = false)) }
        executor.execute {
            runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
            publish(snapshot.copy(tunnel = ProtectionState.DISCONNECTED, dns = ProtectionState.DISCONNECTED))
        }
    }

    fun reset() {
        disconnect()
        store.clear()
        store.clearPending()
        identity.clear()
        publish(ProtectionSnapshot())
    }

    fun syncConfig() {
        val stored = store.load() ?: return
        executor.execute {
            runCatching { api.fetchConfig(stored.apiToken) }
                .onSuccess { fresh ->
                    if (fresh.configVersion != stored.config.configVersion) {
                        val problem = ConfigValidator.validate(fresh)
                        if (problem == null) {
                            store.save(stored.copy(config = fresh))
                            disconnect()
                            connect()
                        }
                    }
                    publish(snapshot.copy(backend = ProtectionState.CONNECTED))
                }
                .onFailure { error ->
                    if (error is ApiException.Unauthorized) {
                        runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
                        store.load()?.let { store.save(it.copy(autoConnect = false)) }
                    }
                    publish(snapshot.copy(
                        backend = if (error is ApiException.Unauthorized)
                            ProtectionState.REVOKED else ProtectionState.ERROR,
                        tunnel = if (error is ApiException.Unauthorized)
                            ProtectionState.REVOKED else snapshot.tunnel,
                        detail = if (error is ApiException.Unauthorized) "Device revoked" else "Backend unavailable"
                    ))
                }
        }
    }

    private fun buildConfig(stored: StoredProtection): Config = Config.Builder()
        .setInterface(
            Interface.Builder()
                .addAddress(InetNetwork.parse(stored.config.address))
                .addDnsServer(InetAddress.getByName(stored.config.dns))
                .parsePrivateKey(stored.privateKey)
                .build()
        )
        .addPeer(
            Peer.Builder()
                .addAllowedIp(InetNetwork.parse(stored.config.allowedIps))
                .setEndpoint(InetEndpoint.parse(stored.config.endpoint))
                .parsePublicKey(stored.config.serverPublicKey)
                .setPersistentKeepalive(stored.config.persistentKeepalive)
                .build()
        )
        .build()

    private fun waitForHandshake(config: TunnelConfig) {
        repeat(20) {
            val peer = runCatching {
                backend.getStatistics(tunnel).peer(Key.fromBase64(config.serverPublicKey))
            }.getOrNull()
            val handshake = peer?.latestHandshakeEpochMillis() ?: 0L
            if (handshake > 0 && System.currentTimeMillis() - handshake < 180_000) {
                val dnsOk = DnsProbe.check(config.dns)
                publish(snapshot.copy(
                    tunnel = ProtectionState.CONNECTED,
                    dns = if (dnsOk) ProtectionState.CONNECTED else ProtectionState.ERROR,
                    backend = ProtectionState.CONNECTED,
                    detail = if (dnsOk) null else "DNS check failed",
                    lastHandshakeMillis = handshake,
                    configVersion = config.configVersion,
                    policy = config.policy,
                    assignedAddress = config.address,
                    endpoint = config.endpoint
                ))
                return
            }
            Thread.sleep(1_000)
        }
        publish(snapshot.copy(tunnel = ProtectionState.ERROR, detail = "Tunnel handshake timed out"))
    }

    private fun refreshState() {
        val stored = store.load()
        if (stored == null) {
            publish(ProtectionSnapshot())
            return
        }
        val state = runCatching { backend.getState(tunnel) }.getOrDefault(Tunnel.State.DOWN)
        publish(snapshot.copy(
            tunnel = if (state == Tunnel.State.UP) ProtectionState.CONNECTED else ProtectionState.DISCONNECTED,
            configVersion = stored.config.configVersion,
            policy = stored.config.policy,
            assignedAddress = stored.config.address,
            endpoint = stored.config.endpoint
        ))
    }

    private fun publish(next: ProtectionSnapshot) {
        snapshot = next.copy(
            lastUpdatedMillis = System.currentTimeMillis(),
            pairing = pairingSnapshot
        )
        handler.post { listeners.forEach { it(snapshot) } }
    }
}
```

Create `ProtectionDiagnostics.kt`:

```kotlin
package com.nyota.tv.protection.diagnostics

import com.nyota.tv.protection.ProtectionSnapshot

object ProtectionDiagnostics {
    fun lines(snapshot: ProtectionSnapshot): List<String> = listOfNotNull(
        "Tunnel: ${snapshot.tunnel.label}",
        "DNS: ${snapshot.dns.label}",
        "Backend: ${snapshot.backend.label}",
        snapshot.assignedAddress?.let { "Address: $it" },
        snapshot.endpoint?.let { "Endpoint: $it" },
        snapshot.policy?.let { "Policy: $it" },
        snapshot.configVersion?.let { "Config version: $it" }
    )
}
```

No private key, API token or poll token is accepted by this method.

- [ ] **Step 5: Run unit tests**

Run: `./gradlew testDebugUnitTest --tests '*DnsProbeTest'`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/nyota/tv/protection/vpn app/src/main/java/com/nyota/tv/protection/diagnostics app/src/test/java/com/nyota/tv/protection/DnsProbeTest.kt
git commit -m "feat: add WireGuard manager and DNS probe"
```

---

### Task 12: Foreground protection service, network recovery and boot receiver

**Files:**
- Create: `app/src/main/java/com/nyota/tv/protection/vpn/ProtectionService.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/vpn/BootReceiver.kt`
- Test: `app/src/androidTest/java/com/nyota/tv/ProtectionServiceTest.kt`

**Interfaces:**
- Produces: `ProtectionService.start(context)`, `ProtectionService.stop(context)`.
- Produces actions `ACTION_CONNECT`, `ACTION_DISCONNECT`, `ACTION_RECONNECT`, `ACTION_SYNC`.
- Consumes: `ProtectionManager`, `SecureConfigStore`.

- [ ] **Step 1: Write the failing instrumentation test**

Create `app/src/androidTest/java/com/nyota/tv/ProtectionServiceTest.kt`:

```kotlin
package com.nyota.tv

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nyota.tv.protection.vpn.ProtectionService
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProtectionServiceTest {
    @Test
    fun serviceIntentTargetsProtectionService() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, ProtectionService::class.java)
            .setAction(ProtectionService.ACTION_SYNC)
        assertNotNull(intent)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew connectedDebugAndroidTest --tests '*ProtectionServiceTest'`
Expected: FAIL with unresolved reference.

- [ ] **Step 3: Implement the service**

Create `ProtectionService.kt`:

```kotlin
package com.nyota.tv.protection.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.nyota.tv.MainActivity
import com.nyota.tv.NyotaApplication
import com.nyota.tv.R
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.api.ApiException
import com.nyota.tv.protection.config.SecureConfigStore
import java.util.concurrent.Executors

class ProtectionService : Service() {
    private val manager by lazy { (application as NyotaApplication).protectionManager }
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var connectivity: ConnectivityManager
    private var callback: ConnectivityManager.NetworkCallback? = null
    private val stateListener: (ProtectionSnapshot) -> Unit = { snapshot ->
        handler.post { updateNotification(snapshot) }
    }

    override fun onCreate() {
        super.onCreate()
        connectivity = getSystemService(ConnectivityManager::class.java)
        manager.addListener(stateListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                manager.disconnect()
                handler.postDelayed({ stopSelf() }, 1_000)
            }
            ACTION_SYNC -> executor.execute { manager.syncConfig() }
            ACTION_RECONNECT, ACTION_CONNECT, null -> {
                registerNetworkCallback()
                executor.execute { manager.connect() }
            }
        }
        scheduleHeartbeat()
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    "Nyota protection",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, ProtectionService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Nyota protection")
            .setContentText("DNS filtering is starting")
            .setContentIntent(open)
            .addAction(0, "Disconnect", stop)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(snapshot: ProtectionSnapshot) {
        if (snapshot.tunnel == ProtectionState.NOT_CONFIGURED) return
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, ProtectionService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Nyota protection")
            .setContentText("${snapshot.tunnel.label} · DNS ${snapshot.dns.label}")
            .setContentIntent(open)
            .addAction(0, "Disconnect", stop)
            .setOngoing(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun registerNetworkCallback() {
        if (callback != null) return
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                executor.execute {
                    val stored = SecureConfigStore(this@ProtectionService).load()
                    if (stored?.autoConnect == true) {
                        Thread.sleep(2_000)
                        manager.connect()
                    }
                }
            }
        }
        callback = networkCallback
        connectivity.registerDefaultNetworkCallback(networkCallback)
    }

    private fun scheduleHeartbeat() {
        handler.removeCallbacksAndMessages(null)
        val tick = object : Runnable {
            override fun run() {
                executor.execute {
                    val stored = SecureConfigStore(this@ProtectionService).load()
                        ?: return@execute
                    val current = manager.snapshot()
                    runCatching {
                        val version = manager.api.sendHeartbeat(
                            stored.apiToken,
                            current.tunnel.name,
                            current.dns.name
                        )
                        if (version != stored.config.configVersion) {
                            manager.syncConfig()
                        }
                    }.onFailure { error ->
                        if (error is ApiException.Unauthorized) manager.syncConfig()
                    }
                }
                handler.postDelayed(this, 60_000)
            }
        }
        handler.post(tick)
    }

    override fun onDestroy() {
        manager.removeListener(stateListener)
        callback?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
        callback = null
        handler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_CONNECT = "com.nyota.tv.protection.CONNECT"
        const val ACTION_DISCONNECT = "com.nyota.tv.protection.DISCONNECT"
        const val ACTION_RECONNECT = "com.nyota.tv.protection.RECONNECT"
        const val ACTION_SYNC = "com.nyota.tv.protection.SYNC"
        private const val CHANNEL = "nyota_protection"
        private const val NOTIFICATION_ID = 4101

        fun start(context: Context) {
            val intent = Intent(context, ProtectionService::class.java)
                .setAction(ACTION_CONNECT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ProtectionService::class.java).setAction(ACTION_DISCONNECT)
            )
        }
    }
}
```

Create `BootReceiver.kt`:

```kotlin
package com.nyota.tv.protection.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nyota.tv.protection.config.SecureConfigStore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val stored = SecureConfigStore(context).load() ?: return
        if (!stored.autoConnect) return
        runCatching { ProtectionService.start(context) }
    }
}
```

The service notification text is deliberately static; the state itself is shown in the app. Do not put endpoint, address, token or key material in the notification.

- [ ] **Step 4: Build and run the instrumentation test**

Run:
```bash
./gradlew :app:assembleDebug
./gradlew connectedDebugAndroidTest --tests '*ProtectionServiceTest'
```
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nyota/tv/protection/vpn/ProtectionService.kt app/src/main/java/com/nyota/tv/protection/vpn/BootReceiver.kt app/src/androidTest/java/com/nyota/tv/ProtectionServiceTest.kt app/src/main/AndroidManifest.xml
git commit -m "feat: add protection foreground service and boot recovery"
```

---

### Task 13: Protection screen with pairing and live controls

**Files:**
- Modify: `app/src/main/res/values/ids.xml`
- Modify: `app/src/main/java/com/nyota/tv/ui/screens/ProtectionScreenView.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/ProtectionActions.kt`
- Modify: `app/src/androidTest/java/com/nyota/tv/ProtectionScreenTest.kt`
- Test: `app/src/androidTest/java/com/nyota/tv/ProtectionScreenTest.kt`

**Interfaces:**
- Produces: `ProtectionActions` with `pair`, `cancelPairing`, `allowVpn`, `connect`, `disconnect`, `retry`, `reset`, `backHome`.
- Consumes: `ProtectionSnapshot`, including `pairing: PairingSnapshot`.

- [ ] **Step 1: Add IDs**

Add to `app/src/main/res/values/ids.xml`:

```xml
    <item name="protection_pair_status" type="id" />
    <item name="protection_code_text" type="id" />
    <item name="protection_cancel_pairing" type="id" />
    <item name="protection_allow_vpn" type="id" />
    <item name="protection_connect" type="id" />
    <item name="protection_disconnect" type="id" />
    <item name="protection_retry" type="id" />
    <item name="protection_reset" type="id" />
    <item name="protection_detail" type="id" />
```

- [ ] **Step 2: Write the failing UI tests**

Replace `ProtectionScreenTest` with tests for not configured, pairing code, and connected state. Use a fake `ProtectionSnapshot` and call `bind` directly:

```kotlin
package com.nyota.tv

import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.model.PairingSnapshot
import com.nyota.tv.protection.model.PairingStatus
import com.nyota.tv.ui.screens.ProtectionScreenView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProtectionScreenTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun screen() = ProtectionScreenView(
        context,
        object : com.nyota.tv.protection.ProtectionActions {
            override fun pair() = Unit
            override fun cancelPairing() = Unit
            override fun allowVpn() = Unit
            override fun connect() = Unit
            override fun disconnect() = Unit
            override fun retry() = Unit
            override fun reset() = Unit
            override fun backHome() = Unit
        }
    )

    @Test
    fun notConfiguredShowsPairButton() {
        val view = screen()
        view.bind(ProtectionSnapshot())
        assertEquals("Not configured", view.findViewById<TextView>(R.id.protection_tunnel_status).text)
        assertTrue(view.findViewById<Button>(R.id.protection_setup_button).isEnabled)
    }

    @Test
    fun waitingPairingShowsCode() {
        val view = screen()
        view.bind(
            ProtectionSnapshot(
                pairing = PairingSnapshot("K7M4-P9Q2", PairingStatus.WAITING_FOR_ADMIN)
            )
        )
        assertEquals("K7M4-P9Q2", view.findViewById<TextView>(R.id.protection_code_text).text)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.protection_cancel_pairing).visibility)
    }

    @Test
    fun connectedSnapshotNeverHidesDnsFailure() {
        val view = screen()
        view.bind(
            ProtectionSnapshot(
                tunnel = ProtectionState.CONNECTED,
                dns = ProtectionState.ERROR,
                backend = ProtectionState.CONNECTED,
                detail = "DNS check failed"
            )
        )
        assertEquals("Connected", view.findViewById<TextView>(R.id.protection_tunnel_status).text)
        assertEquals("Error", view.findViewById<TextView>(R.id.protection_dns_status).text)
        assertEquals("DNS check failed", view.findViewById<TextView>(R.id.protection_detail).text)
        assertFalse(view.findViewById<View>(R.id.protection_disconnect).visibility == View.GONE)
    }
}
```

- [ ] **Step 3: Run tests to verify they fail**

Run: `./gradlew connectedDebugAndroidTest --tests '*ProtectionScreenTest'`
Expected: FAIL with unresolved references.

- [ ] **Step 4: Replace the screen**

Implement `ProtectionScreenView` with the existing layout helpers and these controls:

- `protection_setup_button`: text `Pair this TV`, enabled when `tunnel == NOT_CONFIGURED && pairing.status == IDLE`.
- `protection_code_text`: monospace 28sp, visible when pairing is `WAITING_FOR_ADMIN`.
- `protection_pair_status`: “Waiting for an administrator”.
- `protection_cancel_pairing`: calls `cancelPairing`.
- `protection_allow_vpn`: visible when tunnel is `PERMISSION_REQUIRED`; calls `allowVpn`.
- `protection_connect`: visible when configured and disconnected/error; calls `connect`.
- `protection_disconnect`: visible when connecting/connected/reconnecting; calls `disconnect`.
- `protection_retry`: visible on error/conflict; calls `retry`.
- `protection_reset`: visible on revoked/error; calls `reset`.
- `protection_detail`: safe detail text; never keys or tokens.
- Status rows keep `protection_tunnel_status`, `protection_dns_status`, `protection_backend_status`.

`bind` must update visibility on every call; it must not create duplicate views. Use a `configured` check from `snapshot.tunnel != NOT_CONFIGURED || snapshot.backend != NOT_CONFIGURED`.

Replace the class body with this structure, keeping the existing `title`, `heading`, `body`, `bullet`, `statusRow`, `statusValue`, `matchWrap`, `wrapWrap` and `dp` helpers:

```kotlin
class ProtectionScreenView(
    context: Context,
    private val actions: ProtectionActions
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val tunnelStatus = statusValue(R.id.protection_tunnel_status)
    private val dnsStatus = statusValue(R.id.protection_dns_status)
    private val backendStatus = statusValue(R.id.protection_backend_status)
    private val detail = TextView(context).apply {
        id = R.id.protection_detail
        textSize = 13f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }
    private val code = TextView(context).apply {
        id = R.id.protection_code_text
        textSize = 28f
        typeface = Typeface.MONOSPACE
        setTextColor(context.getColor(R.color.nyota_accent))
        gravity = Gravity.CENTER_HORIZONTAL
    }
    private val pairStatus = TextView(context).apply {
        id = R.id.protection_pair_status
        textSize = 14f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }
    private val pairButton = button(R.id.protection_setup_button, "Pair this TV") { actions.pair() }
    private val cancelPair = button(R.id.protection_cancel_pairing, "Cancel") { actions.cancelPairing() }
    private val allowVpn = button(R.id.protection_allow_vpn, "Allow VPN") { actions.allowVpn() }
    private val connect = button(R.id.protection_connect, "Connect") { actions.connect() }
    private val disconnect = button(R.id.protection_disconnect, "Disconnect") { actions.disconnect() }
    private val retry = button(R.id.protection_retry, "Retry") { actions.retry() }
    private val reset = button(R.id.protection_reset, "Reset protection") { actions.reset() }
    private val back = button(R.id.protection_back_home, "Back to Home") { actions.backHome() }

    init {
        isFillViewport = false
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        content.addView(title("Protection", 30f), matchWrap(top = dp(4)))
        content.addView(body("DNS filtering through Nyota Control over a WireGuard tunnel."), matchWrap(top = dp(8)))
        content.addView(statusRow("VPN tunnel", tunnelStatus), matchWrap(top = dp(18)))
        content.addView(statusRow("DNS filtering", dnsStatus), matchWrap(top = dp(8)))
        content.addView(statusRow("Nyota Control backend", backendStatus), matchWrap(top = dp(8)))
        content.addView(detail, matchWrap(top = dp(10)))
        content.addView(pairButton, wrapWrap(top = dp(18)))
        content.addView(code, matchWrap(top = dp(12)))
        content.addView(pairStatus, matchWrap(top = dp(4)))
        content.addView(cancelPair, wrapWrap(top = dp(8)))
        content.addView(allowVpn, wrapWrap(top = dp(8)))
        content.addView(connect, wrapWrap(top = dp(8)))
        content.addView(disconnect, wrapWrap(top = dp(8)))
        content.addView(retry, wrapWrap(top = dp(8)))
        content.addView(reset, wrapWrap(top = dp(8)))
        content.addView(back, wrapWrap(top = dp(22)))
    }

    fun bind(snapshot: ProtectionSnapshot) {
        tunnelStatus.text = snapshot.tunnel.label
        dnsStatus.text = snapshot.dns.label
        backendStatus.text = snapshot.backend.label
        detail.text = snapshot.detail.orEmpty()
        detail.visibility = if (snapshot.detail == null) View.GONE else View.VISIBLE
        val pairing = snapshot.pairing
        val waiting = pairing.status == PairingStatus.WAITING_FOR_ADMIN
        code.text = pairing.code.orEmpty()
        code.visibility = if (waiting) View.VISIBLE else View.GONE
        pairStatus.text = when (pairing.status) {
            PairingStatus.REQUESTING -> "Requesting a code…"
            PairingStatus.WAITING_FOR_ADMIN -> "Waiting for an administrator"
            PairingStatus.DENIED -> "Pairing was denied"
            PairingStatus.EXPIRED -> "Pairing expired"
            PairingStatus.ERROR -> pairing.detail ?: "Pairing failed"
            else -> ""
        }
        pairStatus.visibility = if (pairStatus.text.isBlank()) View.GONE else View.VISIBLE
        cancelPair.visibility = if (waiting) View.VISIBLE else View.GONE
        pairButton.isEnabled = snapshot.tunnel == ProtectionState.NOT_CONFIGURED &&
            pairing.status == PairingStatus.IDLE
        val configured = snapshot.tunnel != ProtectionState.NOT_CONFIGURED ||
            snapshot.backend != ProtectionState.NOT_CONFIGURED
        allowVpn.visibility = if (snapshot.tunnel == ProtectionState.PERMISSION_REQUIRED) View.VISIBLE else View.GONE
        connect.visibility = if (configured && snapshot.tunnel in setOf(
                ProtectionState.DISCONNECTED, ProtectionState.ERROR, ProtectionState.REVOKED
            )) View.VISIBLE else View.GONE
        disconnect.visibility = if (snapshot.tunnel in setOf(
                ProtectionState.CONNECTING, ProtectionState.CONNECTED, ProtectionState.RECONNECTING
            )) View.VISIBLE else View.GONE
        retry.visibility = if (snapshot.tunnel == ProtectionState.ERROR ||
            snapshot.tunnel == ProtectionState.VPN_CONFLICT) View.VISIBLE else View.GONE
        reset.visibility = if (snapshot.tunnel == ProtectionState.REVOKED ||
            snapshot.tunnel == ProtectionState.ERROR) View.VISIBLE else View.GONE
    }

    private fun button(id: Int, label: String, action: () -> Unit) = Button(context).apply {
        this.id = id
        text = label
        isFocusable = true
        setOnClickListener { action() }
    }

    override val root: View get() = this
    override fun focusFirst() {
        back.requestFocus()
    }
}
```

The status detail must be a fixed safe string from the state machine; do not append exception messages or request bodies.

- [ ] **Step 5: Add the actions interface**

Create `ProtectionActions.kt`:

```kotlin
package com.nyota.tv.protection

interface ProtectionActions {
    fun pair()
    fun cancelPairing()
    fun allowVpn()
    fun connect()
    fun disconnect()
    fun retry()
    fun reset()
    fun backHome()
}
```

- [ ] **Step 6: Run tests**

Run: `./gradlew connectedDebugAndroidTest --tests '*ProtectionScreenTest'`
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/res/values/ids.xml app/src/main/java/com/nyota/tv/protection/ProtectionActions.kt app/src/main/java/com/nyota/tv/ui/screens/ProtectionScreenView.kt app/src/androidTest/java/com/nyota/tv/ProtectionScreenTest.kt
git commit -m "feat: add pairing and live protection UI"
```

---

### Task 14: MainActivity integration, VPN consent and status bar

**Files:**
- Modify: `app/src/main/java/com/nyota/tv/MainActivity.kt`
- Modify: `app/src/main/java/com/nyota/tv/ui/StatusBarView.kt`
- Modify: `app/src/main/java/com/nyota/tv/ui/screens/HomeScreenView.kt`
- Test: `app/src/androidTest/java/com/nyota/tv/MainActivityTest.kt`
- Test: `app/src/androidTest/java/com/nyota/tv/ProtectionScreenTest.kt`

**Interfaces:**
- Consumes: `NyotaApplication.protectionManager`, `ProtectionActions`, `ProtectionService`.
- Produces: VPN consent result handling and notification permission request.

- [ ] **Step 1: Write the failing integration test**

Update `MainActivityTest` to assert the real manager starts in `Not configured` and that the Home status shows the same label:

```kotlin
    @Test
    fun shellShowsProtectionSnapshot() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertTrue(
                    activity.findViewById<TextView>(R.id.status_protection)
                        .text.toString().contains("Not configured")
                )
                assertTrue(
                    activity.findViewById<TextView>(R.id.home_protection_status)
                        .text.toString().contains("Not configured")
                )
            }
        }
    }
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew connectedDebugAndroidTest --tests '*MainActivityTest'`
Expected: FAIL or compile failure until the manager is wired.

- [ ] **Step 3: Wire the manager**

In `MainActivity`:

```kotlin
    private lateinit var protectionManager: ProtectionManager
    private val requestVpn = 7001
    private val requestNotifications = 7002
    private val protectionListener: (ProtectionSnapshot) -> Unit = { refreshProtection(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        // after super.onCreate
        protectionManager = (application as NyotaApplication).protectionManager
        // existing setup...
        protectionManager.resumePairing()
    }

    override fun onResume() {
        super.onResume()
        protectionManager.addListener(protectionListener)
        // existing...
    }

    override fun onPause() {
        protectionManager.removeListener(protectionListener)
        // existing...
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestVpn) {
            if (resultCode == RESULT_OK) {
                ProtectionService.start(this)
            } else {
                refreshProtection(protectionManager.snapshot().copy(
                    tunnel = ProtectionState.PERMISSION_REQUIRED,
                    detail = "VPN permission was not granted"
                ))
            }
        }
    }
```

Implement `ProtectionActions` on the activity:

```kotlin
    private val actions = object : ProtectionActions {
        override fun pair() {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(
                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                    requestNotifications
                )
            }
            protectionManager.pair("Nyota TV")
        }

        override fun cancelPairing() = protectionManager.cancelPairing()
        override fun allowVpn() {
            val intent = android.net.VpnService.prepare(this@MainActivity)
            if (intent != null) startActivityForResult(intent, requestVpn)
            else ProtectionService.start(this@MainActivity)
        }
        override fun connect() {
            if (android.net.VpnService.prepare(this@MainActivity) != null) {
                allowVpn()
            } else {
                ProtectionService.start(this@MainActivity)
            }
        }
        override fun disconnect() = ProtectionService.stop(this@MainActivity)
        override fun retry() = connect()
        override fun reset() {
            protectionManager.reset()
            ProtectionService.stop(this@MainActivity)
        }
        override fun backHome() = showSection(Section.HOME, focus = true)
    }
```

Create `ProtectionScreenView(this, actions)` in `createSection`. Replace `refreshData` protection portion with `refreshProtection(protectionManager.snapshot())`; `refreshProtection` updates status bar, home screen and protection screen.

- [ ] **Step 4: Update status bar and Home**

`StatusBarView.setProtection` keeps `● ${snapshot.tunnel.label}` but use `REVOKED` when set. `HomeScreenView` uses `snapshot.tunnel.label` for `home_protection_status`; keep its existing button opening Protection.

- [ ] **Step 5: Run integration tests**

Run:
```bash
./gradlew connectedDebugAndroidTest --tests '*MainActivityTest' --tests '*ProtectionScreenTest'
```
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/nyota/tv/MainActivity.kt app/src/main/java/com/nyota/tv/ui/StatusBarView.kt app/src/main/java/com/nyota/tv/ui/screens/HomeScreenView.kt app/src/androidTest/java/com/nyota/tv
git commit -m "feat: wire protection states into the launcher"
```

---

### Task 15: Documentation, build and device acceptance

**Files:**
- Modify: `README.md`
- Create: `docs/nyota-protect-runbook.md`
- Test: manual device acceptance

**Interfaces:**
- Produces: documented pairing, install, rollback and acceptance procedure.

- [ ] **Step 1: Write the runbook**

Create `docs/nyota-protect-runbook.md` with:

```markdown
# Nyota Protect Runbook

## Build

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Pair a TV

1. Open Nyota TV → Protection → Pair this TV.
2. Read the code on the TV.
3. In the admin Devices page, match the code and choose Authorize.
4. On the TV, allow VPN permission when prompted.
5. Confirm the Protection screen says Connected and DNS filtering Connected.

## Verify DNS-only routing

```bash
adb shell dumpsys connectivity | grep -i vpn
adb shell ping -c 1 10.67.0.1
```

A DNS query for a blocked domain should return `0.0.0.0`; ordinary HTTP
traffic must not use the VPS.

## Recover

- Permission denied: open Protection → Allow VPN.
- Another VPN: disable it, then Retry.
- Backend unavailable: the tunnel stays up; backend shows Error.
- Revoked: Reset protection and pair again.
- Tunnel stuck: Disconnect, then Connect; inspect `adb logcat` without
  printing keys or tokens.

## Rollback

Uninstall the APK or use Reset protection. Server-side, revoke the device in
the admin UI; this removes the peer and invalidates credentials.
```

- [ ] **Step 2: Run all automated tests**

Run:
```bash
cd backend && uv run pytest
cd ..
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest
```
Expected: all pass.

- [ ] **Step 3: Run the real-device acceptance checklist**

Use the fourteen checks in the spec. Record results in `docs/nyota-protect-runbook.md` under a `## Acceptance results` section, including date, device, Android version and pass/fail. Do not record keys, tokens or full configs.

- [ ] **Step 4: Build and install the debug APK**

Run:
```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Expected: install succeeds on the Mi TV Stick.

- [ ] **Step 5: Commit**

```bash
git add README.md docs/nyota-protect-runbook.md
git commit -m "docs: add Nyota Protect runbook and acceptance procedure"
```







