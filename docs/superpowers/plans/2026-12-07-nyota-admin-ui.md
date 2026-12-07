# Nyota Admin UI Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add the private Nyota Admin web UI with TOTP MFA, owner/admin user management, allowlist and system-health APIs, and an owner-only 24-hour query view.

**Architecture:** Server-rendered Jinja2 pages under `/admin`, reusing the existing admin session/CSRF model. HTMX is vendored and enhances selected actions; ordinary forms remain the baseline. New backend tables/services cover MFA, admin users, allowlist, system metrics and query-log settings, with AdGuard write/query interfaces and fakes.

**Tech Stack:** FastAPI, Jinja2, python-multipart, SQLAlchemy 2.x, Alembic, SQLite, pyotp, cryptography/Fernet, segno, vendored HTMX, pytest/httpx.

## Global Constraints

- Python 3.12, `uv`; commit `pyproject.toml` and `uv.lock`.
- New dependencies: `jinja2`, `python-multipart`, `pyotp`, `cryptography`, `segno`.
- Hostname/path: `https://nyota.tands.co.ke/admin`; API stays `/api/v1`.
- Distribution is sideload-only; **no Google Play**, Play App Signing or AAB publishing.
- Existing `production server` services must not be changed; no VPS deployment in this plan.
- Live AdGuard writes and live query data arrive in sub-project 4; this plan uses interfaces/fakes.
- Query view disabled by default, owner-only, 24-hour cap, no Nyota persistence.
- TOTP MFA applies to admin login only; device bearer credentials are unchanged.
- No inline scripts or CDN assets; CSP `default-src 'self'`; HTMX vendored with `allowEval=false`.
- Run `cd backend && uv run pytest` before every commit.
- Commit after each task. Do not amend earlier commits.

## File Structure

```text
backend/
├── pyproject.toml
├── src/nyota_control/
│   ├── config.py                     + mfa_encryption_key
│   ├── main.py                       + admin UI/static, new routers
│   ├── db/models.py                  + MFA/admin/allowlist/query-log models
│   ├── api/admin/
│   │   ├── auth.py                   + MFA challenge/verify
│   │   ├── users.py                  owner-only user management
│   │   ├── allowlist.py
│   │   ├── system.py
│   │   ├── query_log.py
│   │   └── devices.py                + peer_present
│   ├── admin/
│   │   ├── routes.py                 dashboard pages
│   │   ├── auth.py                   page login/logout/password/MFA
│   │   ├── csrf.py                   form CSRF dependency
│   │   ├── page_auth.py              page redirect/owner dependencies
│   │   └── templates.py              Jinja2 environment
│   ├── services/
│   │   ├── mfa.py
│   │   ├── admin_users.py
│   │   ├── allowlist.py
│   │   ├── system_status.py
│   │   └── query_log.py
│   ├── adguard/
│   │   ├── base.py                   + write/query methods
│   │   └── fake.py
│   ├── templates/admin/              base + page/partial templates
│   └── static/admin/                 admin.css + htmx.min.js
├── alembic/versions/                 new migration
└── tests/
    ├── unit/
    └── integration/
```

---

### Task 1: Dependencies, settings and data-model additions

**Files:**
- Modify: `backend/pyproject.toml`
- Modify: `backend/src/nyota_control/config.py`
- Modify: `backend/src/nyota_control/db/models.py`
- Create: `backend/alembic/versions/<generated>_admin_ui.py`
- Modify: `backend/tests/conftest.py`
- Test: `backend/tests/integration/test_admin_ui_migration.py`

**Interfaces:**
- Produces:
  - `Settings.mfa_encryption_key: str`
  - `AdminUser.mfa_enabled`, `totp_secret_encrypted`, `totp_pending_secret_encrypted`, `last_totp_step`, `must_change_password`
  - `MfaRecoveryCode`, `MfaChallenge`, `AllowlistEntry`, `QueryLogSettings`

- [ ] **Step 1: Add dependencies**

Modify the `[project] dependencies` list in `backend/pyproject.toml` to add:

```toml
    "jinja2>=3.1,<4",
    "python-multipart>=0.0.20,<1",
    "pyotp>=2.9,<3",
    "cryptography>=44,<46",
    "segno>=1.6,<2",
```

Run:

```bash
cd backend
uv sync
```

- [ ] **Step 2: Add the MFA encryption setting**

Add to `backend/src/nyota_control/config.py` inside `Settings`:

```python
    mfa_encryption_key: str = ""
```

Set `mfa_encryption_key="MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="` in the
`settings` fixture in `backend/tests/conftest.py`.

- [ ] **Step 3: Write the failing migration test**

Create `backend/tests/integration/test_admin_ui_migration.py`:

```python
from pathlib import Path

from alembic import command
from alembic.config import Config
from sqlalchemy import create_engine, inspect


def test_admin_ui_tables_and_columns_exist(tmp_path):
    database_url = f"sqlite+pysqlite:///{tmp_path / 'admin.db'}"
    config = Config(str(Path(__file__).parents[2] / "alembic.ini"))
    config.set_main_option("script_location", str(Path(__file__).parents[2] / "alembic"))
    config.set_main_option("sqlalchemy.url", database_url)

    command.upgrade(config, "head")

    engine = create_engine(database_url)
    inspector = inspect(engine)
    tables = set(inspector.get_table_names())
    assert {"mfa_recovery_codes", "mfa_challenges", "allowlist_entries", "query_log_settings"}.issubset(tables)

    admin_columns = {column["name"] for column in inspector.get_columns("admin_users")}
    assert {"mfa_enabled", "totp_secret_encrypted", "totp_pending_secret_encrypted", "last_totp_step", "must_change_password"}.issubset(admin_columns)
```

- [ ] **Step 4: Run the test to verify it fails**

```bash
cd backend
uv run pytest tests/integration/test_admin_ui_migration.py -v
```

Expected: failure because the columns/tables/migration do not exist.

- [ ] **Step 5: Add the models**

Modify `AdminUser` in `backend/src/nyota_control/db/models.py` to add:

```python
    mfa_enabled: Mapped[bool] = mapped_column(Boolean, default=False)
    totp_secret_encrypted: Mapped[str | None] = mapped_column(String(512), nullable=True)
    totp_pending_secret_encrypted: Mapped[str | None] = mapped_column(String(512), nullable=True)
    last_totp_step: Mapped[int] = mapped_column(Integer, default=0)
    must_change_password: Mapped[bool] = mapped_column(Boolean, default=False)
```

Add these models after `AdminSession`:

```python
class MfaRecoveryCode(Base):
    __tablename__ = "mfa_recovery_codes"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    admin_user_id: Mapped[str] = mapped_column(ForeignKey("admin_users.id"), index=True)
    code_hash: Mapped[str] = mapped_column(String(64), index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    used_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class MfaChallenge(Base):
    __tablename__ = "mfa_challenges"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    admin_user_id: Mapped[str] = mapped_column(ForeignKey("admin_users.id"), index=True)
    token_hash: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    expires_at: Mapped[datetime] = mapped_column(DateTime)
    attempts: Mapped[int] = mapped_column(Integer, default=0)
    consumed_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class AllowlistEntry(Base):
    __tablename__ = "allowlist_entries"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    domain: Mapped[str] = mapped_column(String(253), unique=True, index=True)
    reason: Mapped[str] = mapped_column(String(500))
    created_by_admin_id: Mapped[str] = mapped_column(ForeignKey("admin_users.id"))
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    sync_state: Mapped[str] = mapped_column(String(16), default="pending")


class QueryLogSettings(Base):
    __tablename__ = "query_log_settings"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, default=1)
    enabled: Mapped[bool] = mapped_column(Boolean, default=False)
    retention_hours: Mapped[int] = mapped_column(Integer, default=24)
    enabled_by_admin_id: Mapped[str | None] = mapped_column(ForeignKey("admin_users.id"), nullable=True)
    enabled_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    updated_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, onupdate=utcnow)
```

- [ ] **Step 6: Generate the migration**

```bash
cd backend
uv run alembic revision --autogenerate -m "admin ui"
uv run alembic upgrade head
```

Inspect the generated migration and confirm all new columns/tables are present.
It runs after the existing initial migration.

- [ ] **Step 7: Run the test to verify it passes**

```bash
cd backend
uv run pytest tests/integration/test_admin_ui_migration.py tests/integration/test_migrations.py -v
```

Expected: both tests pass.

- [ ] **Step 8: Commit**

```bash
git add backend/pyproject.toml backend/uv.lock backend/src/nyota_control/config.py \
  backend/src/nyota_control/db/models.py backend/alembic backend/tests
git commit -m "feat: add admin MFA, allowlist and query-log models"
```

---

### Task 2: TOTP service and two-step admin login

**Files:**
- Create: `backend/src/nyota_control/services/mfa.py`
- Modify: `backend/src/nyota_control/schemas/auth.py`
- Modify: `backend/src/nyota_control/api/admin/auth.py`
- Test: `backend/tests/unit/test_mfa.py`
- Test: `backend/tests/integration/test_mfa_login.py`

**Interfaces:**
- Produces:
  - `MfaError`
  - `create_challenge(session, admin) -> (token, MfaChallenge)`
  - `find_challenge(session, token) -> MfaChallenge`
  - `verify_totp(admin, code, settings) -> bool`
  - `generate_recovery_codes(session, admin) -> list[str]`
  - `consume_recovery_code(session, admin, code) -> bool`
  - `start_enrollment(session, admin, settings) -> (secret, otpauth_uri)`
  - `confirm_enrollment(session, admin, code, settings) -> list[str]`
  - `disable_mfa(session, admin)`
  - `LoginResponse.mfa_required`, `challenge_token`
  - `POST /api/v1/admin/auth/mfa/verify`

- [ ] **Step 1: Write the failing MFA unit test**

Create `backend/tests/unit/test_mfa.py`:

```python
import pyotp

from nyota_control.config import Settings
from nyota_control.db.models import AdminUser
from nyota_control.security import hash_password
from nyota_control.services.mfa import (
    confirm_enrollment,
    consume_recovery_code,
    generate_recovery_codes,
    start_enrollment,
    verify_totp,
)

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


def _settings():
    return Settings(
        env="test",
        database_url="sqlite+pysqlite:///:memory:",
        cookie_secure=False,
        mfa_encryption_key=KEY,
    )


def test_totp_enrollment_and_replay(db_session):
    admin = AdminUser(username="owner", password_hash=hash_password("correct horse"))
    db_session.add(admin)
    db_session.commit()

    secret, uri = start_enrollment(db_session, admin, _settings())
    assert "otpauth://" in uri
    code = pyotp.TOTP(secret).now()
    codes = confirm_enrollment(db_session, admin, code, _settings())
    assert len(codes) == 10
    assert admin.mfa_enabled is True

    first_code = pyotp.TOTP(secret).now()
    assert verify_totp(admin, first_code, _settings()) is True
    assert verify_totp(admin, first_code, _settings()) is False


def test_recovery_code_is_single_use(db_session):
    admin = AdminUser(username="owner", password_hash=hash_password("correct horse"))
    db_session.add(admin)
    db_session.commit()
    codes = generate_recovery_codes(db_session, admin)
    assert consume_recovery_code(db_session, admin, codes[0]) is True
    assert consume_recovery_code(db_session, admin, codes[0]) is False
```

- [ ] **Step 2: Write the failing login integration test**

Create `backend/tests/integration/test_mfa_login.py`:

```python
import pyotp
from cryptography.fernet import Fernet

from nyota_control.db.models import AdminUser
from nyota_control.security import hash_password
from nyota_control.services.mfa import generate_recovery_codes


def _mfa_admin(db_session):
    secret = pyotp.random_base32()
    key = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="
    admin = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
        mfa_enabled=True,
        totp_secret_encrypted=Fernet(key).encrypt(secret.encode()).decode(),
    )
    db_session.add(admin)
    db_session.commit()
    return admin, secret


def test_login_requires_totp_then_creates_session(client, db_session):
    _, secret = _mfa_admin(db_session)

    password_step = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    )
    assert password_step.status_code == 200
    assert password_step.json()["mfa_required"] is True
    challenge = password_step.json()["challenge_token"]
    assert "nyota_session" not in client.cookies

    code = pyotp.TOTP(secret).now()
    verified = client.post(
        "/api/v1/admin/auth/mfa/verify",
        json={"challenge_token": challenge, "code": code},
    )
    assert verified.status_code == 200
    assert verified.json()["csrf_token"]
    assert "nyota_session" in client.cookies
    assert client.get("/api/v1/admin/me").status_code == 200


def test_recovery_code_can_complete_login(client, db_session):
    admin, _ = _mfa_admin(db_session)
    codes = generate_recovery_codes(db_session, admin)
    challenge = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    ).json()["challenge_token"]

    response = client.post(
        "/api/v1/admin/auth/mfa/verify",
        json={"challenge_token": challenge, "code": codes[0]},
    )
    assert response.status_code == 200
```

- [ ] **Step 3: Run the tests to verify they fail**

```bash
cd backend
uv run pytest tests/unit/test_mfa.py tests/integration/test_mfa_login.py -v
```

Expected: import failures for the MFA service and missing response fields.

- [ ] **Step 4: Implement the MFA service**

Create `backend/src/nyota_control/services/mfa.py`:

```python
import secrets
import time
from datetime import timedelta

import pyotp
from cryptography.fernet import Fernet, InvalidToken
from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from nyota_control.config import Settings
from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminUser, MfaChallenge, MfaRecoveryCode
from nyota_control.security import hash_token, new_token


class MfaError(Exception):
    pass


def _fernet(settings: Settings) -> Fernet:
    if not settings.mfa_encryption_key:
        raise MfaError("MFA encryption key is not configured")
    try:
        return Fernet(settings.mfa_encryption_key.encode())
    except Exception as error:
        raise MfaError("Invalid MFA encryption key") from error


def encrypt_secret(secret: str, settings: Settings) -> str:
    return _fernet(settings).encrypt(secret.encode()).decode()


def decrypt_secret(value: str, settings: Settings) -> str:
    try:
        return _fernet(settings).decrypt(value.encode()).decode()
    except InvalidToken as error:
        raise MfaError("Could not decrypt MFA secret") from error


def _current_step() -> int:
    return int(time.time() // 30)


def verify_totp(admin: AdminUser, code: str, settings: Settings) -> bool:
    if not admin.totp_secret_encrypted:
        return False
    secret = decrypt_secret(admin.totp_secret_encrypted, settings)
    if not pyotp.TOTP(secret).verify(code.strip(), valid_window=1):
        return False
    step = _current_step()
    if step <= admin.last_totp_step:
        return False
    admin.last_totp_step = step
    return True


def generate_recovery_codes(session: Session, admin: AdminUser, count: int = 10) -> list[str]:
    session.execute(delete(MfaRecoveryCode).where(MfaRecoveryCode.admin_user_id == admin.id))
    plaintext = []
    for _ in range(count):
        code = f"{secrets.token_hex(2)}-{secrets.token_hex(3)}"
        plaintext.append(code)
        session.add(
            MfaRecoveryCode(admin_user_id=admin.id, code_hash=hash_token(code))
        )
    session.commit()
    return plaintext


def consume_recovery_code(session: Session, admin: AdminUser, code: str) -> bool:
    row = session.scalar(
        select(MfaRecoveryCode).where(
            MfaRecoveryCode.admin_user_id == admin.id,
            MfaRecoveryCode.code_hash == hash_token(code.strip().lower()),
            MfaRecoveryCode.used_at.is_(None),
        )
    )
    if row is None:
        return False
    row.used_at = utcnow()
    session.commit()
    return True


def start_enrollment(session: Session, admin: AdminUser, settings: Settings) -> tuple[str, str]:
    secret = pyotp.random_base32()
    admin.totp_pending_secret_encrypted = encrypt_secret(secret, settings)
    session.commit()
    uri = pyotp.TOTP(secret).provisioning_uri(name=admin.username, issuer_name="Nyota TV")
    return secret, uri


def confirm_enrollment(
    session: Session,
    admin: AdminUser,
    code: str,
    settings: Settings,
) -> list[str]:
    if not admin.totp_pending_secret_encrypted:
        raise MfaError("No pending MFA enrollment")
    secret = decrypt_secret(admin.totp_pending_secret_encrypted, settings)
    if not pyotp.TOTP(secret).verify(code.strip(), valid_window=1):
        raise MfaError("Invalid authenticator code")
    admin.totp_secret_encrypted = admin.totp_pending_secret_encrypted
    admin.totp_pending_secret_encrypted = None
    admin.mfa_enabled = True
    admin.last_totp_step = _current_step()
    session.commit()
    return generate_recovery_codes(session, admin)


def disable_mfa(session: Session, admin: AdminUser) -> None:
    admin.mfa_enabled = False
    admin.totp_secret_encrypted = None
    admin.totp_pending_secret_encrypted = None
    admin.last_totp_step = 0
    session.execute(delete(MfaRecoveryCode).where(MfaRecoveryCode.admin_user_id == admin.id))
    session.commit()


def create_challenge(session: Session, admin: AdminUser) -> tuple[str, MfaChallenge]:
    token = new_token()
    now = utcnow()
    challenge = MfaChallenge(
        admin_user_id=admin.id,
        token_hash=hash_token(token),
        created_at=now,
        expires_at=now + timedelta(minutes=5),
    )
    session.add(challenge)
    session.commit()
    return token, challenge


def find_challenge(session: Session, token: str) -> MfaChallenge:
    challenge = session.scalar(
        select(MfaChallenge).where(MfaChallenge.token_hash == hash_token(token))
    )
    if (
        challenge is None
        or challenge.consumed_at is not None
        or challenge.expires_at <= utcnow()
        or challenge.attempts >= 5
    ):
        raise MfaError("Invalid or expired MFA challenge")
    return challenge


def record_failed_attempt(session: Session, challenge: MfaChallenge) -> None:
    challenge.attempts += 1
    session.commit()


def consume_challenge(session: Session, challenge: MfaChallenge) -> None:
    challenge.consumed_at = utcnow()
    session.commit()
```

- [ ] **Step 5: Update login schemas and routes**

Modify `backend/src/nyota_control/schemas/auth.py`:

```python
class LoginResponse(BaseModel):
    csrf_token: str | None = None
    user: UserResponse | None = None
    mfa_required: bool = False
    challenge_token: str | None = None


class MfaVerifyRequest(BaseModel):
    challenge_token: str = Field(min_length=20, max_length=128)
    code: str = Field(min_length=4, max_length=32)
```

Modify `backend/src/nyota_control/api/admin/auth.py`:

- Import MFA functions and `MfaVerifyRequest`.
- In `login`, after `authenticate`:
```python
    if user.mfa_enabled:
        challenge_token, _ = create_challenge(db, user)
        record_audit(db, "admin.mfa_challenge", "admin", actor_admin_id=user.id, target_id=user.id)
        db.commit()
        return LoginResponse(mfa_required=True, challenge_token=challenge_token)
```
before `create_session`.
- Add:

```python
@router.post("/auth/mfa/verify", response_model=LoginResponse)
def verify_mfa(
    payload: MfaVerifyRequest,
    request: Request,
    response: Response,
    db: Session = Depends(get_db),
) -> LoginResponse:
    settings = request.app.state.settings
    try:
        challenge = find_challenge(db, payload.challenge_token)
    except MfaError as error:
        raise HTTPException(status_code=401, detail="Invalid or expired MFA challenge") from error

    user = db.get(AdminUser, challenge.admin_user_id)
    if user is None or not user.is_active:
        raise HTTPException(status_code=401, detail="Invalid credentials")

    valid = verify_totp(user, payload.code, settings) or consume_recovery_code(
        db, user, payload.code
    )
    if not valid:
        record_failed_attempt(db, challenge)
        raise HTTPException(status_code=401, detail="Invalid authentication code")

    consume_challenge(db, challenge)
    token, record = create_session(db, user, settings.session_ttl_minutes)
    record_audit(db, "admin.login_mfa", "admin", actor_admin_id=user.id, target_id=user.id)
    db.commit()
    response.set_cookie(
        key=SESSION_COOKIE,
        value=token,
        httponly=True,
        secure=settings.cookie_secure,
        samesite="strict",
        max_age=settings.session_ttl_minutes * 60,
        path="/",
    )
    return LoginResponse(
        csrf_token=record.csrf_token,
        user=UserResponse(id=user.id, username=user.username, role=user.role),
    )
```

- Import `AdminUser`, `MfaError`, `create_challenge`, `find_challenge`, `verify_totp`, `consume_recovery_code`, `record_failed_attempt`, `consume_challenge`.
- Add `must_change_password` to `UserResponse` and populate it in login/me/MFA response (defaults false).

- [ ] **Step 6: Run the tests to verify they pass**

```bash
cd backend
uv run pytest tests/unit/test_mfa.py tests/integration/test_mfa_login.py tests/integration/test_admin_auth.py -v
```

Expected: all tests pass.

- [ ] **Step 7: Commit**

```bash
git add backend/src/nyota_control/services/mfa.py backend/src/nyota_control/schemas/auth.py \
  backend/src/nyota_control/api/admin/auth.py backend/tests
git commit -m "feat: add TOTP MFA and two-step admin login"
```

---

### Task 3: Owner/admin user management and password change

**Files:**
- Create: `backend/src/nyota_control/services/admin_users.py`
- Create: `backend/src/nyota_control/api/admin/users.py`
- Modify: `backend/src/nyota_control/schemas/admin.py`
- Modify: `backend/src/nyota_control/schemas/auth.py`
- Modify: `backend/src/nyota_control/api/deps.py`
- Modify: `backend/src/nyota_control/api/admin/auth.py`
- Modify: `backend/src/nyota_control/main.py`
- Test: `backend/tests/integration/test_admin_users.py`

**Interfaces:**
- Produces:
  - `AdminUserError`
  - `create_admin_user(session, username, role, actor_id) -> (AdminUser, temp_password)`
  - `update_admin_user(session, user, payload, actor_id) -> AdminUser`
  - `reset_admin_password(session, user, actor_id) -> str`
  - `reset_admin_mfa(session, user, actor_id)`
  - `change_own_password(session, user, current_password, new_password)`
  - `require_owner` dependency
  - `POST/PATCH /api/v1/admin/users`, reset endpoints, `POST /api/v1/admin/me/password`

- [ ] **Step 1: Write the failing test**

Create `backend/tests/integration/test_admin_users.py`:

```python
from nyota_control.db.models import AdminUser
from nyota_control.security import hash_password


def _owner(db_session):
    owner = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
    )
    db_session.add(owner)
    db_session.commit()
    return owner


def _login(client, username="owner", password="correct horse"):
    response = client.post(
        "/api/v1/admin/auth/login",
        json={"username": username, "password": password},
    )
    assert response.status_code == 200
    return response.json()


def test_owner_creates_user_and_new_user_changes_password(client, db_session):
    _owner(db_session)
    owner = _login(client)

    created = client.post(
        "/api/v1/admin/users",
        headers={"X-CSRF-Token": owner["csrf_token"]},
        json={"username": "alex", "role": "admin"},
    )
    assert created.status_code == 201
    temp_password = created.json()["temporary_password"]
    assert created.json()["user"]["must_change_password"] is True

    alex = _login(client, "alex", temp_password)
    assert alex["user"]["must_change_password"] is True

    changed = client.post(
        "/api/v1/admin/me/password",
        headers={"X-CSRF-Token": alex["csrf_token"]},
        json={"current_password": temp_password, "new_password": "a long new password"},
    )
    assert changed.status_code == 204
    assert _login(client, "alex", "a long new password")["csrf_token"]


def test_admin_cannot_manage_users_and_last_owner_is_protected(client, db_session):
    owner = _owner(db_session)
    owner_login = _login(client)
    created = client.post(
        "/api/v1/admin/users",
        headers={"X-CSRF-Token": owner_login["csrf_token"]},
        json={"username": "alex", "role": "admin"},
    )
    assert created.status_code == 201

    alex = _login(client, "alex", created.json()["temporary_password"])
    forbidden = client.get("/api/v1/admin/users", headers={"X-CSRF-Token": alex["csrf_token"]})
    assert forbidden.status_code == 403

    deactivate = client.patch(
        f"/api/v1/admin/users/{owner.id}",
        headers={"X-CSRF-Token": owner_login["csrf_token"]},
        json={"is_active": False},
    )
    assert deactivate.status_code == 400
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
cd backend
uv run pytest tests/integration/test_admin_users.py -v
```

Expected: 404/403 because the routes do not exist.

- [ ] **Step 3: Add schemas and the owner dependency**

Add to `backend/src/nyota_control/schemas/admin.py`:

```python
class AdminUserResponse(BaseModel):
    id: str
    username: str
    role: str
    is_active: bool
    mfa_enabled: bool
    must_change_password: bool
    created_at: datetime
    last_login_at: datetime | None


class AdminUserCreateRequest(BaseModel):
    username: str = Field(min_length=1, max_length=64)
    role: str = Field(pattern="^(owner|admin)$")


class AdminUserUpdateRequest(BaseModel):
    username: str | None = Field(default=None, min_length=1, max_length=64)
    role: str | None = Field(default=None, pattern="^(owner|admin)$")
    is_active: bool | None = None


class TemporaryPasswordResponse(BaseModel):
    user: AdminUserResponse
    temporary_password: str


class ChangePasswordRequest(BaseModel):
    current_password: str = Field(min_length=1, max_length=256)
    new_password: str = Field(min_length=12, max_length=256)
```

Add to `backend/src/nyota_control/api/deps.py`:

```python
def require_owner(context: AdminContext = Depends(get_current_admin)) -> AdminContext:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    return context
```

- [ ] **Step 4: Implement admin-user services**

Create `backend/src/nyota_control/services/admin_users.py`:

```python
import secrets
from datetime import datetime

from sqlalchemy import func, select, update
from sqlalchemy.orm import Session

from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminSession, AdminUser
from nyota_control.schemas.admin import AdminUserUpdateRequest
from nyota_control.security import hash_password, verify_password
from nyota_control.services.audit import record_audit
from nyota_control.services.mfa import disable_mfa


class AdminUserError(Exception):
    pass


def _active_owners(session: Session) -> int:
    return session.scalar(
        select(func.count())
        .select_from(AdminUser)
        .where(AdminUser.role == "owner", AdminUser.is_active.is_(True))
    ) or 0


def _revoke_sessions(session: Session, user_id: str, except_id: str | None = None) -> None:
    statement = update(AdminSession).where(
        AdminSession.admin_user_id == user_id,
        AdminSession.revoked_at.is_(None),
    )
    if except_id is not None:
        statement = statement.where(AdminSession.id != except_id)
    session.execute(statement.values(revoked_at=utcnow()))


def create_admin_user(
    session: Session,
    username: str,
    role: str,
    actor_id: str,
) -> tuple[AdminUser, str]:
    username = username.strip()
    if session.scalar(select(AdminUser).where(AdminUser.username == username)):
        raise AdminUserError("Username already exists")
    temporary_password = secrets.token_urlsafe(12)
    user = AdminUser(
        username=username,
        password_hash=hash_password(temporary_password),
        role=role,
        must_change_password=True,
    )
    session.add(user)
    record_audit(
        session,
        "admin_user.create",
        "admin_user",
        actor_admin_id=actor_id,
        target_id=user.id,
        metadata={"username": username, "role": role},
    )
    session.commit()
    return user, temporary_password


def update_admin_user(
    session: Session,
    user: AdminUser,
    payload: AdminUserUpdateRequest,
    actor_id: str,
) -> AdminUser:
    if payload.is_active is False and user.id == actor_id:
        raise AdminUserError("You cannot deactivate your own account")

    target_role = payload.role or user.role
    target_active = user.is_active if payload.is_active is None else payload.is_active
    if user.role == "owner" and (target_role != "owner" or not target_active):
        if _active_owners(session) <= 1:
            raise AdminUserError("The last active owner cannot be removed")

    if payload.username is not None:
        username = payload.username.strip()
        duplicate = session.scalar(
            select(AdminUser).where(AdminUser.username == username, AdminUser.id != user.id)
        )
        if duplicate is not None:
            raise AdminUserError("Username already exists")
        user.username = username
    if payload.role is not None:
        user.role = payload.role
    if payload.is_active is not None:
        user.is_active = payload.is_active
        if not payload.is_active:
            _revoke_sessions(session, user.id)
    record_audit(
        session,
        "admin_user.update",
        "admin_user",
        actor_admin_id=actor_id,
        target_id=user.id,
    )
    session.commit()
    return user


def reset_admin_password(session: Session, user: AdminUser, actor_id: str) -> str:
    temporary_password = secrets.token_urlsafe(12)
    user.password_hash = hash_password(temporary_password)
    user.must_change_password = True
    _revoke_sessions(session, user.id)
    record_audit(
        session,
        "admin_user.reset_password",
        "admin_user",
        actor_admin_id=actor_id,
        target_id=user.id,
    )
    session.commit()
    return temporary_password


def reset_admin_mfa(session: Session, user: AdminUser, actor_id: str) -> None:
    disable_mfa(session, user)
    record_audit(
        session,
        "admin_user.reset_mfa",
        "admin_user",
        actor_admin_id=actor_id,
        target_id=user.id,
    )
    session.commit()


def change_own_password(
    session: Session,
    user: AdminUser,
    current_password: str,
    new_password: str,
    current_session_id: str,
) -> None:
    if not verify_password(current_password, user.password_hash):
        raise AdminUserError("Current password is incorrect")
    user.password_hash = hash_password(new_password)
    user.must_change_password = False
    _revoke_sessions(session, user.id, except_id=current_session_id)
    record_audit(
        session,
        "admin_user.change_password",
        "admin_user",
        actor_admin_id=user.id,
        target_id=user.id,
    )
    session.commit()
```

- [ ] **Step 5: Add the user API and password-change route**

Create `backend/src/nyota_control/api/admin/users.py`:

```python
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, require_csrf, require_owner
from nyota_control.db.models import AdminUser
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import (
    AdminUserCreateRequest,
    AdminUserResponse,
    AdminUserUpdateRequest,
    TemporaryPasswordResponse,
)
from nyota_control.services.admin_users import (
    AdminUserError,
    create_admin_user,
    reset_admin_password,
    reset_admin_mfa,
    update_admin_user,
)

router = APIRouter(prefix="/admin/users", tags=["admin-users"])


def _response(user: AdminUser) -> AdminUserResponse:
    return AdminUserResponse(
        id=user.id,
        username=user.username,
        role=user.role,
        is_active=user.is_active,
        mfa_enabled=user.mfa_enabled,
        must_change_password=user.must_change_password,
        created_at=user.created_at,
        last_login_at=user.last_login_at,
    )


@router.get("", response_model=list[AdminUserResponse])
def list_users(
    context: AdminContext = Depends(require_owner),
    db: Session = Depends(get_db),
) -> list[AdminUserResponse]:
    return [_response(user) for user in db.scalars(select(AdminUser).order_by(AdminUser.username))]


@router.post("", response_model=TemporaryPasswordResponse, status_code=status.HTTP_201_CREATED)
def create_user(
    payload: AdminUserCreateRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
):
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    try:
        user, password = create_admin_user(db, payload.username, payload.role, context.user.id)
    except AdminUserError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    return TemporaryPasswordResponse(user=_response(user), temporary_password=password)


@router.patch("/{user_id}", response_model=AdminUserResponse)
def update_user(
    user_id: str,
    payload: AdminUserUpdateRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> AdminUserResponse:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    user = db.get(AdminUser, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    try:
        update_admin_user(db, user, payload, context.user.id)
    except AdminUserError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    return _response(user)


@router.post("/{user_id}/reset-password", response_model=TemporaryPasswordResponse)
def reset_password(
    user_id: str,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
):
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    user = db.get(AdminUser, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    password = reset_admin_password(db, user, context.user.id)
    return TemporaryPasswordResponse(user=_response(user), temporary_password=password)


@router.post("/{user_id}/reset-mfa", status_code=status.HTTP_204_NO_CONTENT)
def reset_mfa(
    user_id: str,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> None:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    user = db.get(AdminUser, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    reset_admin_mfa(db, user, context.user.id)
```

Add to `backend/src/nyota_control/api/admin/auth.py`:

```python
from nyota_control.schemas.admin import ChangePasswordRequest
from nyota_control.services.admin_users import AdminUserError, change_own_password

@router.post("/me/password", status_code=status.HTTP_204_NO_CONTENT)
def change_password(
    payload: ChangePasswordRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> Response:
    try:
        change_own_password(
            db,
            context.user,
            payload.current_password,
            payload.new_password,
            context.session.id,
        )
    except AdminUserError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    return Response(status_code=status.HTTP_204_NO_CONTENT)
```

Register the users router in `main.py`:

```python
from nyota_control.api.admin.users import router as admin_users_router

app.include_router(admin_users_router, prefix="/api/v1")
```

- [ ] **Step 6: Run the test to verify it passes**

```bash
cd backend
uv run pytest tests/integration/test_admin_users.py tests/integration/test_admin_auth.py -v
```

Expected: all tests pass.

- [ ] **Step 7: Commit**

```bash
git add backend/src/nyota_control/services/admin_users.py \
  backend/src/nyota_control/api/admin/users.py \
  backend/src/nyota_control/schemas/admin.py backend/src/nyota_control/schemas/auth.py \
  backend/src/nyota_control/api/deps.py backend/src/nyota_control/api/admin/auth.py \
  backend/src/nyota_control/main.py backend/tests
git commit -m "feat: add owner/admin user management and password change"
```

---

### Task 4: Allowlist, system status, query-log settings and AdGuard interfaces

**Files:**
- Modify: `backend/src/nyota_control/adguard/base.py`
- Modify: `backend/src/nyota_control/adguard/fake.py`
- Create: `backend/src/nyota_control/services/allowlist.py`
- Create: `backend/src/nyota_control/services/system_status.py`
- Create: `backend/src/nyota_control/services/query_log.py`
- Create: `backend/src/nyota_control/api/admin/allowlist.py`
- Create: `backend/src/nyota_control/api/admin/system.py`
- Create: `backend/src/nyota_control/api/admin/query_log.py`
- Modify: `backend/src/nyota_control/schemas/admin.py`
- Modify: `backend/src/nyota_control/schemas/device.py`
- Modify: `backend/src/nyota_control/api/admin/devices.py`
- Modify: `backend/src/nyota_control/main.py`
- Test: `backend/tests/unit/test_allowlist.py`
- Test: `backend/tests/integration/test_allowlist_system.py`

**Interfaces:**
- Produces:
  - `AdGuardUnavailable`
  - `normalize_domain(value) -> str`
  - `create_allowlist_entry`, `delete_allowlist_entry`, `apply_allowlist`
  - `build_system_status(session, settings, peer_manager, adguard_client) -> dict`
  - `get_query_log_settings`, `set_query_log_enabled`, `clear_query_log`
  - allowlist/system/query-log API routes
  - `AdminDeviceDetail.peer_present`

- [ ] **Step 1: Write the failing unit test**

Create `backend/tests/unit/test_allowlist.py`:

```python
import pytest

from nyota_control.services.allowlist import normalize_domain


def test_domain_normalization():
    assert normalize_domain(" Example.COM. ") == "example.com"
    assert normalize_domain("münich.example") == "xn--mnich-kva.example"
    with pytest.raises(ValueError):
        normalize_domain("https://example.com/path")
    with pytest.raises(ValueError):
        normalize_domain("*.example.com")
    with pytest.raises(ValueError):
        normalize_domain("localhost")
```

- [ ] **Step 2: Write the failing integration test**

Create `backend/tests/integration/test_allowlist_system.py`:

```python
from nyota_control.db.models import AdminUser
from nyota_control.security import hash_password


def _login(client, db_session, role="owner"):
    db_session.add(
        AdminUser(
            username="owner",
            password_hash=hash_password("correct horse"),
            role=role,
        )
    )
    db_session.commit()
    return client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    ).json()


def test_allowlist_create_duplicate_delete(client, db_session):
    login = _login(client, db_session)
    headers = {"X-CSRF-Token": login["csrf_token"]}

    created = client.post(
        "/api/v1/admin/allowlist",
        headers=headers,
        json={"domain": "Example.COM.", "reason": "Needed for school portal"},
    )
    assert created.status_code == 201
    assert created.json()["domain"] == "example.com"
    assert created.json()["sync_state"] == "pending"

    duplicate = client.post(
        "/api/v1/admin/allowlist",
        headers=headers,
        json={"domain": "example.com", "reason": "Duplicate entry"},
    )
    assert duplicate.status_code == 409

    entry_id = created.json()["id"]
    assert client.delete(f"/api/v1/admin/allowlist/{entry_id}", headers=headers).status_code == 204


def test_system_and_query_log_permissions(client, db_session):
    login = _login(client, db_session)
    headers = {"X-CSRF-Token": login["csrf_token"]}

    system = client.get("/api/v1/admin/system")
    assert system.status_code == 200
    assert system.json()["database"]["reachable"] is True
    assert system.json()["wireguard"]["peer_count"] == 0

    settings = client.get("/api/v1/admin/query-log/settings")
    assert settings.status_code == 200
    assert settings.json()["enabled"] is False
    assert client.get("/api/v1/admin/query-log").status_code == 409

    enabled = client.post(
        "/api/v1/admin/query-log/settings",
        headers=headers,
        json={"enabled": True},
    )
    assert enabled.status_code == 200
    assert enabled.json()["enabled"] is True
    assert client.get("/api/v1/admin/query-log").status_code == 200
```

- [ ] **Step 3: Run the tests to verify they fail**

```bash
cd backend
uv run pytest tests/unit/test_allowlist.py tests/integration/test_allowlist_system.py -v
```

Expected: missing modules/routes.

- [ ] **Step 4: Extend the AdGuard interface and fakes**

Modify `backend/src/nyota_control/adguard/base.py`:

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

Modify `backend/src/nyota_control/adguard/fake.py`:

```python
from nyota_control.adguard.base import AdGuardUnavailable


class FakeAdGuardClient:
    def __init__(self):
        self.healthy = True
        self.stats = {"queries": 100, "blocked": 30, "block_rate": 0.3}
        self.allowlist: list[str] = []
        self.queries: list[dict] = [
            {"domain": "ads.example", "status": "blocked", "timestamp": 1765000000}
        ]

    def health(self) -> bool:
        return self.healthy

    def statistics(self) -> dict:
        return dict(self.stats)

    def filtering_status(self) -> dict:
        return {"enabled": True}

    def apply_allowlist(self, domains: list[str]) -> None:
        self.allowlist = list(domains)

    def recent_queries(self, since_epoch: int, limit: int) -> list[dict]:
        return [query for query in self.queries if query["timestamp"] >= since_epoch][:limit]

    def clear_query_log(self) -> None:
        self.queries = []


class NullAdGuardClient:
    def health(self) -> bool:
        return False

    def statistics(self) -> dict:
        return {}

    def filtering_status(self) -> dict:
        return {}

    def apply_allowlist(self, domains: list[str]) -> None:
        raise AdGuardUnavailable("AdGuard is not configured")

    def recent_queries(self, since_epoch: int, limit: int) -> list[dict]:
        raise AdGuardUnavailable("AdGuard is not configured")

    def clear_query_log(self) -> None:
        raise AdGuardUnavailable("AdGuard is not configured")
```

- [ ] **Step 5: Implement allowlist, system and query-log services**

Create `backend/src/nyota_control/services/allowlist.py`:

```python
import re

from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.adguard.base import AdGuardClient, AdGuardUnavailable
from nyota_control.db.models import AllowlistEntry
from nyota_control.services.audit import record_audit

_LABEL_RE = re.compile(r"^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")


class AllowlistError(Exception):
    pass


class AdGuardApplyError(Exception):
    pass


def normalize_domain(value: str) -> str:
    candidate = value.strip().lower().rstrip(".")
    if not candidate or any(char in candidate for char in ("/", ":", "*", " ")):
        raise ValueError("Enter an exact domain without a scheme, path or wildcard")
    try:
        ascii_domain = candidate.encode("idna").decode("ascii")
    except UnicodeError as error:
        raise ValueError("Invalid domain") from error
    if "." not in ascii_domain or len(ascii_domain) > 253:
        raise ValueError("Enter a fully qualified domain")
    if any(not _LABEL_RE.fullmatch(label) for label in ascii_domain.split(".")):
        raise ValueError("Invalid domain label")
    return ascii_domain


def create_allowlist_entry(
    session: Session,
    domain: str,
    reason: str,
    admin_id: str,
) -> AllowlistEntry:
    normalized = normalize_domain(domain)
    if session.scalar(select(AllowlistEntry).where(AllowlistEntry.domain == normalized)):
        raise AllowlistError("Domain is already allowlisted")
    entry = AllowlistEntry(
        domain=normalized,
        reason=reason.strip(),
        created_by_admin_id=admin_id,
        sync_state="pending",
    )
    session.add(entry)
    record_audit(
        session,
        "allowlist.create",
        "allowlist",
        actor_admin_id=admin_id,
        target_id=entry.id,
        metadata={"domain": normalized, "reason": entry.reason},
    )
    session.commit()
    return entry


def delete_allowlist_entry(session: Session, entry: AllowlistEntry, admin_id: str) -> None:
    record_audit(
        session,
        "allowlist.delete",
        "allowlist",
        actor_admin_id=admin_id,
        target_id=entry.id,
        metadata={"domain": entry.domain},
    )
    session.delete(entry)
    session.commit()


def apply_allowlist(
    session: Session,
    adguard_client: AdGuardClient,
    admin_id: str,
) -> list[AllowlistEntry]:
    entries = list(session.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain)))
    try:
        adguard_client.apply_allowlist([entry.domain for entry in entries])
    except AdGuardUnavailable as error:
        raise AdGuardApplyError(str(error)) from error
    for entry in entries:
        entry.sync_state = "applied"
    record_audit(
        session,
        "allowlist.apply",
        "allowlist",
        actor_admin_id=admin_id,
        metadata={"count": len(entries)},
    )
    session.commit()
    return entries
```

Create `backend/src/nyota_control/services/system_status.py`:

```python
import os
import shutil
import time
from importlib.metadata import version
from pathlib import Path

from sqlalchemy import text
from sqlalchemy.orm import Session

from nyota_control.adguard.base import AdGuardClient
from nyota_control.config import Settings
from nyota_control.peers.base import PeerManager

_STARTED = time.monotonic()


def _memory() -> dict:
    total = available = None
    try:
        for line in Path("/proc/meminfo").read_text().splitlines():
            key, value = line.split(":", 1)
            if key == "MemTotal":
                total = int(value.split()[0]) * 1024
            elif key == "MemAvailable":
                available = int(value.split()[0]) * 1024
    except OSError:
        pass
    return {"total_bytes": total, "available_bytes": available}


def _database_size(settings: Settings) -> int | None:
    if not settings.database_url.startswith("sqlite"):
        return None
    path = settings.database_url.split("///", 1)[-1]
    try:
        return os.path.getsize(path)
    except OSError:
        return None


def build_system_status(
    session: Session,
    settings: Settings,
    peer_manager: PeerManager,
    adguard_client: AdGuardClient,
) -> dict:
    database_ok = True
    try:
        session.execute(text("SELECT 1"))
    except Exception:
        database_ok = False
    try:
        peers = len(peer_manager.list_peers())
        wireguard_healthy = True
    except Exception:
        peers = 0
        wireguard_healthy = False
    try:
        adguard_healthy = adguard_client.health()
        adguard_stats = adguard_client.statistics() if adguard_healthy else {}
    except Exception:
        adguard_healthy = False
        adguard_stats = {}
    disk = shutil.disk_usage("/")
    try:
        load = os.getloadavg()[0]
    except OSError:
        load = None
    return {
        "api": {"version": version("nyota-control"), "uptime_seconds": int(time.monotonic() - _STARTED)},
        "database": {"reachable": database_ok, "size_bytes": _database_size(settings)},
        "wireguard": {"interface": settings.wg_interface, "healthy": wireguard_healthy, "peer_count": peers},
        "adguard": {"healthy": adguard_healthy, "statistics": adguard_stats},
        "host": {
            "cpu_count": os.cpu_count(),
            "load_1m": load,
            "memory": _memory(),
            "disk": {"total_bytes": disk.total, "free_bytes": disk.free},
        },
        "backup": {"status": "not_configured", "last_backup_at": None},
        "upstream_dns": {"status": "unknown", "last_success_at": None},
    }
```

Create `backend/src/nyota_control/services/query_log.py`:

```python
from sqlalchemy.orm import Session

from nyota_control.adguard.base import AdGuardClient, AdGuardUnavailable
from nyota_control.db.models import QueryLogSettings
from nyota_control.services.audit import record_audit


class QueryLogError(Exception):
    pass


def get_query_log_settings(session: Session) -> QueryLogSettings:
    settings = session.get(QueryLogSettings, 1)
    if settings is None:
        settings = QueryLogSettings(id=1, enabled=False, retention_hours=24)
        session.add(settings)
        session.commit()
    return settings


def set_query_log_enabled(
    session: Session,
    enabled: bool,
    admin_id: str,
) -> QueryLogSettings:
    settings = get_query_log_settings(session)
    settings.enabled = enabled
    settings.enabled_by_admin_id = admin_id if enabled else None
    settings.enabled_at = settings.updated_at if enabled else None
    record_audit(
        session,
        "query_log.enable" if enabled else "query_log.disable",
        "query_log",
        actor_admin_id=admin_id,
    )
    session.commit()
    return settings


def recent_queries(
    session: Session,
    adguard_client: AdGuardClient,
    since_epoch: int,
    limit: int = 200,
) -> list[dict]:
    if not get_query_log_settings(session).enabled:
        raise QueryLogError("Query log is disabled")
    try:
        return adguard_client.recent_queries(since_epoch, limit)
    except AdGuardUnavailable as error:
        raise QueryLogError(str(error)) from error


def clear_query_log(session: Session, adguard_client: AdGuardClient, admin_id: str) -> None:
    try:
        adguard_client.clear_query_log()
    except AdGuardUnavailable as error:
        raise QueryLogError(str(error)) from error
    record_audit(
        session,
        "query_log.clear",
        "query_log",
        actor_admin_id=admin_id,
    )
    session.commit()
```

- [ ] **Step 6: Add schemas and API routes**

Add to `backend/src/nyota_control/schemas/admin.py`:

```python
class AllowlistCreateRequest(BaseModel):
    domain: str = Field(min_length=1, max_length=253)
    reason: str = Field(min_length=5, max_length=500)


class AllowlistResponse(BaseModel):
    id: str
    domain: str
    reason: str
    created_at: datetime
    sync_state: str


class QueryLogSettingsRequest(BaseModel):
    enabled: bool


class QueryLogSettingsResponse(BaseModel):
    enabled: bool
    retention_hours: int
    enabled_at: datetime | None
```

Create `backend/src/nyota_control/api/admin/allowlist.py`:

```python
from fastapi import APIRouter, Depends, HTTPException, Request, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin, require_csrf
from nyota_control.db.models import AllowlistEntry
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import AllowlistCreateRequest, AllowlistResponse
from nyota_control.services.allowlist import (
    AdGuardApplyError,
    AllowlistError,
    apply_allowlist,
    create_allowlist_entry,
    delete_allowlist_entry,
)

router = APIRouter(prefix="/admin/allowlist", tags=["admin-allowlist"])


def _response(entry: AllowlistEntry) -> AllowlistResponse:
    return AllowlistResponse(
        id=entry.id,
        domain=entry.domain,
        reason=entry.reason,
        created_at=entry.created_at,
        sync_state=entry.sync_state,
    )


@router.get("", response_model=list[AllowlistResponse])
def list_entries(
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> list[AllowlistResponse]:
    return [_response(entry) for entry in db.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain))]


@router.post("", response_model=AllowlistResponse, status_code=status.HTTP_201_CREATED)
def create_entry(
    payload: AllowlistCreateRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> AllowlistResponse:
    try:
        entry = create_allowlist_entry(db, payload.domain, payload.reason, context.user.id)
    except AllowlistError as error:
        raise HTTPException(status_code=409, detail=str(error)) from error
    except ValueError as error:
        raise HTTPException(status_code=422, detail=str(error)) from error
    return _response(entry)


@router.delete("/{entry_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_entry(
    entry_id: str,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> None:
    entry = db.get(AllowlistEntry, entry_id)
    if entry is None:
        raise HTTPException(status_code=404, detail="Allowlist entry not found")
    delete_allowlist_entry(db, entry, context.user.id)


@router.post("/apply", response_model=list[AllowlistResponse])
def apply_entries(
    request: Request,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> list[AllowlistResponse]:
    try:
        entries = apply_allowlist(db, request.app.state.adguard_client, context.user.id)
    except AdGuardApplyError as error:
        raise HTTPException(status_code=503, detail=str(error)) from error
    return [_response(entry) for entry in entries]
```

Create `backend/src/nyota_control/api/admin/system.py`:

```python
from fastapi import APIRouter, Depends, Request
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin
from nyota_control.db.session import get_db
from nyota_control.services.system_status import build_system_status

router = APIRouter(prefix="/admin/system", tags=["admin-system"])


@router.get("")
def system_status(
    request: Request,
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> dict:
    return build_system_status(
        db,
        request.app.state.settings,
        request.app.state.peer_manager,
        request.app.state.adguard_client,
    )
```

Create `backend/src/nyota_control/api/admin/query_log.py`:

```python
import time

from fastapi import APIRouter, Depends, HTTPException, Request
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin, require_csrf
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import QueryLogSettingsRequest, QueryLogSettingsResponse
from nyota_control.services.query_log import (
    QueryLogError,
    clear_query_log,
    get_query_log_settings,
    recent_queries,
    set_query_log_enabled,
)

router = APIRouter(prefix="/admin/query-log", tags=["admin-query-log"])


def _settings_response(settings) -> QueryLogSettingsResponse:
    return QueryLogSettingsResponse(
        enabled=settings.enabled,
        retention_hours=settings.retention_hours,
        enabled_at=settings.enabled_at,
    )


@router.get("/settings", response_model=QueryLogSettingsResponse)
def get_settings(
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> QueryLogSettingsResponse:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    return _settings_response(get_query_log_settings(db))


@router.post("/settings", response_model=QueryLogSettingsResponse)
def set_settings(
    payload: QueryLogSettingsRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> QueryLogSettingsResponse:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    return _settings_response(set_query_log_enabled(db, payload.enabled, context.user.id))


@router.get("")
def get_queries(
    request: Request,
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> list[dict]:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    try:
        return recent_queries(db, request.app.state.adguard_client, int(time.time()) - 86400)
    except QueryLogError as error:
        raise HTTPException(status_code=409, detail=str(error)) from error


@router.delete("", status_code=204)
def clear(
    request: Request,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> None:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    try:
        clear_query_log(db, request.app.state.adguard_client, context.user.id)
    except QueryLogError as error:
        raise HTTPException(status_code=503, detail=str(error)) from error
```

- [ ] **Step 7: Add `peer_present` to device detail**

Add to `AdminDeviceDetail` in `schemas/device.py`:

```python
    peer_present: bool
```

Modify `get_device` in `api/admin/devices.py` to accept `request: Request` and add:

```python
    try:
        peer_present = device.device_public_key in request.app.state.peer_manager.list_peers()
    except Exception:
        peer_present = False
    return AdminDeviceDetail(
        **_summary(device, policy).model_dump(),
        device_public_key=device.device_public_key,
        config_version=policy.config_version,
        revoked_at=device.revoked_at,
        peer_present=peer_present,
    )
```

Add `Request` to the FastAPI import.

- [ ] **Step 8: Register routes**

Modify `main.py`:

```python
from nyota_control.api.admin.allowlist import router as admin_allowlist_router
from nyota_control.api.admin.query_log import router as admin_query_log_router
from nyota_control.api.admin.system import router as admin_system_router

    app.include_router(admin_allowlist_router, prefix="/api/v1")
    app.include_router(admin_system_router, prefix="/api/v1")
    app.include_router(admin_query_log_router, prefix="/api/v1")
```

- [ ] **Step 9: Run the tests to verify they pass**

```bash
cd backend
uv run pytest tests/unit/test_allowlist.py tests/integration/test_allowlist_system.py -v
```

Expected: all tests pass.

- [ ] **Step 10: Commit**

```bash
git add backend/src/nyota_control/adguard backend/src/nyota_control/services \
  backend/src/nyota_control/api backend/src/nyota_control/schemas \
  backend/src/nyota_control/main.py backend/tests
git commit -m "feat: add allowlist, system status and query-log APIs"
```

---

### Task 5: Admin UI foundation, page auth and login/MFA pages

**Files:**
- Create: `backend/src/nyota_control/admin/__init__.py`
- Create: `backend/src/nyota_control/admin/templates.py`
- Create: `backend/src/nyota_control/admin/page_auth.py`
- Create: `backend/src/nyota_control/admin/csrf.py`
- Create: `backend/src/nyota_control/admin/auth.py`
- Create: `backend/src/nyota_control/templates/admin/base.html`
- Create: `backend/src/nyota_control/templates/admin/login.html`
- Create: `backend/src/nyota_control/templates/admin/login_mfa.html`
- Create: `backend/src/nyota_control/templates/admin/password_change.html`
- Create: `backend/src/nyota_control/templates/admin/security.html`
- Create: `backend/src/nyota_control/static/admin/admin.css`
- Create: `backend/src/nyota_control/static/admin/htmx.min.js`
- Modify: `backend/src/nyota_control/main.py`
- Test: `backend/tests/integration/test_admin_ui_auth.py`

**Interfaces:**
- Produces:
  - `templates` Jinja2 environment
  - `require_admin_page`, `require_owner_page`
  - `require_form_csrf`
  - `/admin/login`, `/admin/login/mfa`, `/admin/logout`, `/admin/password`,
    `/admin/security` routes
  - `base.html` with sidebar/top bar and CSRF-aware forms

- [ ] **Step 1: Vendor HTMX and create the CSS**

```bash
cd backend
mkdir -p src/nyota_control/static/admin
curl -L https://unpkg.com/htmx.org@2.0.4/dist/htmx.min.js \
  -o src/nyota_control/static/admin/htmx.min.js
curl -L https://unpkg.com/htmx.org@2.0.4/LICENSE \
  -o src/nyota_control/static/admin/HTMX_LICENSE
```

Create `backend/src/nyota_control/static/admin/admin.css`:

```css
:root {
  color-scheme: dark;
  --bg: #101319;
  --surface: #191f29;
  --surface-2: #222b38;
  --border: #2b3340;
  --text: #f5f6f8;
  --muted: #aab2c0;
  --dim: #727d8d;
  --gold: #f5c65b;
  --green: #55c995;
  --red: #ff8f8f;
  --amber: #e8b85c;
}
* { box-sizing: border-box; }
body {
  margin: 0; min-height: 100vh; background: var(--bg); color: var(--text);
  font: 15px/1.5 system-ui, -apple-system, "Segoe UI", sans-serif;
}
a { color: var(--gold); text-decoration: none; }
a:hover { text-decoration: underline; }
.shell { display: flex; min-height: 100vh; }
.sidebar {
  width: 240px; background: var(--surface); border-right: 1px solid var(--border);
  display: flex; flex-direction: column; padding: 22px 14px; gap: 6px;
}
.brand { color: var(--gold); font-weight: 700; font-size: 20px; padding: 0 12px 18px; }
.nav-link {
  display: block; padding: 10px 12px; border-radius: 8px; color: var(--muted);
}
.nav-link:hover { background: var(--surface-2); color: var(--text); text-decoration: none; }
.nav-link.active { background: var(--surface-2); color: var(--text); box-shadow: inset 3px 0 var(--gold); }
.main { flex: 1; min-width: 0; }
.topbar {
  display: flex; align-items: center; gap: 16px; padding: 14px 26px;
  border-bottom: 1px solid var(--border);
}
.topbar .spacer { flex: 1; }
.content { padding: 26px; max-width: 1280px; }
h1 { margin: 0 0 6px; font-size: 26px; }
h2 { font-size: 19px; margin: 26px 0 10px; }
.muted { color: var(--muted); }
.dim { color: var(--dim); font-size: 13px; }
.cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: 14px; }
.card { background: var(--surface); border: 1px solid var(--border); border-radius: 12px; padding: 16px; }
.card .value { font-size: 24px; font-weight: 650; }
table { width: 100%; border-collapse: collapse; background: var(--surface); border-radius: 10px; overflow: hidden; }
th, td { text-align: left; padding: 11px 12px; border-bottom: 1px solid var(--border); vertical-align: top; }
th { color: var(--muted); font-size: 12px; text-transform: uppercase; letter-spacing: .04em; }
tr:last-child td { border-bottom: 0; }
.pill { display: inline-block; padding: 2px 8px; border-radius: 999px; background: var(--surface-2); color: var(--muted); font-size: 12px; }
.pill.ok { color: var(--green); }
.pill.warn { color: var(--amber); }
.pill.err { color: var(--red); }
form { display: grid; gap: 10px; max-width: 560px; }
label { color: var(--muted); font-size: 13px; }
input, select, textarea {
  width: 100%; background: var(--surface); color: var(--text); border: 1px solid var(--border);
  border-radius: 8px; padding: 9px 10px; font: inherit;
}
textarea { min-height: 90px; }
button, .button {
  display: inline-block; width: auto; cursor: pointer; border: 1px solid var(--gold);
  background: transparent; color: var(--gold); border-radius: 8px; padding: 8px 14px; font: inherit;
}
button.primary { background: var(--gold); color: #101319; font-weight: 650; }
button.danger { border-color: var(--red); color: var(--red); }
.actions { display: flex; flex-wrap: wrap; gap: 8px; }
.error { color: var(--red); }
.notice { color: var(--green); }
.login-wrap { min-height: 100vh; display: grid; place-items: center; padding: 24px; }
.login-card { width: min(420px, 100%); background: var(--surface); border: 1px solid var(--border); border-radius: 14px; padding: 26px; }
.qr { background: #fff; padding: 10px; border-radius: 10px; width: 220px; }
pre { background: var(--surface); border: 1px solid var(--border); padding: 12px; border-radius: 8px; overflow: auto; }
@media (max-width: 900px) {
  .shell { display: block; }
  .sidebar { width: auto; border-right: 0; border-bottom: 1px solid var(--border); flex-direction: row; flex-wrap: wrap; align-items: center; }
  .brand { padding: 0 12px; }
  .topbar { flex-wrap: wrap; }
  .content { padding: 18px; }
  table { display: block; overflow-x: auto; }
}
```

- [ ] **Step 2: Create the template environment and page dependencies**

Create `backend/src/nyota_control/admin/__init__.py` (empty).

Create `backend/src/nyota_control/admin/templates.py`:

```python
from pathlib import Path

from fastapi.templating import Jinja2Templates

_TEMPLATE_DIR = Path(__file__).resolve().parents[1] / "templates"
templates = Jinja2Templates(directory=str(_TEMPLATE_DIR))


def _dt(value):
    return value.strftime("%Y-%m-%d %H:%M") if value else "—"


templates.env.filters["dt"] = _dt
```

Create `backend/src/nyota_control/admin/page_auth.py`:

```python
from urllib.parse import quote

from fastapi import Depends, HTTPException, Request
from sqlalchemy.orm import Session

from nyota_control.api.deps import SESSION_COOKIE, AdminContext
from nyota_control.db.models import AdminUser
from nyota_control.db.session import get_db
from nyota_control.services.auth import find_session

_PASSWORD_PATH = "/admin/password"


def require_admin_page(
    request: Request,
    db: Session = Depends(get_db),
) -> AdminContext:
    token = request.cookies.get(SESSION_COOKIE)
    record = find_session(db, token) if token else None
    if record is None:
        raise HTTPException(
            status_code=303,
            headers={"Location": f"/admin/login?next={quote(request.url.path)}"},
        )
    user = db.get(AdminUser, record.admin_user_id)
    if user is None or not user.is_active:
        raise HTTPException(status_code=303, headers={"Location": "/admin/login"})
    if user.must_change_password and request.url.path != _PASSWORD_PATH:
        raise HTTPException(status_code=303, headers={"Location": _PASSWORD_PATH})
    return AdminContext(user=user, session=record)


def require_owner_page(context: AdminContext = Depends(require_admin_page)) -> AdminContext:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    return context
```

Create `backend/src/nyota_control/admin/csrf.py`:

```python
from fastapi import Depends, Form, HTTPException

from nyota_control.admin.page_auth import require_admin_page
from nyota_control.api.deps import AdminContext
from nyota_control.security import constant_time_equal


def require_form_csrf(
    csrf_token: str = Form(...),
    context: AdminContext = Depends(require_admin_page),
) -> AdminContext:
    if not constant_time_equal(csrf_token, context.session.csrf_token):
        raise HTTPException(status_code=403, detail="Invalid CSRF token")
    return context
```

- [ ] **Step 3: Write the failing auth UI test**

Create `backend/tests/integration/test_admin_ui_auth.py`:

```python
from nyota_control.db.models import AdminUser
from nyota_control.security import hash_password


def _admin(db_session, must_change=False):
    admin = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
        must_change_password=must_change,
    )
    db_session.add(admin)
    db_session.commit()
    return admin


def test_anonymous_redirect_and_login(client, db_session):
    _admin(db_session)
    anonymous = client.get("/admin", follow_redirects=False)
    assert anonymous.status_code == 303
    assert anonymous.headers["location"].startswith("/admin/login?next=")

    page = client.get("/admin/login")
    assert page.status_code == 200
    assert "Nyota Admin" in page.text

    login = client.post(
        "/admin/login",
        data={"username": "owner", "password": "correct horse"},
        follow_redirects=False,
    )
    assert login.status_code == 303
    assert login.headers["location"] == "/admin"
    assert "nyota_session" in client.cookies


def test_password_change_gate_and_form_csrf(client, db_session):
    _admin(db_session, must_change=True)
    client.post(
        "/admin/login",
        data={"username": "owner", "password": "correct horse"},
        follow_redirects=False,
    )
    gate = client.get("/admin", follow_redirects=False)
    assert gate.status_code == 303
    assert gate.headers["location"] == "/admin/password"

    page = client.get("/admin/password")
    assert page.status_code == 200
    assert "csrf_token" in page.text

    missing_csrf = client.post(
        "/admin/password",
        data={"current_password": "correct horse", "new_password": "a long new password"},
        follow_redirects=False,
    )
    assert missing_csrf.status_code == 422
```

- [ ] **Step 4: Run the test to verify it fails**

```bash
cd backend
uv run pytest tests/integration/test_admin_ui_auth.py -v
```

Expected: 404 because the admin UI routes/templates do not exist.

- [ ] **Step 5: Implement the login, logout, password and security routes**

Create `backend/src/nyota_control/admin/auth.py`:

```python
from urllib.parse import quote

from fastapi import APIRouter, Depends, Form, HTTPException, Request, status
from fastapi.responses import RedirectResponse
from sqlalchemy.orm import Session

from nyota_control.admin.csrf import require_form_csrf
from nyota_control.admin.page_auth import require_admin_page
from nyota_control.admin.templates import templates
from nyota_control.api.deps import SESSION_COOKIE, AdminContext
from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminUser
from nyota_control.db.session import get_db
from nyota_control.security import rate_key, verify_password
from nyota_control.services.admin_users import AdminUserError, change_own_password
from nyota_control.services.audit import record_audit
from nyota_control.services.auth import authenticate, create_session, find_session
from nyota_control.services.mfa import (
    MfaError,
    confirm_enrollment,
    consume_challenge,
    consume_recovery_code,
    create_challenge,
    disable_mfa,
    find_challenge,
    generate_recovery_codes,
    record_failed_attempt,
    start_enrollment,
    verify_totp,
)
from nyota_control.services.rate_limit import (
    RateLimitExceeded,
    check_rate_limit,
    parse_rate,
)

router = APIRouter(prefix="/admin", tags=["admin-ui"])


def _context(request: Request, user, session, **extra):
    return {"request": request, "user": user, "csrf_token": session.csrf_token, **extra}


def _safe_next(value: str | None) -> str:
    if value and value.startswith("/admin") and not value.startswith("//"):
        return value
    return "/admin"


def _set_cookie(response, token: str, settings) -> None:
    response.set_cookie(
        key=SESSION_COOKIE,
        value=token,
        httponly=True,
        secure=settings.cookie_secure,
        samesite="strict",
        max_age=settings.session_ttl_minutes * 60,
        path="/",
    )


@router.get("/login")
def login_page(request: Request, next: str = "/admin"):
    return templates.TemplateResponse(
        request,
        "admin/login.html",
        {"request": request, "next": _safe_next(next), "error": None},
    )


@router.post("/login")
def login_submit(
    request: Request,
    username: str = Form(...),
    password: str = Form(...),
    next: str = Form("/admin"),
    db: Session = Depends(get_db),
):
    settings = request.app.state.settings
    ip = request.client.host if request.client else "unknown"
    try:
        check_rate_limit(db, "admin_login", rate_key(ip, username), parse_rate(settings.rate_limit_login))
    except RateLimitExceeded as error:
        return templates.TemplateResponse(
            request,
            "admin/login.html",
            {"request": request, "next": _safe_next(next), "error": "Too many attempts. Try again later."},
            status_code=429,
        )

    user = authenticate(db, username, password)
    if user is None:
        record_audit(db, "admin.login_failed", "admin", metadata={"username": username})
        db.commit()
        return templates.TemplateResponse(
            request,
            "admin/login.html",
            {"request": request, "next": _safe_next(next), "error": "Invalid credentials"},
            status_code=401,
        )

    if user.mfa_enabled:
        challenge_token, _ = create_challenge(db, user)
        record_audit(db, "admin.mfa_challenge", "admin", actor_admin_id=user.id, target_id=user.id)
        db.commit()
        return templates.TemplateResponse(
            request,
            "admin/login_mfa.html",
            {
                "request": request,
                "challenge_token": challenge_token,
                "next": _safe_next(next),
                "error": None,
            },
        )

    token, record = create_session(db, user, settings.session_ttl_minutes)
    record_audit(db, "admin.login", "admin", actor_admin_id=user.id, target_id=user.id)
    db.commit()
    response = RedirectResponse(_safe_next(next), status_code=303)
    _set_cookie(response, token, settings)
    return response


@router.post("/login/mfa")
def login_mfa(
    request: Request,
    challenge_token: str = Form(...),
    code: str = Form(...),
    next: str = Form("/admin"),
    db: Session = Depends(get_db),
):
    settings = request.app.state.settings
    try:
        challenge = find_challenge(db, challenge_token)
    except MfaError:
        return templates.TemplateResponse(
            request,
            "admin/login_mfa.html",
            {"request": request, "challenge_token": challenge_token, "next": _safe_next(next), "error": "Challenge expired. Sign in again."},
            status_code=401,
        )
    user = db.get(AdminUser, challenge.admin_user_id)
    valid = bool(user) and (
        verify_totp(user, code, settings) or consume_recovery_code(db, user, code)
    )
    if not valid:
        record_failed_attempt(db, challenge)
        return templates.TemplateResponse(
            request,
            "admin/login_mfa.html",
            {"request": request, "challenge_token": challenge_token, "next": _safe_next(next), "error": "Invalid code"},
            status_code=401,
        )
    consume_challenge(db, challenge)
    token, record = create_session(db, user, settings.session_ttl_minutes)
    record_audit(db, "admin.login_mfa", "admin", actor_admin_id=user.id, target_id=user.id)
    db.commit()
    response = RedirectResponse(_safe_next(next), status_code=303)
    _set_cookie(response, token, settings)
    return response


@router.post("/logout")
def logout(
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    context.session.revoked_at = utcnow()
    record_audit(db, "admin.logout", "admin", actor_admin_id=context.user.id, target_id=context.user.id)
    db.commit()
    response = RedirectResponse("/admin/login", status_code=303)
    response.delete_cookie(SESSION_COOKIE, path="/")
    return response


@router.get("/password")
def password_page(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
):
    return templates.TemplateResponse(request, "admin/password_change.html", _context(request, context.user, context.session, error=None))


@router.post("/password")
def password_submit(
    request: Request,
    current_password: str = Form(...),
    new_password: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    try:
        change_own_password(db, context.user, current_password, new_password, context.session.id)
    except AdminUserError as error:
        return templates.TemplateResponse(
            request,
            "admin/password_change.html",
            _context(request, context.user, context.session, error=str(error)),
            status_code=400,
        )
    return RedirectResponse("/admin", status_code=303)


@router.get("/security")
def security_page(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
):
    return templates.TemplateResponse(
        request,
        "admin/security.html",
        _context(request, context.user, context.session, enrollment=None, recovery_codes=None, error=None),
    )


@router.post("/security/enroll")
def security_enroll(
    request: Request,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    settings = request.app.state.settings
    secret, uri = start_enrollment(db, context.user, settings)
    import segno
    qr_svg = segno.make(uri).svg_inline()
    return templates.TemplateResponse(
        request,
        "admin/security.html",
        _context(
            request,
            context.user,
            context.session,
            enrollment={"secret": secret, "uri": uri, "qr_svg": qr_svg},
            recovery_codes=None,
            error=None,
        ),
    )


@router.post("/security/confirm")
def security_confirm(
    request: Request,
    code: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    settings = request.app.state.settings
    try:
        codes = confirm_enrollment(db, context.user, code, settings)
    except MfaError as error:
        return templates.TemplateResponse(
            request,
            "admin/security.html",
            _context(request, context.user, context.session, enrollment=None, recovery_codes=None, error=str(error)),
            status_code=400,
        )
    record_audit(db, "admin.mfa_enable", "admin", actor_admin_id=context.user.id, target_id=context.user.id)
    db.commit()
    return templates.TemplateResponse(
        request,
        "admin/security.html",
        _context(request, context.user, context.session, enrollment=None, recovery_codes=codes, error=None),
    )


@router.post("/security/disable")
def security_disable(
    request: Request,
    current_password: str = Form(...),
    code: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    settings = request.app.state.settings
    if not verify_password(current_password, context.user.password_hash) or not (
        verify_totp(context.user, code, settings)
        or consume_recovery_code(db, context.user, code)
    ):
        return templates.TemplateResponse(
            request,
            "admin/security.html",
            _context(request, context.user, context.session, enrollment=None, recovery_codes=None, error="Password or code is incorrect"),
            status_code=400,
        )
    disable_mfa(db, context.user)
    record_audit(db, "admin.mfa_disable", "admin", actor_admin_id=context.user.id, target_id=context.user.id)
    db.commit()
    return RedirectResponse("/admin/security", status_code=303)


@router.post("/security/recovery-codes")
def security_recovery_codes(
    request: Request,
    current_password: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    if not verify_password(current_password, context.user.password_hash):
        return templates.TemplateResponse(
            request,
            "admin/security.html",
            _context(request, context.user, context.session, enrollment=None, recovery_codes=None, error="Password is incorrect"),
            status_code=400,
        )
    codes = generate_recovery_codes(db, context.user)
    record_audit(db, "admin.mfa_recovery_codes", "admin", actor_admin_id=context.user.id, target_id=context.user.id)
    db.commit()
    return templates.TemplateResponse(
        request,
        "admin/security.html",
        _context(request, context.user, context.session, enrollment=None, recovery_codes=codes, error=None),
    )
```

- [ ] **Step 6: Create the base and auth templates**

Create `backend/src/nyota_control/templates/admin/base.html`:

```html
<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="htmx-config" content='{"allowEval": false}'>
  <title>{% block title %}Nyota Admin{% endblock %}</title>
  <link rel="stylesheet" href="/admin/static/admin.css">
  <script src="/admin/static/htmx.min.js" defer></script>
</head>
<body>
<div class="shell">
  <aside class="sidebar">
    <div class="brand">✦ Nyota Admin</div>
    <a class="nav-link {{ 'active' if request.url.path == '/admin' else '' }}" href="/admin">Overview</a>
    <a class="nav-link {{ 'active' if request.url.path.startswith('/admin/devices') else '' }}" href="/admin/devices">Devices</a>
    <a class="nav-link {{ 'active' if request.url.path.startswith('/admin/tokens') else '' }}" href="/admin/tokens">Enrolment tokens</a>
    <a class="nav-link {{ 'active' if request.url.path.startswith('/admin/policies') else '' }}" href="/admin/policies">Policies</a>
    <a class="nav-link {{ 'active' if request.url.path.startswith('/admin/allowlist') else '' }}" href="/admin/allowlist">Allowlist</a>
    <a class="nav-link {{ 'active' if request.url.path.startswith('/admin/system') else '' }}" href="/admin/system">System</a>
    <a class="nav-link {{ 'active' if request.url.path.startswith('/admin/audit') else '' }}" href="/admin/audit">Audit</a>
    <a class="nav-link {{ 'active' if request.url.path.startswith('/admin/security') else '' }}" href="/admin/security">Security</a>
    {% if user.role == 'owner' %}
    <a class="nav-link {{ 'active' if request.url.path.startswith('/admin/users') else '' }}" href="/admin/users">Admin users</a>
    <a class="nav-link {{ 'active' if request.url.path.startswith('/admin/query-log') else '' }}" href="/admin/query-log">Query log</a>
    {% endif %}
  </aside>
  <div class="main">
    <header class="topbar">
      <div class="spacer"></div>
      <span class="muted">{{ user.username }} · {{ user.role }}</span>
      <form method="post" action="/admin/logout" style="display:inline">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <button type="submit">Sign out</button>
      </form>
    </header>
    <main class="content">
      {% if request.query_params.get('notice') %}<p class="notice">{{ request.query_params.get('notice') }}</p>{% endif %}
      {% if request.query_params.get('error') %}<p class="error">{{ request.query_params.get('error') }}</p>{% endif %}
      {% block content %}{% endblock %}
    </main>
  </div>
</div>
</body>
</html>
```

Create `backend/src/nyota_control/templates/admin/login.html`:

```html
<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Sign in · Nyota Admin</title>
  <link rel="stylesheet" href="/admin/static/admin.css">
</head>
<body>
<div class="login-wrap">
  <div class="login-card">
    <div class="brand">✦ Nyota Admin</div>
    <h1>Sign in</h1>
    {% if error %}<p class="error">{{ error }}</p>{% endif %}
    <form method="post" action="/admin/login">
      <input type="hidden" name="next" value="{{ next }}">
      <label for="username">Username</label>
      <input id="username" name="username" autocomplete="username" required>
      <label for="password">Password</label>
      <input id="password" name="password" type="password" autocomplete="current-password" required>
      <button class="primary" type="submit">Continue</button>
    </form>
  </div>
</div>
</body>
</html>
```

Create `backend/src/nyota_control/templates/admin/login_mfa.html`:

```html
<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Authenticator · Nyota Admin</title>
  <link rel="stylesheet" href="/admin/static/admin.css">
</head>
<body>
<div class="login-wrap">
  <div class="login-card">
    <div class="brand">✦ Nyota Admin</div>
    <h1>Authenticator code</h1>
    <p class="muted">Enter the 6-digit code from your authenticator app, or a recovery code.</p>
    {% if error %}<p class="error">{{ error }}</p>{% endif %}
    <form method="post" action="/admin/login/mfa">
      <input type="hidden" name="challenge_token" value="{{ challenge_token }}">
      <input type="hidden" name="next" value="{{ next }}">
      <label for="code">Code</label>
      <input id="code" name="code" autocomplete="one-time-code" required autofocus>
      <button class="primary" type="submit">Verify</button>
    </form>
  </div>
</div>
</body>
</html>
```

Create `backend/src/nyota_control/templates/admin/password_change.html`:

```html
{% extends "admin/base.html" %}
{% block title %}Change password · Nyota Admin{% endblock %}
{% block content %}
<h1>Change password</h1>
{% if user.must_change_password %}<p class="muted">You must set a new password before continuing.</p>{% endif %}
{% if error %}<p class="error">{{ error }}</p>{% endif %}
<form method="post" action="/admin/password">
  <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
  <label for="current_password">Current password</label>
  <input id="current_password" name="current_password" type="password" required>
  <label for="new_password">New password (at least 12 characters)</label>
  <input id="new_password" name="new_password" type="password" minlength="12" required>
  <button class="primary" type="submit">Update password</button>
</form>
{% endblock %}
```

Create `backend/src/nyota_control/templates/admin/security.html`:

```html
{% extends "admin/base.html" %}
{% block title %}Security · Nyota Admin{% endblock %}
{% block content %}
<h1>Security</h1>
{% if error %}<p class="error">{{ error }}</p>{% endif %}
<div class="card">
  <h2>Authenticator app</h2>
  <p class="muted">Status: <span class="pill {{ 'ok' if user.mfa_enabled else 'warn' }}">{{ 'Enabled' if user.mfa_enabled else 'Not enabled' }}</span></p>
  {% if not user.mfa_enabled and not enrollment %}
  <form method="post" action="/admin/security/enroll">
    <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
    <button class="primary" type="submit">Set up authenticator</button>
  </form>
  {% endif %}
  {% if enrollment %}
  <p>Scan this QR in your authenticator app, or enter the secret manually:</p>
  <div class="qr">{{ enrollment.qr_svg | safe }}</div>
  <pre>{{ enrollment.secret }}</pre>
  <form method="post" action="/admin/security/confirm">
    <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
    <label for="code">Code from the app</label>
    <input id="code" name="code" required>
    <button class="primary" type="submit">Enable MFA</button>
  </form>
  {% endif %}
  {% if user.mfa_enabled %}
  <div class="actions">
    <form method="post" action="/admin/security/recovery-codes">
      <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
      <label for="recovery_password">Current password</label>
      <input id="recovery_password" name="current_password" type="password" required>
      <button type="submit">Regenerate recovery codes</button>
    </form>
    <form method="post" action="/admin/security/disable">
      <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
      <label for="disable_password">Current password</label>
      <input id="disable_password" name="current_password" type="password" required>
      <label for="disable_code">Authenticator or recovery code</label>
      <input id="disable_code" name="code" required>
      <button class="danger" type="submit">Disable MFA</button>
    </form>
  </div>
  {% endif %}
  {% if recovery_codes %}
  <h2>Recovery codes</h2>
  <p class="error">Store these now. They are shown once.</p>
  <pre>{% for code in recovery_codes %}{{ code }}
{% endfor %}</pre>
  {% endif %}
</div>
{% endblock %}
```

- [ ] **Step 7: Register the UI router and static files**

Modify `main.py`:

```python
from pathlib import Path

from fastapi.staticfiles import StaticFiles

from nyota_control.admin.auth import router as admin_ui_router

    app.mount(
        "/admin/static",
        StaticFiles(directory=str(Path(__file__).resolve().parent / "static")),
        name="admin-static",
    )
    app.include_router(admin_ui_router)
```

- [ ] **Step 8: Run the test to verify it passes**

```bash
cd backend
uv run pytest tests/integration/test_admin_ui_auth.py -v
```

Expected: both tests pass.

- [ ] **Step 9: Commit**

```bash
git add backend/src/nyota_control/admin backend/src/nyota_control/templates \
  backend/src/nyota_control/static backend/src/nyota_control/main.py \
  backend/tests/integration/test_admin_ui_auth.py
git commit -m "feat: add admin UI foundation and MFA login pages"
```

---

### Task 6: Overview, devices, tokens and policies pages

**Files:**
- Create: `backend/src/nyota_control/admin/routes.py`
- Create: `backend/src/nyota_control/templates/admin/overview.html`
- Create: `backend/src/nyota_control/templates/admin/devices.html`
- Create: `backend/src/nyota_control/templates/admin/device_detail.html`
- Create: `backend/src/nyota_control/templates/admin/tokens.html`
- Create: `backend/src/nyota_control/templates/admin/policies.html`
- Create: `backend/src/nyota_control/templates/admin/partials/device_rows.html`
- Create: `backend/src/nyota_control/templates/admin/partials/token_result.html`
- Modify: `backend/src/nyota_control/admin/auth.py` (include routes)
- Test: `backend/tests/integration/test_admin_ui_pages.py`

**Interfaces:**
- Produces:
  - `GET /admin`, `/admin/devices`, `/admin/devices/{id}`, `/admin/tokens`,
    `/admin/policies`
  - Device rename/revoke/rotate form actions
  - Token create and policy update actions
- Consumes: `build_overview`, `policy_for_device`, `rename_device`,
  `revoke_device`, `rotate_device_key`, `create_enrolment_token`,
  `update_policy`.

- [ ] **Step 1: Write the failing page test**

Create `backend/tests/integration/test_admin_ui_pages.py`:

```python
from nyota_control.db.models import AdminUser, Device, Policy
from nyota_control.security import hash_password

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


def _seed(db_session):
    admin = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
    )
    policy = Policy(
        name="aggressive",
        filtering_profile="aggressive",
        enabled_categories=["advertising"],
        is_default=True,
    )
    db_session.add_all([admin, policy])
    db_session.flush()
    db_session.add(
        Device(
            id="device-1",
            display_name="Living Room",
            device_public_key=KEY,
            tunnel_address="10.66.0.2",
            status="active",
            policy_id=policy.id,
        )
    )
    db_session.commit()
    return admin


def _login(client):
    return client.post(
        "/admin/login",
        data={"username": "owner", "password": "correct horse"},
        follow_redirects=False,
    )


def test_core_pages_and_actions(client, db_session):
    _seed(db_session)
    _login(client)

    assert client.get("/admin").status_code == 200
    devices = client.get("/admin/devices")
    assert devices.status_code == 200
    assert "Living Room" in devices.text
    assert client.get("/admin/devices/device-1").status_code == 200
    assert client.get("/admin/tokens").status_code == 200
    assert client.get("/admin/policies").status_code == 200
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
cd backend
uv run pytest tests/integration/test_admin_ui_pages.py -v
```

Expected: 404 because the page routes do not exist.

- [ ] **Step 3: Implement the page routes**

Create `backend/src/nyota_control/admin/routes.py`:

```python
from fastapi import APIRouter, Depends, Form, HTTPException, Request
from fastapi.responses import RedirectResponse
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.admin.csrf import require_form_csrf
from nyota_control.admin.page_auth import require_admin_page
from nyota_control.admin.templates import templates
from nyota_control.api.deps import AdminContext
from nyota_control.db.models import Device, EnrolmentToken, Policy
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import PolicyUpdateRequest
from nyota_control.schemas.device import RotateKeyRequest
from nyota_control.services.devices import (
    policy_for_device,
    rename_device,
    revoke_device,
    rotate_device_key,
)
from nyota_control.services.enrolment import (
    PeerUnavailable,
    create_enrolment_token,
)
from nyota_control.services.overview import build_overview
from nyota_control.services.policies import update_policy

router = APIRouter(prefix="/admin", tags=["admin-pages"])


def _ctx(request: Request, context: AdminContext, **extra):
    return {"request": request, "user": context.user, "csrf_token": context.session.csrf_token, **extra}


def _wants_partial(request: Request) -> bool:
    return request.headers.get("HX-Request") == "true"


@router.get("")
def overview(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    data = build_overview(db, request.app.state.peer_manager, request.app.state.adguard_client)
    return templates.TemplateResponse(
        request,
        "admin/overview.html",
        _ctx(request, context, overview=data),
    )


@router.get("/devices")
def devices(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    records = db.scalars(select(Device).order_by(Device.created_at.desc())).all()
    rows = [
        {
            "device": device,
            "policy": policy_for_device(db, device),
            "peer_present": device.device_public_key in request.app.state.peer_manager.list_peers(),
        }
        for device in records
    ]
    template = "admin/partials/device_rows.html" if _wants_partial(request) else "admin/devices.html"
    return templates.TemplateResponse(request, template, _ctx(request, context, rows=rows))


@router.get("/devices/{device_id}")
def device_detail(
    device_id: str,
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    policy = policy_for_device(db, device)
    try:
        peer_present = device.device_public_key in request.app.state.peer_manager.list_peers()
    except Exception:
        peer_present = False
    return templates.TemplateResponse(
        request,
        "admin/device_detail.html",
        _ctx(request, context, device=device, policy=policy, peer_present=peer_present),
    )


@router.post("/devices/{device_id}/rename")
def device_rename(
    device_id: str,
    request: Request,
    display_name: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    rename_device(db, device, display_name.strip(), context.user.id)
    return RedirectResponse("/admin/devices/" + device_id, status_code=303)


@router.post("/devices/{device_id}/revoke")
def device_revoke(
    device_id: str,
    request: Request,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    try:
        revoke_device(db, request.app.state.peer_manager, device, context.user.id)
    except PeerUnavailable as error:
        raise HTTPException(status_code=503, detail=str(error)) from error
    return RedirectResponse("/admin/devices", status_code=303)


@router.post("/devices/{device_id}/rotate-key")
def device_rotate(
    device_id: str,
    request: Request,
    device_public_key: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    try:
        rotate_device_key(
            db,
            request.app.state.peer_manager,
            device,
            RotateKeyRequest(device_public_key=device_public_key),
            context.user.id,
        )
    except Exception as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    return RedirectResponse("/admin/devices/" + device_id, status_code=303)


@router.get("/tokens")
def tokens(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    records = db.scalars(select(EnrolmentToken).order_by(EnrolmentToken.created_at.desc())).all()
    return templates.TemplateResponse(request, "admin/tokens.html", _ctx(request, context, tokens=records, new_token=None))


@router.post("/tokens")
def create_token(
    request: Request,
    display_name: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    token, record = create_enrolment_token(db, context.user.id, display_name.strip())
    if _wants_partial(request):
        return templates.TemplateResponse(
            request,
            "admin/partials/token_result.html",
            {"request": request, "token": token, "record": record},
        )
    records = db.scalars(select(EnrolmentToken).order_by(EnrolmentToken.created_at.desc())).all()
    return templates.TemplateResponse(
        request,
        "admin/tokens.html",
        _ctx(request, context, tokens=records, new_token={"token": token, "record": record}),
    )


@router.get("/policies")
def policies(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    records = db.scalars(select(Policy).order_by(Policy.name)).all()
    return templates.TemplateResponse(request, "admin/policies.html", _ctx(request, context, policies=records))


@router.post("/policies/{policy_id}")
async def update_policy_page(
    policy_id: str,
    request: Request,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    policy = db.get(Policy, policy_id)
    if policy is None:
        raise HTTPException(status_code=404, detail="Policy not found")
    form = await request.form()
    categories = [value for value in form.getlist("categories") if value]
    is_default = form.get("is_default") == "1"
    payload = PolicyUpdateRequest(
        enabled_categories=categories,
        is_default=is_default if is_default else None,
    )
    update_policy(db, policy, payload, context.user.id)
    return RedirectResponse("/admin/policies", status_code=303)
```

Include the router in `admin/auth.py` or `main.py`:

```python
from nyota_control.admin.routes import router as admin_pages_router

app.include_router(admin_pages_router)
```

Use `main.py` to include it once.

- [ ] **Step 4: Create the page templates**

Create `backend/src/nyota_control/templates/admin/overview.html`:

```html
{% extends "admin/base.html" %}
{% block title %}Overview · Nyota Admin{% endblock %}
{% block content %}
<h1>Overview</h1>
<p class="muted">Family TV status and control-plane health.</p>
<div class="cards">
  <div class="card"><div class="muted">Devices</div><div class="value">{{ overview.devices.total }}</div></div>
  <div class="card"><div class="muted">Active</div><div class="value">{{ overview.devices.active }}</div></div>
  <div class="card"><div class="muted">Recently seen</div><div class="value">{{ overview.devices.recently_seen }}</div></div>
  <div class="card"><div class="muted">Revoked</div><div class="value">{{ overview.devices.revoked }}</div></div>
  <div class="card"><div class="muted">WireGuard peers</div><div class="value">{{ overview.wireguard.peer_count }}</div></div>
  <div class="card"><div class="muted">AdGuard</div><div class="value">{{ 'Healthy' if overview.adguard.healthy else 'Unavailable' }}</div></div>
</div>
<h2>Default policy</h2>
<p>{{ overview.default_policy or 'Not configured' }}</p>
{% endblock %}
```

Create `backend/src/nyota_control/templates/admin/devices.html`:

```html
{% extends "admin/base.html" %}
{% block title %}Devices · Nyota Admin{% endblock %}
{% block content %}
<h1>Devices</h1>
<p class="muted">Enrolled TVs and their last-known state.</p>
<table>
  <thead><tr><th>Name</th><th>Status</th><th>Tunnel</th><th>Last seen</th><th>Policy</th><th></th></tr></thead>
  <tbody>{% include "admin/partials/device_rows.html" %}</tbody>
</table>
{% endblock %}
```

Create `backend/src/nyota_control/templates/admin/partials/device_rows.html`:

```html
{% for row in rows %}
<tr>
  <td><a href="/admin/devices/{{ row.device.id }}">{{ row.device.display_name }}</a></td>
  <td><span class="pill {{ 'ok' if row.device.status == 'active' else 'err' }}">{{ row.device.status }}</span></td>
  <td>{{ row.device.tunnel_address }}</td>
  <td>{{ row.device.last_seen_at | dt }}</td>
  <td>{{ row.policy.name }}</td>
  <td><a class="button" href="/admin/devices/{{ row.device.id }}">Open</a></td>
</tr>
{% else %}
<tr><td colspan="6" class="muted">No devices enrolled yet.</td></tr>
{% endfor %}
```

Create `backend/src/nyota_control/templates/admin/device_detail.html`:

```html
{% extends "admin/base.html" %}
{% block title %}{{ device.display_name }} · Nyota Admin{% endblock %}
{% block content %}
<h1>{{ device.display_name }}</h1>
<p class="muted">Tunnel {{ device.tunnel_address }} · policy {{ policy.name }} v{{ policy.config_version }}</p>
<div class="cards">
  <div class="card"><div class="muted">Status</div><div class="value">{{ device.status }}</div></div>
  <div class="card"><div class="muted">Peer present</div><div class="value">{{ 'Yes' if peer_present else 'No' }}</div></div>
  <div class="card"><div class="muted">Last seen</div><div class="value">{{ device.last_seen_at | dt }}</div></div>
  <div class="card"><div class="muted">App / Android</div><div class="value">{{ device.app_version or '—' }} / {{ device.android_version or '—' }}</div></div>
</div>
<h2>Public key</h2>
<pre>{{ device.device_public_key }}</pre>
<h2>Rename</h2>
<form method="post" action="/admin/devices/{{ device.id }}/rename">
  <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
  <label for="display_name">Display name</label>
  <input id="display_name" name="display_name" value="{{ device.display_name }}" required>
  <button class="primary" type="submit">Save name</button>
</form>
<h2>Rotate key</h2>
<form method="post" action="/admin/devices/{{ device.id }}/rotate-key">
  <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
  <label for="device_public_key">New WireGuard public key</label>
  <input id="device_public_key" name="device_public_key" required>
  <button type="submit">Rotate key</button>
</form>
<h2>Revoke</h2>
<p class="muted">Revocation removes the peer and invalidates all device credentials.</p>
<form method="post" action="/admin/devices/{{ device.id }}/revoke">
  <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
  <button class="danger" type="submit">Revoke device</button>
</form>
{% endblock %}
```

Create `backend/src/nyota_control/templates/admin/tokens.html`:

```html
{% extends "admin/base.html" %}
{% block title %}Enrolment tokens · Nyota Admin{% endblock %}
{% block content %}
<h1>Enrolment tokens</h1>
{% if new_token %}
<div class="card">
  <h2>Token created</h2>
  <p class="error">Copy this now. It is shown once.</p>
  <pre>{{ new_token.token }}</pre>
  <p class="muted">Expires {{ new_token.record.expires_at | dt }}</p>
</div>
{% endif %}
<form method="post" action="/admin/tokens">
  <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
  <label for="display_name">TV name</label>
  <input id="display_name" name="display_name" required>
  <button class="primary" type="submit">Create token</button>
</form>
<h2>Recent tokens</h2>
<table>
  <thead><tr><th>Name</th><th>Created</th><th>Expires</th><th>Redeemed</th></tr></thead>
  <tbody>
  {% for token in tokens %}
  <tr><td>{{ token.display_name }}</td><td>{{ token.created_at | dt }}</td><td>{{ token.expires_at | dt }}</td><td>{{ token.redeemed_at | dt }}</td></tr>
  {% else %}
  <tr><td colspan="4" class="muted">No tokens yet.</td></tr>
  {% endfor %}
  </tbody>
</table>
{% endblock %}
```

Create `backend/src/nyota_control/templates/admin/partials/token_result.html`:

```html
<div class="card">
  <h2>Token created</h2>
  <p class="error">Copy this now. It is shown once.</p>
  <pre>{{ token }}</pre>
  <p class="muted">Expires {{ record.expires_at | dt }}</p>
</div>
```

Create `backend/src/nyota_control/templates/admin/policies.html`:

```html
{% extends "admin/base.html" %}
{% block title %}Policies · Nyota Admin{% endblock %}
{% block content %}
<h1>Policies</h1>
{% for policy in policies %}
<div class="card">
  <h2>{{ policy.name }} <span class="pill {{ 'ok' if policy.is_default else '' }}">{{ 'Default' if policy.is_default else 'Optional' }}</span></h2>
  <p class="muted">Config version {{ policy.config_version }}</p>
  <form method="post" action="/admin/policies/{{ policy.id }}">
    <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
    <label><input type="checkbox" name="is_default" value="1" {{ 'checked' if policy.is_default else '' }}> Default policy</label>
    {% for category in ['advertising', 'tracking', 'analytics', 'telemetry', 'malware', 'phishing'] %}
    <label><input type="checkbox" name="categories" value="{{ category }}" {{ 'checked' if category in policy.enabled_categories else '' }}> {{ category|capitalize }}</label>
    {% endfor %}
    <button class="primary" type="submit">Save policy</button>
  </form>
</div>
{% endfor %}
{% endblock %}
```

- [ ] **Step 5: Include the pages router**

In `main.py`:

```python
from nyota_control.admin.routes import router as admin_pages_router

app.include_router(admin_pages_router)
```

- [ ] **Step 6: Run the test to verify it passes**

```bash
cd backend
uv run pytest tests/integration/test_admin_ui_pages.py tests/integration/test_admin_ui_auth.py -v
```

Expected: all tests pass.

- [ ] **Step 7: Commit**

```bash
git add backend/src/nyota_control/admin backend/src/nyota_control/templates \
  backend/src/nyota_control/main.py backend/tests/integration/test_admin_ui_pages.py
git commit -m "feat: add overview, device, token and policy admin pages"
```

---

### Task 7: Allowlist, system, audit, admin-user, security and query-log pages

**Files:**
- Modify: `backend/src/nyota_control/admin/csrf.py`
- Modify: `backend/src/nyota_control/admin/routes.py`
- Create: `backend/src/nyota_control/templates/admin/allowlist.html`
- Create: `backend/src/nyota_control/templates/admin/system.html`
- Create: `backend/src/nyota_control/templates/admin/audit.html`
- Create: `backend/src/nyota_control/templates/admin/users.html`
- Create: `backend/src/nyota_control/templates/admin/query_log.html`
- Create: `backend/src/nyota_control/templates/admin/partials/allowlist_rows.html`
- Create: `backend/src/nyota_control/templates/admin/partials/system_metrics.html`
- Test: `backend/tests/integration/test_admin_ui_admin_pages.py`

**Interfaces:**
- Produces:
  - `require_owner_form` dependency
  - `/admin/allowlist`, `/admin/system`, `/admin/audit`, `/admin/users`,
    `/admin/query-log` pages and form actions
- Consumes: allowlist/system/query-log/admin-user services, `AuditEvent`.

- [ ] **Step 1: Write the failing page test**

Create `backend/tests/integration/test_admin_ui_admin_pages.py`:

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
    login = client.post(
        "/admin/login",
        data={"username": "owner", "password": "correct horse"},
        follow_redirects=False,
    )
    assert login.status_code == 303
    page = client.get("/admin/allowlist")
    assert page.status_code == 200
    csrf = page.text.split('name="csrf_token" value="', 1)[1].split('"', 1)[0]
    return csrf


def test_admin_pages_and_actions(client, db_session):
    csrf = _login(client, db_session)

    assert client.get("/admin/system").status_code == 200
    assert client.get("/admin/audit").status_code == 200
    assert client.get("/admin/users").status_code == 200
    assert client.get("/admin/query-log").status_code == 200

    created = client.post(
        "/admin/allowlist",
        data={"csrf_token": csrf, "domain": "example.com", "reason": "School portal"},
        follow_redirects=False,
    )
    assert created.status_code == 303
    page = client.get("/admin/allowlist")
    assert "example.com" in page.text

    user = client.post(
        "/admin/users",
        data={"csrf_token": csrf, "username": "alex", "role": "admin"},
        follow_redirects=False,
    )
    assert user.status_code == 200
    assert "Temporary password" in user.text
    assert "alex" in user.text
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
cd backend
uv run pytest tests/integration/test_admin_ui_admin_pages.py -v
```

Expected: 404 because the pages do not exist.

- [ ] **Step 3: Add the owner form dependency**

Append to `backend/src/nyota_control/admin/csrf.py`:

```python
from nyota_control.admin.page_auth import require_owner_page


def require_owner_form(
    csrf_token: str = Form(...),
    context: AdminContext = Depends(require_owner_page),
) -> AdminContext:
    if not constant_time_equal(csrf_token, context.session.csrf_token):
        raise HTTPException(status_code=403, detail="Invalid CSRF token")
    return context
```

- [ ] **Step 4: Extend the page routes**

Append to `backend/src/nyota_control/admin/routes.py`:

```python
import time

from nyota_control.admin.csrf import require_owner_form
from nyota_control.admin.page_auth import require_owner_page
from nyota_control.db.models import AuditEvent
from nyota_control.schemas.admin import AdminUserCreateRequest, AdminUserUpdateRequest
from nyota_control.services.admin_users import (
    AdminUserError,
    create_admin_user,
    reset_admin_mfa,
    reset_admin_password,
    update_admin_user,
)
from nyota_control.services.allowlist import (
    AdGuardApplyError,
    AllowlistError,
    apply_allowlist,
    create_allowlist_entry,
    delete_allowlist_entry,
)
from nyota_control.services.query_log import (
    QueryLogError,
    clear_query_log,
    get_query_log_settings,
    recent_queries,
    set_query_log_enabled,
)
from nyota_control.services.system_status import build_system_status
from nyota_control.db.models import AllowlistEntry, AdminUser


@router.get("/allowlist")
def allowlist_page(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    entries = db.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain)).all()
    template = "admin/partials/allowlist_rows.html" if _wants_partial(request) else "admin/allowlist.html"
    return templates.TemplateResponse(request, template, _ctx(request, context, entries=entries, error=None))


@router.post("/allowlist")
def allowlist_add(
    request: Request,
    domain: str = Form(...),
    reason: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    try:
        create_allowlist_entry(db, domain, reason, context.user.id)
    except (AllowlistError, ValueError) as error:
        entries = db.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain)).all()
        return templates.TemplateResponse(
            request,
            "admin/allowlist.html",
            _ctx(request, context, entries=entries, error=str(error)),
            status_code=400,
        )
    return RedirectResponse("/admin/allowlist", status_code=303)


@router.post("/allowlist/{entry_id}/delete")
def allowlist_delete(
    entry_id: str,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    entry = db.get(AllowlistEntry, entry_id)
    if entry is None:
        raise HTTPException(status_code=404, detail="Allowlist entry not found")
    delete_allowlist_entry(db, entry, context.user.id)
    return RedirectResponse("/admin/allowlist", status_code=303)


@router.post("/allowlist/apply")
def allowlist_apply(
    request: Request,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    try:
        apply_allowlist(db, request.app.state.adguard_client, context.user.id)
    except AdGuardApplyError as error:
        raise HTTPException(status_code=503, detail=str(error)) from error
    return RedirectResponse("/admin/allowlist", status_code=303)


@router.get("/system")
def system_page(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    data = build_system_status(
        db,
        request.app.state.settings,
        request.app.state.peer_manager,
        request.app.state.adguard_client,
    )
    template = "admin/partials/system_metrics.html" if _wants_partial(request) else "admin/system.html"
    return templates.TemplateResponse(request, template, _ctx(request, context, system=data))


@router.get("/audit")
def audit_page(
    request: Request,
    limit: int = 100,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    events = db.scalars(
        select(AuditEvent).order_by(AuditEvent.created_at.desc()).limit(min(max(limit, 1), 200))
    ).all()
    return templates.TemplateResponse(request, "admin/audit.html", _ctx(request, context, events=events))


@router.get("/users")
def users_page(
    request: Request,
    context: AdminContext = Depends(require_owner_page),
    db: Session = Depends(get_db),
):
    users = db.scalars(select(AdminUser).order_by(AdminUser.username)).all()
    return templates.TemplateResponse(
        request,
        "admin/users.html",
        _ctx(request, context, users=users, temporary_password=None),
    )


@router.post("/users")
def users_create(
    request: Request,
    username: str = Form(...),
    role: str = Form(...),
    context: AdminContext = Depends(require_owner_form),
    db: Session = Depends(get_db),
):
    try:
        _, temporary_password = create_admin_user(db, username, role, context.user.id)
    except AdminUserError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    users = db.scalars(select(AdminUser).order_by(AdminUser.username)).all()
    return templates.TemplateResponse(
        request,
        "admin/users.html",
        _ctx(request, context, users=users, temporary_password=temporary_password),
    )


@router.post("/users/{user_id}/update")
def users_update(
    user_id: str,
    request: Request,
    role: str = Form(...),
    is_active: str = Form("0"),
    context: AdminContext = Depends(require_owner_form),
    db: Session = Depends(get_db),
):
    user = db.get(AdminUser, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    try:
        update_admin_user(
            db,
            user,
            AdminUserUpdateRequest(role=role, is_active=is_active == "1"),
            context.user.id,
        )
    except AdminUserError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    return RedirectResponse("/admin/users", status_code=303)


@router.post("/users/{user_id}/reset-mfa")
def users_reset_owner_mfa(
    user_id: str,
    context: AdminContext = Depends(require_owner_form),
    db: Session = Depends(get_db),
):
    user = db.get(AdminUser, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    reset_admin_mfa(db, user, context.user.id)
    return RedirectResponse("/admin/users", status_code=303)


@router.get("/query-log")
def query_log_page(
    request: Request,
    context: AdminContext = Depends(require_owner_page),
    db: Session = Depends(get_db),
):
    settings_row = get_query_log_settings(db)
    queries = []
    error = None
    if settings_row.enabled:
        try:
            queries = recent_queries(db, request.app.state.adguard_client, int(time.time()) - 86400)
        except QueryLogError as exc:
            error = str(exc)
    return templates.TemplateResponse(
        request,
        "admin/query_log.html",
        _ctx(request, context, settings=settings_row, queries=queries, error=error),
    )


@router.post("/query-log/settings")
def query_log_settings(
    request: Request,
    enabled: str = Form("0"),
    context: AdminContext = Depends(require_owner_form),
    db: Session = Depends(get_db),
):
    set_query_log_enabled(db, enabled == "1", context.user.id)
    return RedirectResponse("/admin/query-log", status_code=303)


@router.post("/query-log/clear")
def query_log_clear(
    request: Request,
    context: AdminContext = Depends(require_owner_form),
    db: Session = Depends(get_db),
):
    try:
        clear_query_log(db, request.app.state.adguard_client, context.user.id)
    except QueryLogError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
    return RedirectResponse("/admin/query-log", status_code=303)
```

@router.post("/users/{user_id}/reset-password")
def users_reset_password(
    user_id: str,
    request: Request,
    context: AdminContext = Depends(require_owner_form),
    db: Session = Depends(get_db),
):
    user = db.get(AdminUser, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    password = reset_admin_password(db, user, context.user.id)
    users = db.scalars(select(AdminUser).order_by(AdminUser.username)).all()
    return templates.TemplateResponse(
        request,
        "admin/users.html",
        _ctx(request, context, users=users, temporary_password=password),
    )
```

- [ ] **Step 5: Create the remaining templates**

Create `backend/src/nyota_control/templates/admin/allowlist.html`:

```html
{% extends "admin/base.html" %}
{% block title %}Allowlist · Nyota Admin{% endblock %}
{% block content %}
<h1>Allowlist</h1>
{% if error %}<p class="error">{{ error }}</p>{% endif %}
<form method="post" action="/admin/allowlist">
  <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
  <label for="domain">Exact domain</label>
  <input id="domain" name="domain" placeholder="example.com" required>
  <label for="reason">Reason</label>
  <textarea id="reason" name="reason" required></textarea>
  <button class="primary" type="submit">Add domain</button>
</form>
<div class="actions">
  <form method="post" action="/admin/allowlist/apply">
    <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
    <button type="submit">Apply to AdGuard</button>
  </form>
</div>
<table>
  <thead><tr><th>Domain</th><th>Reason</th><th>Created</th><th>Sync</th><th></th></tr></thead>
  <tbody>{% include "admin/partials/allowlist_rows.html" %}</tbody>
</table>
{% endblock %}
```

Create `backend/src/nyota_control/templates/admin/partials/allowlist_rows.html`:

```html
{% for entry in entries %}
<tr>
  <td>{{ entry.domain }}</td>
  <td>{{ entry.reason }}</td>
  <td>{{ entry.created_at | dt }}</td>
  <td><span class="pill {{ 'ok' if entry.sync_state == 'applied' else 'warn' }}">{{ entry.sync_state }}</span></td>
  <td>
    <form method="post" action="/admin/allowlist/{{ entry.id }}/delete">
      <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
      <button class="danger" type="submit">Remove</button>
    </form>
  </td>
</tr>
{% else %}
<tr><td colspan="5" class="muted">No allowlist entries.</td></tr>
{% endfor %}
```

Create `backend/src/nyota_control/templates/admin/system.html`:

```html
{% extends "admin/base.html" %}
{% block title %}System · Nyota Admin{% endblock %}
{% block content %}
<h1>System health</h1>
<div id="system-metrics">{% include "admin/partials/system_metrics.html" %}</div>
<button hx-get="/admin/system" hx-target="#system-metrics" hx-swap="innerHTML">Refresh</button>
{% endblock %}
```

Create `backend/src/nyota_control/templates/admin/partials/system_metrics.html`:

```html
<div class="cards">
  <div class="card"><div class="muted">API</div><div class="value">{{ system.api.version }}</div><div class="dim">{{ system.api.uptime_seconds }}s uptime</div></div>
  <div class="card"><div class="muted">Database</div><div class="value">{{ 'OK' if system.database.reachable else 'Error' }}</div></div>
  <div class="card"><div class="muted">WireGuard</div><div class="value">{{ 'OK' if system.wireguard.healthy else 'Degraded' }}</div><div class="dim">{{ system.wireguard.peer_count }} peers</div></div>
  <div class="card"><div class="muted">AdGuard</div><div class="value">{{ 'OK' if system.adguard.healthy else 'Unavailable' }}</div></div>
</div>
<h2>Host</h2>
<table>
  <tr><th>Load 1m</th><td>{{ system.host.load_1m if system.host.load_1m is not none else '—' }}</td></tr>
  <tr><th>Memory</th><td>{{ system.host.memory.available_bytes or '—' }} / {{ system.host.memory.total_bytes or '—' }} bytes</td></tr>
  <tr><th>Disk free</th><td>{{ system.host.disk.free_bytes }} / {{ system.host.disk.total_bytes }} bytes</td></tr>
  <tr><th>Backup</th><td>{{ system.backup.status }}</td></tr>
  <tr><th>Upstream DNS</th><td>{{ system.upstream_dns.status }}</td></tr>
</table>
```

Create `backend/src/nyota_control/templates/admin/audit.html`:

```html
{% extends "admin/base.html" %}
{% block title %}Audit · Nyota Admin{% endblock %}
{% block content %}
<h1>Audit log</h1>
<table>
  <thead><tr><th>Time</th><th>Action</th><th>Actor</th><th>Target</th><th>Metadata</th></tr></thead>
  <tbody>
  {% for event in events %}
  <tr><td>{{ event.created_at | dt }}</td><td>{{ event.action }}</td><td>{{ event.actor_admin_id or 'system' }}</td><td>{{ event.target_type }}{% if event.target_id %} / {{ event.target_id }}{% endif %}</td><td><code>{{ event.metadata_json }}</code></td></tr>
  {% else %}
  <tr><td colspan="5" class="muted">No audit events.</td></tr>
  {% endfor %}
  </tbody>
</table>
{% endblock %}
```

Create `backend/src/nyota_control/templates/admin/users.html`:

```html
{% extends "admin/base.html" %}
{% block title %}Admin users · Nyota Admin{% endblock %}
{% block content %}
<h1>Admin users</h1>
{% if temporary_password %}
<div class="card"><h2>Temporary password</h2><p class="error">Shown once. The user must change it at next login.</p><pre>{{ temporary_password }}</pre></div>
{% endif %}
<form method="post" action="/admin/users">
  <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
  <label for="username">Username</label>
  <input id="username" name="username" required>
  <label for="role">Role</label>
  <select id="role" name="role"><option value="admin">admin</option><option value="owner">owner</option></select>
  <button class="primary" type="submit">Create user</button>
</form>
<table>
  <thead><tr><th>Username</th><th>Role</th><th>Active</th><th>MFA</th><th>Actions</th></tr></thead>
  <tbody>
  {% for account in users %}
  <tr>
    <td>{{ account.username }}</td>
    <td>{{ account.role }}</td>
    <td>{{ 'yes' if account.is_active else 'no' }}</td>
    <td>{{ 'enabled' if account.mfa_enabled else 'off' }}</td>
    <td>
      <form method="post" action="/admin/users/{{ account.id }}/update">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <select name="role"><option value="admin" {{ 'selected' if account.role == 'admin' else '' }}>admin</option><option value="owner" {{ 'selected' if account.role == 'owner' else '' }}>owner</option></select>
        <select name="is_active"><option value="1" {{ 'selected' if account.is_active else '' }}>active</option><option value="0" {{ 'selected' if not account.is_active else '' }}>inactive</option></select>
        <button type="submit">Save</button>
      </form>
      <form method="post" action="/admin/users/{{ account.id }}/reset-password">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <button type="submit">Reset password</button>
      </form>
      <form method="post" action="/admin/users/{{ account.id }}/reset-mfa">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <button type="submit">Reset MFA</button>
      </form>
    </td>
  </tr>
  {% endfor %}
  </tbody>
</table>
{% endblock %}
```

Create `backend/src/nyota_control/templates/admin/query_log.html`:

```html
{% extends "admin/base.html" %}
{% block title %}Query log · Nyota Admin{% endblock %}
{% block content %}
<h1>Query log</h1>
<p class="muted">Owner-only, opt-in and capped at 24 hours. Data is read live from AdGuard and never stored by Nyota.</p>
{% if error %}<p class="error">{{ error }}</p>{% endif %}
<form method="post" action="/admin/query-log/settings">
  <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
  <input type="hidden" name="enabled" value="{{ '0' if settings.enabled else '1' }}">
  <button class="primary" type="submit">{{ 'Disable query view' if settings.enabled else 'Enable 24-hour query view' }}</button>
</form>
{% if settings.enabled %}
<form method="post" action="/admin/query-log/clear">
  <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
  <button class="danger" type="submit">Clear AdGuard query log</button>
</form>
<table>
  <thead><tr><th>Domain</th><th>Status</th><th>Time</th></tr></thead>
  <tbody>
  {% for query in queries %}
  <tr><td>{{ query.domain }}</td><td>{{ query.status }}</td><td>{{ query.timestamp }}</td></tr>
  {% else %}
  <tr><td colspan="3" class="muted">No queries returned.</td></tr>
  {% endfor %}
  </tbody>
</table>
{% endif %}
{% endblock %}
```

- [ ] **Step 6: Run the test to verify it passes**

```bash
cd backend
uv run pytest tests/integration/test_admin_ui_admin_pages.py tests/integration/test_admin_ui_pages.py -v
```

Expected: all tests pass.

- [ ] **Step 7: Commit**

```bash
git add backend/src/nyota_control/admin backend/src/nyota_control/templates \
  backend/tests/integration/test_admin_ui_admin_pages.py
git commit -m "feat: add allowlist, system, audit, admin-user and query-log pages"
```

---

### Task 8: HTMX enhancement, security pages tests, docs and final verification

**Files:**
- Modify: `backend/src/nyota_control/admin/routes.py`
- Modify: `backend/src/nyota_control/templates/admin/tokens.html`
- Modify: `backend/src/nyota_control/templates/admin/allowlist.html`
- Modify: `backend/.env.example`
- Modify: `backend/deploy/nyota-control.env.example`
- Modify: `backend/README.md`
- Modify: `README.md`
- Modify: `CHANGELOG.md`
- Test: `backend/tests/integration/test_admin_ui_htmx.py`

**Interfaces:**
- Produces: HTMX partial responses for token creation, allowlist rows and system metrics; documented admin UI; final test run.

- [ ] **Step 1: Write the failing HTMX test**

Create `backend/tests/integration/test_admin_ui_htmx.py`:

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
    page = client.get("/admin/login")
    assert page.status_code == 200
    login = client.post(
        "/admin/login",
        data={"username": "owner", "password": "correct horse"},
        follow_redirects=False,
    )
    assert login.status_code == 303
    page = client.get("/admin/allowlist")
    return page.text.split('name="csrf_token" value="', 1)[1].split('"', 1)[0]


def test_htmx_token_allowlist_and_system_partials(client, db_session):
    csrf = _login(client, db_session)
    headers = {"HX-Request": "true"}

    token = client.post(
        "/admin/tokens",
        data={"csrf_token": csrf, "display_name": "Living Room"},
        headers=headers,
    )
    assert token.status_code == 200
    assert "<!doctype html>" not in token.text.lower()
    assert "Token created" in token.text

    added = client.post(
        "/admin/allowlist",
        data={"csrf_token": csrf, "domain": "example.com", "reason": "School portal"},
        headers=headers,
    )
    assert added.status_code == 200
    assert "example.com" in added.text
    assert "<tbody>" not in added.text

    system = client.get("/admin/system", headers=headers)
    assert system.status_code == 200
    assert "WireGuard" in system.text
    assert "<!doctype html>" not in system.text.lower()
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
cd backend
uv run pytest tests/integration/test_admin_ui_htmx.py -v
```

Expected: token partial passes if Task 6 was applied; allowlist/system partial assertions fail because the routes return full pages.

- [ ] **Step 3: Add allowlist partial responses and HTMX attributes**

Modify `allowlist_add` in `admin/routes.py` so a successful add returns the rows
partial for HTMX:

```python
    if _wants_partial(request):
        entries = db.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain)).all()
        return templates.TemplateResponse(
            request,
            "admin/partials/allowlist_rows.html",
            _ctx(request, context, entries=entries),
        )
    return RedirectResponse("/admin/allowlist", status_code=303)
```

Modify `allowlist_delete` to accept `request: Request` and return the rows
partial when `HX-Request` is true; otherwise redirect:

```python
@router.post("/allowlist/{entry_id}/delete")
def allowlist_delete(
    entry_id: str,
    request: Request,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    entry = db.get(AllowlistEntry, entry_id)
    if entry is None:
        raise HTTPException(status_code=404, detail="Allowlist entry not found")
    delete_allowlist_entry(db, entry, context.user.id)
    if _wants_partial(request):
        entries = db.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain)).all()
        return templates.TemplateResponse(
            request,
            "admin/partials/allowlist_rows.html",
            _ctx(request, context, entries=entries),
        )
    return RedirectResponse("/admin/allowlist", status_code=303)
```

In `templates/admin/allowlist.html`:

- Add `id="token-result"`? No, token template.
- Add `hx-post="/admin/allowlist"`, `hx-target="#allowlist-rows"`, `hx-swap="innerHTML"` to the add form.
- Add `hx-post="/admin/allowlist/{{ entry.id }}/delete"`, `hx-target="#allowlist-rows"`, `hx-swap="innerHTML"` to the delete form in `partials/allowlist_rows.html`.
- Wrap the table body in `<tbody id="allowlist-rows">`.

In `templates/admin/tokens.html`:

- Add `id="token-result"` above the form.
- Add `hx-post="/admin/tokens"`, `hx-target="#token-result"`, `hx-swap="innerHTML"` to the token form.

- [ ] **Step 4: Add a security-page test**

Add to `backend/tests/integration/test_admin_ui_htmx.py`:

```python
def test_security_page_renders_mfa_actions(client, db_session):
    _login(client, db_session)
    page = client.get("/admin/security")
    assert page.status_code == 200
    assert "Authenticator app" in page.text
    assert "Set up authenticator" in page.text
```

- [ ] **Step 5: Run the tests to verify they pass**

```bash
cd backend
uv run pytest tests/integration/test_admin_ui_htmx.py -v
```

Expected: both tests pass.

- [ ] **Step 6: Document the admin UI**

Add to `backend/README.md`:

```markdown
## Admin UI

The private admin UI is served at `/admin` and reuses the API session/CSRF
model. It includes TOTP MFA, owner/admin user management, allowlists, system
health and an owner-only opt-in 24-hour query view.

Set a Fernet key for MFA secrets in `.env`:

```bash
python - <<'PY'
from cryptography.fernet import Fernet
print(Fernet.generate_key().decode())
PY
```

Add it as `NYOTA_MFA_ENCRYPTION_KEY=...`. The key must be backed up with the
database; losing it invalidates enrolled TOTP secrets.
```

Add to `backend/.env.example` and `backend/deploy/nyota-control.env.example`:

```dotenv
NYOTA_MFA_ENCRYPTION_KEY=
```

Add to the root `README.md` under the backend paragraph:

```markdown
- Nyota Admin is served at `/admin` with TOTP MFA, owner/admin user management,
  allowlists, system health and an owner-only opt-in 24-hour query view.
- Live AdGuard writes and query data remain scheduled for sub-project 4.
- Distribution remains sideload-only; no Google Play.
```

Add to `CHANGELOG.md` under `[Unreleased]`:

```markdown
- Added Nyota Admin at `/admin` with dark responsive Jinja2/HTMX pages.
- Added TOTP admin MFA, recovery codes and replay protection.
- Added owner/admin user management and forced password change.
- Added allowlist, system-health and owner-only 24-hour query-view screens/APIs.
- Added admin form CSRF protection and page auth redirects.
```

- [ ] **Step 7: Run the full backend suite**

```bash
cd backend
uv run pytest
```

Expected: all tests pass.

- [ ] **Step 8: Manual browser smoke test**

Run:

```bash
cd backend
uv run uvicorn nyota_control.main:app --reload --host 127.0.0.1 --port 8000
```

Verify in a browser:

1. `/admin` redirects to login.
2. Password login works; MFA enrollment shows QR/secret and confirms with a
   code; recovery codes are shown once.
3. Password change gate works for a temporary-password account.
4. Overview, devices, tokens, policies, allowlist, system, audit, security,
   users and query-log pages render.
5. Allowlist add/delete and system refresh work with and without JavaScript.
6. No external network assets are requested; query view is off by default.

- [ ] **Step 9: Commit**

```bash
git add backend/src/nyota_control/admin backend/src/nyota_control/templates \
  backend/.env.example backend/deploy backend/README.md README.md CHANGELOG.md \
  backend/tests/integration/test_admin_ui_htmx.py
git commit -m "feat: complete admin UI, HTMX partials and documentation"
```

---

## Self-Review

**Spec coverage:**

- Jinja2/vendored HTMX, form-first enhancement: Tasks 5–8.
- TOTP MFA, recovery codes, challenge/replay: Tasks 1–2, 5.
- Owner/admin user management and password change: Task 3.
- Allowlist, system health, query-log settings and AdGuard interfaces: Task 4.
- All admin screens and CSRF/page auth: Tasks 5–7.
- Owner-only query view, disabled by default, 24h cap: Tasks 4, 7.
- Sideload-only/no Google Play: global constraints and docs.
- Live AdGuard writes/VPS deployment/release signing: explicitly out of scope.

**Placeholder scan:** No `TBD`, `TODO`, “implement later” or “similar to Task N”
steps. The temporary `security_enroll` and `users_reset_password` snippets were
removed; only the complete implementations remain. The plan contains one
intentional generated migration step.

**Type consistency:**

- `AdminUser` MFA fields are used by the MFA service, auth routes and admin-user
  service.
- `AdminContext`, `require_admin_page`, `require_owner_page`,
  `require_form_csrf` and `require_owner_form` are consistently named.
- `AllowlistEntry`, `QueryLogSettings`, `MfaChallenge` and
  `MfaRecoveryCode` match the migration and service usage.
- `AdGuardClient` write/query methods are defined in Task 4 and used by the
  allowlist/query-log routes.
- Page routes use the service names from Tasks 2–4.

## Execution notes (2026-12-07)

The committed `backend/` code is authoritative where it differs from the
snippets above. Security review findings were fixed during execution:

- TOTP replay protection uses an atomic conditional update of
  `admin_users.last_totp_step`; the same step cannot be accepted twice.
- Recovery codes are 128-bit (32 hex characters) and stored hashed; the MFA
  verify request accepts the longer format.
- Login rate-limit keys use normalized usernames, and the admin UI MFA form is
  rate-limited as well as the JSON API.
- The admin API rejects `must_change_password` sessions except for `/me`,
  `/me/password` and logout.
- Disabling or regenerating recovery codes requires the current password and a
  valid TOTP/recovery code. Re-enrolment is refused while MFA is enabled.
- Backend tests pass: `cd backend && uv run pytest` — 40 passed.
- The real-server smoke test confirmed `/admin/login` (200), login POST (303)
  and `/admin` overview (200). No Google Play configuration was added.







