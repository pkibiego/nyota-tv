# Nyota Control Backend Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the Nyota Control FastAPI service: SQLite data model, admin sessions/CSRF, enrolment tokens, device credentials, WireGuard peer reconciliation, policies, audit and health, with tests and additive deployment examples.

**Architecture:** A `backend/` Python 3.12 service using FastAPI, Pydantic v2, sync SQLAlchemy 2.x and Alembic. Layers: API routers → services → SQLAlchemy models; WireGuard and AdGuard are narrow interfaces with fake implementations for tests. The service is developed locally only; `production server` is untouched.

**Tech Stack:** Python 3.12, uv, FastAPI, Pydantic v2, pydantic-settings, SQLAlchemy 2.x, Alembic, SQLite, `pwdlib[argon2]`, pytest, httpx/TestClient.

## Global Constraints

- Python 3.12; manage dependencies with `uv`; commit `pyproject.toml` and `uv.lock`.
- Runtime dependencies: FastAPI, Uvicorn, Pydantic v2, pydantic-settings, SQLAlchemy 2.x, Alembic, `pwdlib[argon2]`.
- Development dependencies: pytest, httpx.
- Sync SQLAlchemy sessions and threadpool endpoints; one Uvicorn worker initially.
- SQLite with WAL, foreign keys and busy timeout; database file permissions are the operator's responsibility.
- Server hostname: `nyota.tands.co.ke`; API path prefix `/api/v1`.
- Dedicated WireGuard interface `wg-nyota`, UDP 51821 default, configurable. Never touch `wg0` or existing `production server` services.
- Single-step enrolment: `POST /api/v1/enrolment/redeem`.
- Admin auth: Argon2id, server-side sessions, HttpOnly/SameSite=Strict cookie, CSRF header.
- Device auth: high-entropy bearer credentials stored only as SHA-256 hashes.
- Never log or return passwords, plaintext tokens, credential hashes, private keys or AdGuard credentials.
- No admin HTML, AdGuard writes, server deployment or release signing in this plan.
- Run tests before every commit: `cd backend && uv run pytest`.
- Commit after each task. Do not amend earlier commits.

## File Structure

```text
backend/
├── pyproject.toml
├── uv.lock
├── alembic.ini
├── .env.example
├── README.md
├── alembic/
│   ├── env.py
│   ├── script.py.mako
│   └── versions/
├── src/nyota_control/
│   ├── __init__.py
│   ├── config.py
│   ├── security.py
│   ├── main.py
│   ├── cli.py
│   ├── db/
│   │   ├── __init__.py
│   │   ├── base.py
│   │   ├── session.py
│   │   └── models.py
│   ├── api/
│   │   ├── __init__.py
│   │   ├── deps.py
│   │   ├── health.py
│   │   ├── enrolment.py
│   │   ├── device.py
│   │   └── admin/
│   │       ├── __init__.py
│   │       ├── auth.py
│   │       ├── devices.py
│   │       ├── tokens.py
│   │       ├── policies.py
│   │       ├── overview.py
│   │       ├── audit.py
│   │       └── ops.py
│   ├── schemas/
│   │   ├── __init__.py
│   │   ├── auth.py
│   │   ├── enrolment.py
│   │   ├── device.py
│   │   ├── admin.py
│   │   └── common.py
│   ├── services/
│   │   ├── __init__.py
│   │   ├── auth.py
│   │   ├── rate_limit.py
│   │   ├── enrolment.py
│   │   ├── devices.py
│   │   ├── policies.py
│   │   ├── audit.py
│   │   ├── overview.py
│   │   └── reconcile.py
│   ├── peers/
│   │   ├── __init__.py
│   │   ├── base.py
│   │   ├── fake.py
│   │   └── wg_cli.py
│   └── adguard/
│       ├── __init__.py
│       ├── base.py
│       └── fake.py
├── tests/
│   ├── conftest.py
│   ├── unit/
│   └── integration/
└── deploy/
    ├── nyota-control.service
    ├── nyota-control.env.example
    ├── Caddyfile.example
    └── README.md
```

---

### Task 1: Backend scaffold, settings, app factory and health

**Files:**
- Create: `backend/pyproject.toml`
- Create: `backend/src/nyota_control/__init__.py`
- Create: `backend/src/nyota_control/config.py`
- Create: `backend/src/nyota_control/db/__init__.py`
- Create: `backend/src/nyota_control/db/session.py`
- Create: `backend/src/nyota_control/api/__init__.py`
- Create: `backend/src/nyota_control/api/health.py`
- Create: `backend/src/nyota_control/main.py`
- Create: `backend/tests/conftest.py`
- Create: `backend/tests/unit/test_health.py`

**Interfaces:**
- Produces:
  - `Settings` (pydantic-settings, env prefix `NYOTA_`)
  - `create_app(settings: Settings | None = None) -> FastAPI`
  - `app` module-level FastAPI instance
  - `get_db(request: Request) -> Iterator[Session]`
  - `/health/live` and `/health/ready` endpoints

- [ ] **Step 1: Create the project manifest**

Create `backend/pyproject.toml`:

```toml
[project]
name = "nyota-control"
version = "0.1.0"
description = "Nyota TV management API"
requires-python = ">=3.12"
dependencies = [
    "fastapi>=0.115,<1",
    "uvicorn[standard]>=0.32,<1",
    "pydantic>=2.9,<3",
    "pydantic-settings>=2.6,<3",
    "sqlalchemy>=2.0,<3",
    "alembic>=1.14,<2",
    "pwdlib[argon2]>=0.2,<1",
]

[dependency-groups]
dev = [
    "pytest>=8.3,<9",
    "httpx>=0.28,<1",
]

[build-system]
requires = ["hatchling"]
build-backend = "hatchling.build"

[tool.hatch.build.targets.wheel]
packages = ["src/nyota_control"]

[tool.pytest.ini_options]
pythonpath = ["src"]
testpaths = ["tests"]
addopts = "-q"
```

Create empty `backend/src/nyota_control/__init__.py`, `backend/src/nyota_control/db/__init__.py` and `backend/src/nyota_control/api/__init__.py`.

- [ ] **Step 2: Write the failing health test**

Create `backend/tests/unit/test_health.py`:

```python
from fastapi.testclient import TestClient

from nyota_control.config import Settings
from nyota_control.main import create_app


def test_live_and_ready_health(tmp_path):
    settings = Settings(
        env="test",
        database_url=f"sqlite+pysqlite:///{tmp_path / 'nyota.db'}",
        cookie_secure=False,
    )
    app = create_app(settings)

    with TestClient(app) as client:
        live = client.get("/health/live")
        ready = client.get("/health/ready")

    assert live.status_code == 200
    assert live.json() == {"status": "ok"}
    assert ready.status_code == 200
    assert ready.json()["status"] == "ok"
    assert ready.json()["checks"]["database"] == "ok"
```

Create `backend/tests/conftest.py` with a helper used by later tasks:

```python
import pytest
from fastapi.testclient import TestClient

from nyota_control.config import Settings
from nyota_control.main import create_app


@pytest.fixture
def settings(tmp_path):
    return Settings(
        env="test",
        database_url=f"sqlite+pysqlite:///{tmp_path / 'nyota.db'}",
        cookie_secure=False,
        wg_server_public_key="test-server-public-key",
    )


@pytest.fixture
def app(settings):
    return create_app(settings)


@pytest.fixture
def client(app):
    with TestClient(app) as test_client:
        yield test_client
```

- [ ] **Step 3: Run the test to verify it fails**

```bash
cd backend
uv sync
uv run pytest tests/unit/test_health.py -v
```

Expected: failure because `nyota_control` modules do not exist.

- [ ] **Step 4: Implement settings and database session wiring**

Create `backend/src/nyota_control/config.py`:

```python
from functools import lru_cache

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_prefix="NYOTA_",
        env_file=".env",
        extra="ignore",
    )

    env: str = "development"
    database_url: str = "sqlite+pysqlite:///./nyota.db"
    public_base_url: str = "https://nyota.tands.co.ke"
    tunnel_subnet: str = "10.66.0.0/24"
    server_tunnel_ip: str = "10.66.0.1"
    wg_interface: str = "wg-nyota"
    wg_endpoint: str = "nyota.tands.co.ke:51821"
    wg_server_public_key: str = ""
    dns_address: str = "10.66.0.1"
    session_ttl_minutes: int = 720
    cookie_secure: bool = True
    adguard_url: str = "http://127.0.0.1:3000"
    rate_limit_login: str = "5/15m"
    rate_limit_enrol: str = "10/15m"
    rate_limit_heartbeat: str = "120/m"
    allowed_hosts: str = "nyota.tands.co.ke,localhost,127.0.0.1,testserver"

    @property
    def trusted_hosts(self) -> list[str]:
        return [host.strip() for host in self.allowed_hosts.split(",") if host.strip()]


@lru_cache
def get_settings() -> Settings:
    return Settings()
```

Create `backend/src/nyota_control/db/session.py`:

```python
from collections.abc import Iterator

from fastapi import Request
from sqlalchemy import create_engine, event
from sqlalchemy.engine import Engine
from sqlalchemy.orm import Session, sessionmaker


def build_engine(database_url: str) -> Engine:
    connect_args = {"check_same_thread": False} if database_url.startswith("sqlite") else {}
    engine = create_engine(database_url, connect_args=connect_args, future=True)

    if database_url.startswith("sqlite"):
        @event.listens_for(engine, "connect")
        def _sqlite_pragmas(dbapi_connection, _connection_record):
            cursor = dbapi_connection.cursor()
            cursor.execute("PRAGMA foreign_keys=ON")
            cursor.execute("PRAGMA journal_mode=WAL")
            cursor.execute("PRAGMA busy_timeout=5000")
            cursor.close()

    return engine


def build_session_factory(engine: Engine) -> sessionmaker[Session]:
    return sessionmaker(bind=engine, autoflush=False, expire_on_commit=False)


def get_db(request: Request) -> Iterator[Session]:
    factory = request.app.state.session_factory
    with factory() as session:
        yield session
```

- [ ] **Step 5: Implement the app factory and health router**

Create `backend/src/nyota_control/api/health.py`:

```python
from fastapi import APIRouter, Depends, Request
from sqlalchemy import text
from sqlalchemy.orm import Session

from nyota_control.db.session import get_db

router = APIRouter(tags=["health"])


@router.get("/health/live")
def live() -> dict[str, str]:
    return {"status": "ok"}


@router.get("/health/ready")
def ready(request: Request, db: Session = Depends(get_db)) -> dict:
    checks = {"database": "ok", "wireguard": "unknown", "adguard": "unknown"}
    try:
        db.execute(text("SELECT 1"))
    except Exception:
        return {"status": "error", "checks": {**checks, "database": "error"}}
    return {"status": "ok", "checks": checks}
```

Create `backend/src/nyota_control/main.py`:

```python
from contextlib import asynccontextmanager

from fastapi import FastAPI
from starlette.middleware.trustedhost import TrustedHostMiddleware

from nyota_control.api.health import router as health_router
from nyota_control.config import Settings, get_settings
from nyota_control.db.session import build_engine, build_session_factory


def create_app(settings: Settings | None = None) -> FastAPI:
    settings = settings or get_settings()
    engine = build_engine(settings.database_url)
    session_factory = build_session_factory(engine)

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        yield
        engine.dispose()

    app = FastAPI(title="Nyota Control", version="0.1.0", lifespan=lifespan)
    app.state.settings = settings
    app.state.engine = engine
    app.state.session_factory = session_factory
    app.add_middleware(TrustedHostMiddleware, allowed_hosts=settings.trusted_hosts)
    app.include_router(health_router)
    return app


app = create_app()
```

- [ ] **Step 6: Run the test to verify it passes**

```bash
cd backend
uv run pytest tests/unit/test_health.py -v
```

Expected: `2 passed` or `1 passed`.

- [ ] **Step 7: Commit**

```bash
git add backend/pyproject.toml backend/uv.lock backend/src/nyota_control backend/tests
git commit -m "feat: scaffold Nyota Control service with health endpoints"
```

---

### Task 2: Database models, session schema and Alembic migration

**Files:**
- Create: `backend/src/nyota_control/db/base.py`
- Create: `backend/src/nyota_control/db/models.py`
- Create: `backend/alembic.ini`
- Create: `backend/alembic/env.py`
- Create: `backend/alembic/script.py.mako`
- Create: `backend/alembic/versions/` (generated initial migration)
- Modify: `backend/tests/conftest.py`
- Test: `backend/tests/integration/test_migrations.py`

**Interfaces:**
- Produces: `Base`, `utcnow()`, `new_id()`, and ORM entities `AdminUser`, `AdminSession`, `EnrolmentToken`, `Device`, `DeviceCredential`, `Policy`, `AuditEvent`, `DeviceHeartbeat`, `RateLimit`.
- Consumes: `Settings`.

- [ ] **Step 1: Write the failing migration test**

Create `backend/tests/integration/test_migrations.py`:

```python
from pathlib import Path

from alembic import command
from alembic.config import Config
from sqlalchemy import create_engine, inspect


def test_upgrade_empty_database_to_head(tmp_path):
    database_url = f"sqlite+pysqlite:///{tmp_path / 'migration.db'}"
    config = Config(str(Path(__file__).parents[2] / "alembic.ini"))
    config.set_main_option("script_location", str(Path(__file__).parents[2] / "alembic"))
    config.set_main_option("sqlalchemy.url", database_url)

    command.upgrade(config, "head")

    engine = create_engine(database_url)
    tables = set(inspect(engine).get_table_names())
    assert {
        "admin_users",
        "admin_sessions",
        "enrolment_tokens",
        "devices",
        "device_credentials",
        "policies",
        "audit_events",
        "device_heartbeats",
        "rate_limits",
    }.issubset(tables)
```

Modify `backend/tests/conftest.py` to create the schema for the app fixture:

```python
import pytest
from fastapi.testclient import TestClient

from nyota_control.config import Settings
from nyota_control.db import models  # noqa: F401  (register all mappings)
from nyota_control.db.base import Base
from nyota_control.main import create_app


@pytest.fixture
def settings(tmp_path):
    return Settings(
        env="test",
        database_url=f"sqlite+pysqlite:///{tmp_path / 'nyota.db'}",
        cookie_secure=False,
        wg_server_public_key="test-server-public-key",
    )


@pytest.fixture
def app(settings):
    return create_app(settings)


@pytest.fixture
def client(app):
    Base.metadata.create_all(app.state.engine)
    with TestClient(app) as test_client:
        yield test_client
```

- [ ] **Step 2: Run the migration test to verify it fails**

```bash
cd backend
uv run pytest tests/integration/test_migrations.py -v
```

Expected: failure because the models and migration do not exist.

- [ ] **Step 3: Implement the base and ORM models**

Create `backend/src/nyota_control/db/base.py`:

```python
from datetime import datetime, timezone
from uuid import uuid4

from sqlalchemy.orm import DeclarativeBase


class Base(DeclarativeBase):
    pass


def utcnow() -> datetime:
    return datetime.now(timezone.utc).replace(tzinfo=None)


def new_id() -> str:
    return str(uuid4())
```

Create `backend/src/nyota_control/db/models.py`:

```python
from datetime import datetime

from sqlalchemy import (
    JSON,
    Boolean,
    DateTime,
    ForeignKey,
    Index,
    Integer,
    String,
    UniqueConstraint,
    text,
)
from sqlalchemy.orm import Mapped, mapped_column

from nyota_control.db.base import Base, new_id, utcnow


class AdminUser(Base):
    __tablename__ = "admin_users"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    username: Mapped[str] = mapped_column(String(64, collation="NOCASE"), unique=True, index=True)
    password_hash: Mapped[str] = mapped_column(String(255))
    role: Mapped[str] = mapped_column(String(16), default="admin")
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    last_login_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class AdminSession(Base):
    __tablename__ = "admin_sessions"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    admin_user_id: Mapped[str] = mapped_column(ForeignKey("admin_users.id"), index=True)
    token_hash: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    csrf_token: Mapped[str] = mapped_column(String(64))
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    expires_at: Mapped[datetime] = mapped_column(DateTime)
    last_seen_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class EnrolmentToken(Base):
    __tablename__ = "enrolment_tokens"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    token_hash: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    display_name: Mapped[str] = mapped_column(String(64))
    created_by_admin_id: Mapped[str] = mapped_column(ForeignKey("admin_users.id"))
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    expires_at: Mapped[datetime] = mapped_column(DateTime)
    redeemed_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class Policy(Base):
    __tablename__ = "policies"
    __table_args__ = (
        Index("uq_policy_default", "is_default", unique=True, sqlite_where=text("is_default = 1")),
    )

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    name: Mapped[str] = mapped_column(String(32), unique=True)
    filtering_profile: Mapped[str] = mapped_column(String(32), default="aggressive")
    enabled_categories: Mapped[list] = mapped_column(JSON, default=list)
    config_version: Mapped[int] = mapped_column(Integer, default=1)
    is_default: Mapped[bool] = mapped_column(Boolean, default=False)
    updated_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, onupdate=utcnow)


class Device(Base):
    __tablename__ = "devices"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    display_name: Mapped[str] = mapped_column(String(64))
    device_public_key: Mapped[str] = mapped_column(String(128), unique=True, index=True)
    tunnel_address: Mapped[str] = mapped_column(String(45), unique=True, index=True)
    status: Mapped[str] = mapped_column(String(16), default="active")
    app_version: Mapped[str | None] = mapped_column(String(32), nullable=True)
    android_version: Mapped[str | None] = mapped_column(String(32), nullable=True)
    policy_id: Mapped[str | None] = mapped_column(ForeignKey("policies.id"), nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    last_seen_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class DeviceCredential(Base):
    __tablename__ = "device_credentials"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    device_id: Mapped[str] = mapped_column(ForeignKey("devices.id"), index=True)
    credential_hash: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    expires_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    last_used_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class AuditEvent(Base):
    __tablename__ = "audit_events"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    actor_admin_id: Mapped[str | None] = mapped_column(ForeignKey("admin_users.id"), nullable=True)
    action: Mapped[str] = mapped_column(String(64), index=True)
    target_type: Mapped[str] = mapped_column(String(32))
    target_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    metadata_json: Mapped[dict] = mapped_column("metadata", JSON, default=dict)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, index=True)


class DeviceHeartbeat(Base):
    __tablename__ = "device_heartbeats"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    device_id: Mapped[str] = mapped_column(ForeignKey("devices.id"), index=True)
    app_version: Mapped[str | None] = mapped_column(String(32), nullable=True)
    android_version: Mapped[str | None] = mapped_column(String(32), nullable=True)
    vpn_state: Mapped[str | None] = mapped_column(String(32), nullable=True)
    dns_state: Mapped[str | None] = mapped_column(String(32), nullable=True)
    observed_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, index=True)


class RateLimit(Base):
    __tablename__ = "rate_limits"
    __table_args__ = (
        UniqueConstraint("bucket", "key_hash", "window_start", name="uq_rate_limit_window"),
    )

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    bucket: Mapped[str] = mapped_column(String(32), index=True)
    key_hash: Mapped[str] = mapped_column(String(64), index=True)
    window_start: Mapped[datetime] = mapped_column(DateTime)
    count: Mapped[int] = mapped_column(Integer, default=0)
```

- [ ] **Step 4: Initialise Alembic and add the initial migration**

Run from `backend/`:

```bash
uv run alembic init alembic
```

Replace the generated `backend/alembic/env.py` with:

```python
from logging.config import fileConfig

from alembic import context
from sqlalchemy import engine_from_config, pool

from nyota_control.db import models  # noqa: F401
from nyota_control.db.base import Base

config = context.config

if config.config_file_name is not None:
    fileConfig(config.config_file_name)

target_metadata = Base.metadata


def run_migrations_offline() -> None:
    url = config.get_main_option("sqlalchemy.url")
    context.configure(
        url=url,
        target_metadata=target_metadata,
        literal_binds=True,
        dialect_opts={"paramstyle": "named"},
        render_as_batch=True,
    )
    with context.begin_transaction():
        context.run_migrations()


def run_migrations_online() -> None:
    connectable = engine_from_config(
        config.get_section(config.config_ini_section, {}),
        prefix="sqlalchemy.",
        poolclass=pool.NullPool,
    )
    with connectable.connect() as connection:
        context.configure(
            connection=connection,
            target_metadata=target_metadata,
            render_as_batch=True,
        )
        with context.begin_transaction():
            context.run_migrations()


if context.is_offline_mode():
    run_migrations_offline()
else:
    run_migrations_online()
```

Ensure `backend/alembic.ini` contains `script_location = alembic` and a development
`sqlalchemy.url = sqlite+pysqlite:///./nyota.db`.

Generate the initial migration:

```bash
uv run alembic revision --autogenerate -m "initial schema"
```

Inspect the generated file under `backend/alembic/versions/`. Confirm it creates
all nine tables and the partial default-policy index. If autogenerate omitted
the index, add:

```python
op.create_index(
    "uq_policy_default",
    "policies",
    ["is_default"],
    unique=True,
    sqlite_where=sa.text("is_default = 1"),
)
```

- [ ] **Step 5: Run the migration test to verify it passes**

```bash
cd backend
uv run pytest tests/integration/test_migrations.py tests/unit/test_health.py -v
```

Expected: all tests pass.

- [ ] **Step 6: Commit**

```bash
git add backend/alembic.ini backend/alembic backend/src/nyota_control/db backend/tests
git commit -m "feat: add database models and initial Alembic migration"
```

---

### Task 3: Security primitives

**Files:**
- Create: `backend/src/nyota_control/security.py`
- Test: `backend/tests/unit/test_security.py`

**Interfaces:**
- Produces:
  - `hash_password(password: str) -> str`
  - `verify_password(password: str, password_hash: str) -> bool`
  - `new_token() -> str`
  - `hash_token(token: str) -> str`
  - `constant_time_equal(a: str, b: str) -> bool`
  - `validate_wireguard_key(value: str) -> str`
  - `validate_interface_name(value: str) -> str`
  - `rate_key(ip: str, identifier: str = "") -> str`

- [ ] **Step 1: Write the failing test**

Create `backend/tests/unit/test_security.py`:

```python
import base64

import pytest

from nyota_control.security import (
    constant_time_equal,
    hash_password,
    hash_token,
    new_token,
    rate_key,
    validate_interface_name,
    validate_wireguard_key,
    verify_password,
)


def test_password_hashing_round_trip():
    digest = hash_password("correct horse battery staple")
    assert digest != "correct horse battery staple"
    assert verify_password("correct horse battery staple", digest)
    assert not verify_password("wrong", digest)


def test_tokens_are_random_and_hash_deterministically():
    first = new_token()
    second = new_token()
    assert first != second
    assert hash_token(first) == hash_token(first)
    assert hash_token(first) != hash_token(second)


def test_constant_time_equal():
    assert constant_time_equal("abc", "abc")
    assert not constant_time_equal("abc", "abd")


def test_wireguard_key_validation():
    valid = base64.b64encode(b"x" * 32).decode()
    assert validate_wireguard_key(valid) == valid
    with pytest.raises(ValueError):
        validate_wireguard_key(base64.b64encode(b"short").decode())
    with pytest.raises(ValueError):
        validate_wireguard_key("not-base64!")


def test_interface_name_validation():
    assert validate_interface_name("wg-nyota") == "wg-nyota"
    with pytest.raises(ValueError):
        validate_interface_name("wg0; rm -rf /")


def test_rate_keys_are_stable_and_scoped():
    assert rate_key("127.0.0.1", "alice") == rate_key("127.0.0.1", "alice")
    assert rate_key("127.0.0.1", "alice") != rate_key("127.0.0.1", "bob")
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
cd backend
uv run pytest tests/unit/test_security.py -v
```

Expected: `ModuleNotFoundError` for `nyota_control.security`.

- [ ] **Step 3: Implement the security helpers**

Create `backend/src/nyota_control/security.py`:

```python
import base64
import hashlib
import hmac
import re
import secrets

from pwdlib import PasswordHash

_password_hash = PasswordHash.recommended()
DUMMY_HASH = _password_hash.hash("nyota-dummy-password-for-timing")
_INTERFACE_RE = re.compile(r"^[a-zA-Z0-9_=+.-]{1,15}$")


def hash_password(password: str) -> str:
    return _password_hash.hash(password)


def verify_password(password: str, password_hash: str) -> bool:
    return _password_hash.verify(password, password_hash)


def new_token() -> str:
    return secrets.token_urlsafe(32)


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def constant_time_equal(left: str, right: str) -> bool:
    return hmac.compare_digest(left, right)


def validate_wireguard_key(value: str) -> str:
    candidate = value.strip()
    try:
        decoded = base64.b64decode(candidate, validate=True)
    except Exception as exc:
        raise ValueError("Invalid WireGuard public key") from exc
    if len(decoded) != 32:
        raise ValueError("Invalid WireGuard public key")
    return candidate


def validate_interface_name(value: str) -> str:
    if not _INTERFACE_RE.fullmatch(value):
        raise ValueError("Invalid WireGuard interface name")
    return value


def rate_key(ip: str, identifier: str = "") -> str:
    return hashlib.sha256(f"{ip}|{identifier}".encode("utf-8")).hexdigest()
```

- [ ] **Step 4: Run the test to verify it passes**

```bash
cd backend
uv run pytest tests/unit/test_security.py -v
```

Expected: all tests pass.

- [ ] **Step 5: Commit**

```bash
git add backend/src/nyota_control/security.py backend/tests/unit/test_security.py
git commit -m "feat: add password, token and WireGuard key helpers"
```

---

### Task 4: SQLite-backed rate limiting

**Files:**
- Create: `backend/src/nyota_control/services/__init__.py`
- Create: `backend/src/nyota_control/services/rate_limit.py`
- Modify: `backend/tests/conftest.py`
- Test: `backend/tests/unit/test_rate_limit.py`

**Interfaces:**
- Produces:
  - `RateSpec(limit: int, window_seconds: int)`
  - `parse_rate(value: str) -> RateSpec`
  - `RateLimitExceeded(retry_after: int)`
  - `check_rate_limit(session, bucket: str, key_hash: str, spec: RateSpec, now: datetime | None = None) -> None`

- [ ] **Step 1: Add a shared database-session fixture**

Modify `backend/tests/conftest.py` to add:

```python
@pytest.fixture
def db_session(app):
    Base.metadata.create_all(app.state.engine)
    with app.state.session_factory() as session:
        yield session
```

- [ ] **Step 2: Write the failing test**

Create `backend/tests/unit/test_rate_limit.py`:

```python
from datetime import datetime, timedelta

import pytest

from nyota_control.security import rate_key
from nyota_control.services.rate_limit import (
    RateLimitExceeded,
    check_rate_limit,
    parse_rate,
)


def test_parse_rate_units():
    assert parse_rate("5/15m").limit == 5
    assert parse_rate("5/15m").window_seconds == 900
    assert parse_rate("120/m").window_seconds == 60
    assert parse_rate("2/30s").window_seconds == 30
    with pytest.raises(ValueError):
        parse_rate("five per minute")


def test_limit_is_enforced_and_resets_in_next_window(db_session):
    spec = parse_rate("2/60s")
    key = rate_key("127.0.0.1", "alice")
    now = datetime(2026, 12, 7, 12, 0, 0)

    check_rate_limit(db_session, "login", key, spec, now=now)
    check_rate_limit(db_session, "login", key, spec, now=now)
    with pytest.raises(RateLimitExceeded) as error:
        check_rate_limit(db_session, "login", key, spec, now=now)
    assert error.value.retry_after == 60

    later = now + timedelta(seconds=61)
    check_rate_limit(db_session, "login", key, spec, now=later)
```

- [ ] **Step 3: Run the test to verify it fails**

```bash
cd backend
uv run pytest tests/unit/test_rate_limit.py -v
```

Expected: failure because the rate-limit service does not exist.

- [ ] **Step 4: Implement the rate limiter**

Create `backend/src/nyota_control/services/__init__.py` (empty).

Create `backend/src/nyota_control/services/rate_limit.py`:

```python
import re
from dataclasses import dataclass
from datetime import datetime, timezone

from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.base import utcnow
from nyota_control.db.models import RateLimit

_RATE_RE = re.compile(r"^(\d+)/(\d+)([smh])$")
_UNIT_SECONDS = {"s": 1, "m": 60, "h": 3600}


@dataclass(frozen=True)
class RateSpec:
    limit: int
    window_seconds: int


class RateLimitExceeded(Exception):
    def __init__(self, retry_after: int):
        self.retry_after = retry_after
        super().__init__("Rate limit exceeded")


def parse_rate(value: str) -> RateSpec:
    match = _RATE_RE.fullmatch(value.strip())
    if match is None:
        raise ValueError(f"Invalid rate spec: {value}")
    limit = int(match.group(1))
    window = int(match.group(2))
    unit = match.group(3)
    return RateSpec(limit=limit, window_seconds=window * _UNIT_SECONDS[unit])


def check_rate_limit(
    session: Session,
    bucket: str,
    key_hash: str,
    spec: RateSpec,
    now: datetime | None = None,
) -> None:
    current = now or utcnow()
    epoch = int(current.timestamp())
    window_epoch = epoch - (epoch % spec.window_seconds)
    window_start = datetime.fromtimestamp(window_epoch, tz=timezone.utc).replace(tzinfo=None)

    row = session.scalar(
        select(RateLimit).where(
            RateLimit.bucket == bucket,
            RateLimit.key_hash == key_hash,
            RateLimit.window_start == window_start,
        )
    )
    if row is None:
        session.add(
            RateLimit(
                bucket=bucket,
                key_hash=key_hash,
                window_start=window_start,
                count=1,
            )
        )
        session.commit()
        return

    if row.count >= spec.limit:
        retry_after = max(window_epoch + spec.window_seconds - epoch, 1)
        raise RateLimitExceeded(retry_after)

    row.count += 1
    session.commit()
```

- [ ] **Step 5: Run the test to verify it passes**

```bash
cd backend
uv run pytest tests/unit/test_rate_limit.py -v
```

Expected: all tests pass.

- [ ] **Step 6: Commit**

```bash
git add backend/src/nyota_control/services backend/tests/conftest.py backend/tests/unit/test_rate_limit.py
git commit -m "feat: add SQLite-backed rate limiting"
```

---

### Task 5: Admin authentication, sessions and CSRF

**Files:**
- Create: `backend/src/nyota_control/schemas/__init__.py`
- Create: `backend/src/nyota_control/schemas/auth.py`
- Create: `backend/src/nyota_control/services/audit.py`
- Create: `backend/src/nyota_control/services/auth.py`
- Create: `backend/src/nyota_control/api/deps.py`
- Create: `backend/src/nyota_control/api/admin/__init__.py`
- Create: `backend/src/nyota_control/api/admin/auth.py`
- Modify: `backend/src/nyota_control/main.py`
- Test: `backend/tests/integration/test_admin_auth.py`

**Interfaces:**
- Produces:
  - `AdminContext(user: AdminUser, session: AdminSession)`
  - `get_current_admin`, `require_csrf`
  - `hash_password`, `authenticate`, `create_session`
  - `SESSION_COOKIE = "nyota_session"`, `CSRF_HEADER = "X-CSRF-Token"`
  - `record_audit(...)`
- Consumes: `AdminUser`, `AdminSession`, `AuditEvent`, `RateLimit`.

- [ ] **Step 1: Write the failing integration test**

Create `backend/tests/integration/test_admin_auth.py`:

```python
from nyota_control.db.models import AdminUser
from nyota_control.security import hash_password


def _create_admin(db_session):
    admin = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
    )
    db_session.add(admin)
    db_session.commit()
    return admin


def test_login_me_and_csrf_protected_logout(client, db_session):
    _create_admin(db_session)

    login = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    )
    assert login.status_code == 200
    body = login.json()
    assert body["user"]["username"] == "owner"
    assert body["csrf_token"]
    assert "nyota_session" in client.cookies

    me = client.get("/api/v1/admin/me")
    assert me.status_code == 200
    assert me.json()["csrf_token"] == body["csrf_token"]

    without_csrf = client.post("/api/v1/admin/auth/logout")
    assert without_csrf.status_code == 403

    logout = client.post(
        "/api/v1/admin/auth/logout",
        headers={"X-CSRF-Token": body["csrf_token"]},
    )
    assert logout.status_code == 204
    assert client.get("/api/v1/admin/me").status_code == 401


def test_bad_password_is_generic_and_rate_limited(client, db_session):
    _create_admin(db_session)
    for _ in range(5):
        response = client.post(
            "/api/v1/admin/auth/login",
            json={"username": "owner", "password": "wrong"},
        )
        assert response.status_code == 401
        assert response.json()["detail"] == "Invalid credentials"

    limited = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "wrong"},
    )
    assert limited.status_code == 429
    assert "Retry-After" in limited.headers
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
cd backend
uv run pytest tests/integration/test_admin_auth.py -v
```

Expected: 404/501 because the auth routes do not exist.

- [ ] **Step 3: Add schemas, audit and auth services**

Create `backend/src/nyota_control/schemas/__init__.py` (empty).

Create `backend/src/nyota_control/schemas/auth.py`:

```python
from pydantic import BaseModel, Field


class LoginRequest(BaseModel):
    username: str = Field(min_length=1, max_length=64)
    password: str = Field(min_length=1, max_length=256)


class UserResponse(BaseModel):
    id: str
    username: str
    role: str


class LoginResponse(BaseModel):
    csrf_token: str
    user: UserResponse
```

Create `backend/src/nyota_control/services/audit.py`:

```python
from sqlalchemy.orm import Session

from nyota_control.db.models import AuditEvent


def record_audit(
    session: Session,
    action: str,
    target_type: str,
    *,
    actor_admin_id: str | None = None,
    target_id: str | None = None,
    metadata: dict | None = None,
) -> None:
    session.add(
        AuditEvent(
            actor_admin_id=actor_admin_id,
            action=action,
            target_type=target_type,
            target_id=target_id,
            metadata_json=metadata or {},
        )
    )
```

Create `backend/src/nyota_control/services/auth.py`:

```python
from datetime import timedelta

from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminSession, AdminUser
from nyota_control.security import (
    DUMMY_HASH,
    constant_time_equal,
    hash_token,
    new_token,
    verify_password,
)


def authenticate(session: Session, username: str, password: str) -> AdminUser | None:
    user = session.scalar(
        select(AdminUser).where(AdminUser.username == username.strip())
    )
    if user is None:
        verify_password(password, DUMMY_HASH)
        return None
    if not verify_password(password, user.password_hash):
        return None
    if not user.is_active:
        return None
    return user


def create_session(
    session: Session,
    user: AdminUser,
    ttl_minutes: int,
) -> tuple[str, AdminSession]:
    token = new_token()
    now = utcnow()
    record = AdminSession(
        admin_user_id=user.id,
        token_hash=hash_token(token),
        csrf_token=new_token(),
        created_at=now,
        expires_at=now + timedelta(minutes=ttl_minutes),
        last_seen_at=now,
    )
    user.last_login_at = now
    session.add(record)
    session.commit()
    return token, record


def find_session(session: Session, token: str) -> AdminSession | None:
    record = session.scalar(
        select(AdminSession).where(AdminSession.token_hash == hash_token(token))
    )
    if record is None or record.revoked_at is not None:
        return None
    if record.expires_at <= utcnow():
        return None
    return record


def csrf_matches(record: AdminSession, provided: str) -> bool:
    return bool(provided) and constant_time_equal(record.csrf_token, provided)
```

- [ ] **Step 4: Add API dependencies and auth routes**

Create `backend/src/nyota_control/api/deps.py`:

```python
from dataclasses import dataclass

from fastapi import Depends, HTTPException, Request, status
from sqlalchemy.orm import Session

from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminSession, AdminUser
from nyota_control.db.session import get_db
from nyota_control.security import constant_time_equal
from nyota_control.services.auth import find_session

SESSION_COOKIE = "nyota_session"
CSRF_HEADER = "X-CSRF-Token"


@dataclass(frozen=True)
class AdminContext:
    user: AdminUser
    session: AdminSession


def get_current_admin(
    request: Request,
    db: Session = Depends(get_db),
) -> AdminContext:
    token = request.cookies.get(SESSION_COOKIE)
    if not token:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Not authenticated")

    record = find_session(db, token)
    if record is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Not authenticated")

    user = db.get(AdminUser, record.admin_user_id)
    if user is None or not user.is_active:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Not authenticated")

    record.last_seen_at = utcnow()
    db.commit()
    return AdminContext(user=user, session=record)


def require_csrf(
    request: Request,
    context: AdminContext = Depends(get_current_admin),
) -> AdminContext:
    provided = request.headers.get(CSRF_HEADER, "")
    if not provided or not constant_time_equal(provided, context.session.csrf_token):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Invalid CSRF token")
    return context
```

Create `backend/src/nyota_control/api/admin/__init__.py` (empty).

Create `backend/src/nyota_control/api/admin/auth.py`:

```python
from fastapi import APIRouter, Depends, HTTPException, Request, Response, status
from sqlalchemy.orm import Session

from nyota_control.api.deps import (
    CSRF_HEADER,
    SESSION_COOKIE,
    AdminContext,
    get_current_admin,
    require_csrf,
)
from nyota_control.db.base import utcnow
from nyota_control.db.session import get_db
from nyota_control.schemas.auth import LoginRequest, LoginResponse, UserResponse
from nyota_control.security import rate_key
from nyota_control.services.audit import record_audit
from nyota_control.services.auth import authenticate, create_session
from nyota_control.services.rate_limit import (
    RateLimitExceeded,
    check_rate_limit,
    parse_rate,
)

router = APIRouter(prefix="/admin/auth", tags=["admin-auth"])


@router.post("/login", response_model=LoginResponse)
def login(
    payload: LoginRequest,
    request: Request,
    response: Response,
    db: Session = Depends(get_db),
) -> LoginResponse:
    settings = request.app.state.settings
    key = rate_key(request.client.host if request.client else "unknown", payload.username)
    try:
        check_rate_limit(db, "admin_login", key, parse_rate(settings.rate_limit_login))
    except RateLimitExceeded as error:
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="Too many login attempts",
            headers={"Retry-After": str(error.retry_after)},
        ) from error

    user = authenticate(db, payload.username, payload.password)
    if user is None:
        record_audit(db, "admin.login_failed", "admin", metadata={"username": payload.username})
        db.commit()
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid credentials",
        )

    token, record = create_session(db, user, settings.session_ttl_minutes)
    record_audit(
        db,
        "admin.login",
        "admin",
        actor_admin_id=user.id,
        target_id=user.id,
    )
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


@router.get("/me", response_model=LoginResponse)
def me(context: AdminContext = Depends(get_current_admin)) -> LoginResponse:
    return LoginResponse(
        csrf_token=context.session.csrf_token,
        user=UserResponse(
            id=context.user.id,
            username=context.user.username,
            role=context.user.role,
        ),
    )


@router.post("/logout", status_code=status.HTTP_204_NO_CONTENT)
def logout(
    response: Response,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> Response:
    context.session.revoked_at = utcnow()
    record_audit(
        db,
        "admin.logout",
        "admin",
        actor_admin_id=context.user.id,
        target_id=context.user.id,
    )
    db.commit()
    response.delete_cookie(SESSION_COOKIE, path="/")
    return response
```

- [ ] **Step 5: Register the router**

Modify `backend/src/nyota_control/main.py`:

```python
from nyota_control.api.admin.auth import router as admin_auth_router
```

and inside `create_app` before `return app`:

```python
    app.include_router(admin_auth_router, prefix="/api/v1")
```

- [ ] **Step 6: Run the test to verify it passes**

```bash
cd backend
uv run pytest tests/integration/test_admin_auth.py -v
```

Expected: all tests pass.

- [ ] **Step 7: Commit**

```bash
git add backend/src/nyota_control/api backend/src/nyota_control/schemas \
  backend/src/nyota_control/services backend/src/nyota_control/main.py \
  backend/tests/integration/test_admin_auth.py
git commit -m "feat: add admin sessions, CSRF and login rate limiting"
```

---

### Task 6: Enrolment tokens, device redemption and address allocation

**Files:**
- Create: `backend/src/nyota_control/peers/__init__.py`
- Create: `backend/src/nyota_control/peers/base.py`
- Create: `backend/src/nyota_control/peers/fake.py`
- Create: `backend/src/nyota_control/schemas/enrolment.py`
- Create: `backend/src/nyota_control/services/enrolment.py`
- Create: `backend/src/nyota_control/api/enrolment.py`
- Create: `backend/src/nyota_control/api/admin/tokens.py`
- Modify: `backend/src/nyota_control/main.py`
- Test: `backend/tests/unit/test_address_allocation.py`
- Test: `backend/tests/integration/test_enrolment.py`

**Interfaces:**
- Produces:
  - `PeerManager` protocol and `PeerManagerError`
  - `FakePeerManager`
  - `allocate_address(network, server_ip, used) -> str`
  - `create_enrolment_token(session, admin_id, display_name) -> (token, EnrolmentToken)`
  - `redeem_enrolment(session, settings, peer_manager, payload) -> (Device, credential_token, Policy)`
  - `POST /api/v1/enrolment/redeem`
  - `POST|GET /api/v1/admin/enrolment-tokens`
- Consumes: `Settings`, `Device`, `DeviceCredential`, `EnrolmentToken`, `Policy`, `AuditEvent`, `security`.

- [ ] **Step 1: Write the failing address-allocation test**

Create `backend/tests/unit/test_address_allocation.py`:

```python
from ipaddress import IPv4Network

import pytest

from nyota_control.services.enrolment import (
    AddressPoolExhausted,
    allocate_address,
)


def test_allocates_lowest_free_host_and_skips_server():
    network = IPv4Network("10.66.0.0/24")
    assert allocate_address(network, "10.66.0.1", set()) == "10.66.0.2"
    assert allocate_address(network, "10.66.0.1", {"10.66.0.2"}) == "10.66.0.3"


def test_pool_exhaustion():
    network = IPv4Network("10.66.0.0/30")
    with pytest.raises(AddressPoolExhausted):
        allocate_address(network, "10.66.0.1", {"10.66.0.2"})
```

- [ ] **Step 2: Write the failing enrolment integration test**

Create `backend/tests/integration/test_enrolment.py`:

```python
from nyota_control.db.models import AdminUser, EnrolmentToken, Policy
from nyota_control.security import hash_password, hash_token


def _seed_admin_and_policy(db_session):
    admin = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
    )
    policy = Policy(
        name="aggressive",
        filtering_profile="aggressive",
        enabled_categories=["advertising", "tracking"],
        is_default=True,
    )
    db_session.add_all([admin, policy])
    db_session.commit()
    return admin


def _login(client):
    response = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    )
    assert response.status_code == 200
    return response.json()["csrf_token"]


def test_redeem_creates_device_credential_and_peer(client, db_session):
    _seed_admin_and_policy(db_session)
    csrf = _login(client)

    created = client.post(
        "/api/v1/admin/enrolment-tokens",
        json={"display_name": "Living Room"},
        headers={"X-CSRF-Token": csrf},
    )
    assert created.status_code == 201
    token = created.json()["token"]

    redeemed = client.post(
        "/api/v1/enrolment/redeem",
        json={
            "token": token,
            "display_name": "Living Room",
            "device_public_key": "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=",
            "app_version": "0.1.0",
            "android_version": "9",
        },
    )
    assert redeemed.status_code == 201
    body = redeemed.json()
    assert body["api_token"]
    assert body["config"]["address"] == "10.66.0.2/32"
    assert body["config"]["dns"] == "10.66.0.1"
    assert body["config"]["allowed_ips"] == "10.66.0.1/32"
    assert body["config"]["endpoint"] == "nyota.tands.co.ke:51821"

    refreshed = client.get("/api/v1/admin/enrolment-tokens", headers={})
    assert refreshed.status_code == 200
    assert refreshed.json()["items"][0]["redeemed_at"] is not None


def test_replay_and_duplicate_key_are_rejected(client, db_session):
    _seed_admin_and_policy(db_session)
    csrf = _login(client)
    token = client.post(
        "/api/v1/admin/enrolment-tokens",
        json={"display_name": "Bedroom"},
        headers={"X-CSRF-Token": csrf},
    ).json()["token"]

    payload = {
        "token": token,
        "display_name": "Bedroom",
        "device_public_key": "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=",
        "app_version": "0.1.0",
        "android_version": "9",
    }
    assert client.post("/api/v1/enrolment/redeem", json=payload).status_code == 201
    assert client.post("/api/v1/enrolment/redeem", json=payload).status_code == 400

    new_token = client.post(
        "/api/v1/admin/enrolment-tokens",
        json={"display_name": "Bedroom 2"},
        headers={"X-CSRF-Token": csrf},
    ).json()["token"]
    duplicate = {**payload, "token": new_token}
    assert client.post("/api/v1/enrolment/redeem", json=duplicate).status_code == 409
```

> The test public key is a valid 32-byte base64 value.

- [ ] **Step 3: Run the tests to verify they fail**

```bash
cd backend
uv run pytest tests/unit/test_address_allocation.py tests/integration/test_enrolment.py -v
```

Expected: import failures because enrolment and peer modules do not exist.

- [ ] **Step 4: Add the peer interface and fake**

Create `backend/src/nyota_control/peers/__init__.py` (empty).

Create `backend/src/nyota_control/peers/base.py`:

```python
from typing import Protocol


class PeerManagerError(Exception):
    pass


class PeerManager(Protocol):
    def add_peer(self, public_key: str, allowed_ip: str) -> None: ...
    def remove_peer(self, public_key: str) -> None: ...
    def list_peers(self) -> set[str]: ...
    def reconcile(self, desired: dict[str, str]) -> None: ...
```

Create `backend/src/nyota_control/peers/fake.py`:

```python
from nyota_control.peers.base import PeerManager


class FakePeerManager:
    def __init__(self):
        self.peers: dict[str, str] = {}

    def add_peer(self, public_key: str, allowed_ip: str) -> None:
        self.peers[public_key] = allowed_ip

    def remove_peer(self, public_key: str) -> None:
        self.peers.pop(public_key, None)

    def list_peers(self) -> set[str]:
        return set(self.peers)

    def reconcile(self, desired: dict[str, str]) -> None:
        self.peers = dict(desired)
```

- [ ] **Step 5: Add enrolment schemas and service**

Create `backend/src/nyota_control/schemas/enrolment.py`:

```python
from datetime import datetime

from pydantic import BaseModel, Field, field_validator

from nyota_control.security import validate_wireguard_key


class RedeemRequest(BaseModel):
    token: str = Field(min_length=20, max_length=128)
    display_name: str = Field(min_length=1, max_length=64)
    device_public_key: str = Field(min_length=40, max_length=128)
    app_version: str | None = Field(default=None, max_length=32)
    android_version: str | None = Field(default=None, max_length=32)

    @field_validator("device_public_key")
    @classmethod
    def validate_key(cls, value: str) -> str:
        return validate_wireguard_key(value)


class TunnelConfig(BaseModel):
    server_public_key: str
    endpoint: str
    address: str
    dns: str
    allowed_ips: str
    persistent_keepalive: int
    config_version: int
    policy: str


class RedeemResponse(BaseModel):
    device_id: str
    api_token: str
    config: TunnelConfig


class TokenCreateRequest(BaseModel):
    display_name: str = Field(min_length=1, max_length=64)


class TokenCreateResponse(BaseModel):
    id: str
    token: str
    expires_at: datetime


class TokenSummary(BaseModel):
    id: str
    display_name: str
    created_at: datetime
    expires_at: datetime
    redeemed_at: datetime | None


class TokenListResponse(BaseModel):
    items: list[TokenSummary]
```

Create `backend/src/nyota_control/services/enrolment.py`:

```python
from datetime import timedelta
from ipaddress import IPv4Network

from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.base import new_id, utcnow
from nyota_control.db.models import (
    Device,
    DeviceCredential,
    EnrolmentToken,
    Policy,
)
from nyota_control.peers.base import PeerManager, PeerManagerError
from nyota_control.schemas.enrolment import RedeemRequest
from nyota_control.security import (
    hash_token,
    new_token,
    validate_wireguard_key,
)
from nyota_control.services.audit import record_audit


class EnrolmentError(Exception):
    pass


class DuplicateKeyError(Exception):
    pass


class AddressPoolExhausted(Exception):
    pass


class PeerUnavailable(Exception):
    pass


def allocate_address(network: IPv4Network, server_ip: str, used: set[str]) -> str:
    for host in network.hosts():
        candidate = str(host)
        if candidate == server_ip or candidate in used:
            continue
        return candidate
    raise AddressPoolExhausted


def create_enrolment_token(
    session: Session,
    admin_id: str,
    display_name: str,
    ttl_minutes: int = 15,
) -> tuple[str, EnrolmentToken]:
    token = new_token()
    now = utcnow()
    record = EnrolmentToken(
        token_hash=hash_token(token),
        display_name=display_name,
        created_by_admin_id=admin_id,
        created_at=now,
        expires_at=now + timedelta(minutes=ttl_minutes),
    )
    session.add(record)
    session.flush()
    record_audit(
        session,
        "enrolment_token.create",
        "enrolment_token",
        actor_admin_id=admin_id,
        target_id=record.id,
        metadata={"display_name": display_name},
    )
    session.commit()
    return token, record


def redeem_enrolment(
    session: Session,
    settings,
    peer_manager: PeerManager,
    payload: RedeemRequest,
) -> tuple[Device, str, Policy]:
    now = utcnow()
    token = session.scalar(
        select(EnrolmentToken).where(
            EnrolmentToken.token_hash == hash_token(payload.token)
        )
    )
    if token is None or token.redeemed_at is not None or token.expires_at <= now:
        raise EnrolmentError("Invalid or expired token")

    public_key = validate_wireguard_key(payload.device_public_key)
    duplicate = session.scalar(
        select(Device).where(Device.device_public_key == public_key)
    )
    if duplicate is not None:
        raise DuplicateKeyError

    network = IPv4Network(settings.tunnel_subnet)
    used = set(session.scalars(select(Device.tunnel_address)).all())
    try:
        address = allocate_address(network, settings.server_tunnel_ip, used)
    except AddressPoolExhausted:
        raise

    policy = session.scalar(select(Policy).where(Policy.is_default.is_(True)))
    if policy is None:
        raise EnrolmentError("Default policy is not configured")

    device = Device(
        id=new_id(),
        display_name=payload.display_name,
        device_public_key=public_key,
        tunnel_address=address,
        status="active",
        app_version=payload.app_version,
        android_version=payload.android_version,
        policy_id=policy.id,
    )
    credential_token = new_token()
    credential = DeviceCredential(
        device_id=device.id,
        credential_hash=hash_token(credential_token),
    )
    session.add_all([device, credential])
    token.redeemed_at = now
    record_audit(
        session,
        "device.register",
        "device",
        target_id=device.id,
        metadata={"display_name": device.display_name, "address": address},
    )

    try:
        peer_manager.add_peer(public_key, f"{address}/32")
        session.commit()
    except PeerManagerError as error:
        session.rollback()
        raise PeerUnavailable from error
    except Exception:
        session.rollback()
        try:
            peer_manager.remove_peer(public_key)
        except Exception:
            pass
        raise

    return device, credential_token, policy
```

- [ ] **Step 6: Add the enrolment and admin-token routes**

Create `backend/src/nyota_control/api/enrolment.py`:

```python
from fastapi import APIRouter, Depends, HTTPException, Request, status
from sqlalchemy.orm import Session

from nyota_control.api.deps import get_current_admin
from nyota_control.db.session import get_db
from nyota_control.schemas.enrolment import RedeemRequest, RedeemResponse, TunnelConfig
from nyota_control.security import rate_key
from nyota_control.services.enrolment import (
    AddressPoolExhausted,
    DuplicateKeyError,
    EnrolmentError,
    PeerUnavailable,
    redeem_enrolment,
)
from nyota_control.services.rate_limit import (
    RateLimitExceeded,
    check_rate_limit,
    parse_rate,
)

router = APIRouter(prefix="/enrolment", tags=["enrolment"])


@router.post("/redeem", response_model=RedeemResponse, status_code=status.HTTP_201_CREATED)
def redeem(
    payload: RedeemRequest,
    request: Request,
    db: Session = Depends(get_db),
) -> RedeemResponse:
    settings = request.app.state.settings
    ip = request.client.host if request.client else "unknown"
    try:
        check_rate_limit(
            db,
            "enrolment_redeem",
            rate_key(ip),
            parse_rate(settings.rate_limit_enrol),
        )
    except RateLimitExceeded as error:
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="Too many enrolment attempts",
            headers={"Retry-After": str(error.retry_after)},
        ) from error

    try:
        device, credential_token, policy = redeem_enrolment(
            db,
            settings,
            request.app.state.peer_manager,
            payload,
        )
    except EnrolmentError as error:
        db.rollback()
        raise HTTPException(status_code=400, detail="Invalid or expired token") from error
    except DuplicateKeyError as error:
        db.rollback()
        raise HTTPException(status_code=409, detail="Device key already registered") from error
    except AddressPoolExhausted as error:
        db.rollback()
        raise HTTPException(status_code=503, detail="No tunnel addresses available") from error
    except PeerUnavailable as error:
        db.rollback()
        raise HTTPException(status_code=503, detail="Peer provisioning unavailable") from error

    return RedeemResponse(
        device_id=device.id,
        api_token=credential_token,
        config=TunnelConfig(
            server_public_key=settings.wg_server_public_key,
            endpoint=settings.wg_endpoint,
            address=f"{device.tunnel_address}/32",
            dns=settings.dns_address,
            allowed_ips=f"{settings.server_tunnel_ip}/32",
            persistent_keepalive=25,
            config_version=policy.config_version,
            policy=policy.name,
        ),
    )
```

Create `backend/src/nyota_control/api/admin/tokens.py`:

```python
from fastapi import APIRouter, Depends, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin, require_csrf
from nyota_control.db.models import EnrolmentToken
from nyota_control.db.session import get_db
from nyota_control.schemas.enrolment import (
    TokenCreateRequest,
    TokenCreateResponse,
    TokenListResponse,
    TokenSummary,
)
from nyota_control.services.enrolment import create_enrolment_token

router = APIRouter(prefix="/admin/enrolment-tokens", tags=["admin-enrolment"])


@router.post("", response_model=TokenCreateResponse, status_code=status.HTTP_201_CREATED)
def create_token(
    payload: TokenCreateRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> TokenCreateResponse:
    token, record = create_enrolment_token(db, context.user.id, payload.display_name)
    return TokenCreateResponse(id=record.id, token=token, expires_at=record.expires_at)


@router.get("", response_model=TokenListResponse)
def list_tokens(
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> TokenListResponse:
    records = db.scalars(
        select(EnrolmentToken).order_by(EnrolmentToken.created_at.desc())
    ).all()
    return TokenListResponse(
        items=[
            TokenSummary(
                id=record.id,
                display_name=record.display_name,
                created_at=record.created_at,
                expires_at=record.expires_at,
                redeemed_at=record.redeemed_at,
            )
            for record in records
        ]
    )
```

- [ ] **Step 7: Wire the peer manager and routers into the app**

Modify `backend/src/nyota_control/main.py`:

```python
from nyota_control.api.admin.tokens import router as admin_tokens_router
from nyota_control.api.enrolment import router as enrolment_router
from nyota_control.peers.fake import FakePeerManager

def create_app(settings: Settings | None = None, peer_manager=None) -> FastAPI:
    ...
    app.state.peer_manager = peer_manager or FakePeerManager()
    ...
    app.include_router(enrolment_router, prefix="/api/v1")
    app.include_router(admin_tokens_router, prefix="/api/v1")
```

Keep the existing admin auth include. `FakePeerManager` is the development/test
default; Task 8 changes production wiring to the `wg` CLI.

- [ ] **Step 8: Run the tests to verify they pass**

```bash
cd backend
uv run pytest tests/unit/test_address_allocation.py tests/integration/test_enrolment.py -v
```

Expected: all tests pass.

- [ ] **Step 9: Commit**

```bash
git add backend/src/nyota_control/peers backend/src/nyota_control/schemas \
  backend/src/nyota_control/services backend/src/nyota_control/api \
  backend/src/nyota_control/main.py backend/tests
git commit -m "feat: add single-step device enrolment and peer registration"
```

---

### Task 7: Device authentication, config, heartbeat and revocation

**Files:**
- Create: `backend/src/nyota_control/schemas/device.py`
- Create: `backend/src/nyota_control/services/devices.py`
- Create: `backend/src/nyota_control/api/device.py`
- Create: `backend/src/nyota_control/api/admin/devices.py`
- Modify: `backend/src/nyota_control/api/deps.py`
- Modify: `backend/src/nyota_control/main.py`
- Test: `backend/tests/integration/test_device_api.py`

**Interfaces:**
- Produces:
  - `DeviceContext(device, credential)`
  - `get_current_device`
  - `build_device_config(settings, device, policy) -> TunnelConfig`
  - `record_heartbeat(...)`
  - `revoke_device(...)`, `rotate_device_key(...)`
  - Device endpoints and admin device endpoints.
- Consumes: `TunnelConfig`, `PeerManager`, `AuditEvent`.

- [ ] **Step 1: Write the failing device integration test**

Create `backend/tests/integration/test_device_api.py`:

```python
from nyota_control.db.models import (
    AdminUser,
    Device,
    DeviceCredential,
    Policy,
)
from nyota_control.security import hash_password, hash_token


def _seed(db_session, credential="device-token"):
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
    device = Device(
        id="device-1",
        display_name="Living Room",
        device_public_key="MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=",
        tunnel_address="10.66.0.2",
        status="active",
        policy_id=policy.id,
    )
    db_session.add(device)
    db_session.add(
        DeviceCredential(
            device_id=device.id,
            credential_hash=hash_token(credential),
        )
    )
    db_session.commit()
    return device


def _auth(credential="device-token"):
    return {"Authorization": f"Bearer {credential}"}


def test_device_config_status_and_heartbeat(client, db_session):
    _seed(db_session)

    config = client.get("/api/v1/device/config", headers=_auth())
    assert config.status_code == 200
    assert config.json()["address"] == "10.66.0.2/32"
    assert "private" not in config.text.lower()

    heartbeat = client.post(
        "/api/v1/device/heartbeat",
        headers=_auth(),
        json={
            "app_version": "0.1.0",
            "android_version": "9",
            "vpn_state": "NOT_CONFIGURED",
            "dns_state": "NOT_CONFIGURED",
        },
    )
    assert heartbeat.status_code == 200
    assert heartbeat.json()["policy"] == "aggressive"

    status = client.get("/api/v1/device/status", headers=_auth())
    assert status.status_code == 200
    assert status.json()["last_seen_at"] is not None


def test_revocation_blocks_device_and_removes_peer(client, db_session):
    _seed(db_session)
    admin = db_session.query(AdminUser).one()
    login = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    ).json()

    # register a fake peer so revocation can remove it
    from nyota_control.security import validate_wireguard_key

    key = validate_wireguard_key(
        "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="
    )
    client.app.state.peer_manager.add_peer(key, "10.66.0.2/32")

    revoked = client.post(
        "/api/v1/admin/devices/device-1/revoke",
        headers={"X-CSRF-Token": login["csrf_token"]},
    )
    assert revoked.status_code == 200
    assert client.get("/api/v1/device/config", headers=_auth()).status_code == 401
    assert key not in client.app.state.peer_manager.list_peers()
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
cd backend
uv run pytest tests/integration/test_device_api.py -v
```

Expected: 404 because device routes do not exist.

- [ ] **Step 3: Add device schemas and auth dependency**

Create `backend/src/nyota_control/schemas/device.py`:

```python
from datetime import datetime

from pydantic import BaseModel, Field, field_validator

from nyota_control.security import validate_wireguard_key


class HeartbeatRequest(BaseModel):
    app_version: str | None = Field(default=None, max_length=32)
    android_version: str | None = Field(default=None, max_length=32)
    vpn_state: str | None = Field(default=None, max_length=32)
    dns_state: str | None = Field(default=None, max_length=32)


class HeartbeatResponse(BaseModel):
    config_version: int
    policy: str


class DeviceStatusResponse(BaseModel):
    id: str
    status: str
    last_seen_at: datetime | None
    config_version: int
    policy: str


class DeviceRenameRequest(BaseModel):
    display_name: str = Field(min_length=1, max_length=64)


class RotateKeyRequest(BaseModel):
    device_public_key: str = Field(min_length=40, max_length=128)

    @field_validator("device_public_key")
    @classmethod
    def validate_key(cls, value: str) -> str:
        return validate_wireguard_key(value)


class AdminDeviceSummary(BaseModel):
    id: str
    display_name: str
    status: str
    tunnel_address: str
    app_version: str | None
    android_version: str | None
    last_seen_at: datetime | None
    policy: str


class AdminDeviceDetail(AdminDeviceSummary):
    device_public_key: str
    config_version: int
    revoked_at: datetime | None
```

Modify `backend/src/nyota_control/api/deps.py` to add:

```python
from nyota_control.db.models import Device, DeviceCredential
from nyota_control.security import hash_token


@dataclass(frozen=True)
class DeviceContext:
    device: Device
    credential: DeviceCredential


def get_current_device(
    request: Request,
    db: Session = Depends(get_db),
) -> DeviceContext:
    header = request.headers.get("Authorization", "")
    scheme, _, token = header.partition(" ")
    if scheme.lower() != "bearer" or not token:
        raise HTTPException(status_code=401, detail="Not authenticated")

    credential = db.scalar(
        select(DeviceCredential).where(
            DeviceCredential.credential_hash == hash_token(token)
        )
    )
    now = utcnow()
    if (
        credential is None
        or credential.revoked_at is not None
        or (credential.expires_at is not None and credential.expires_at <= now)
    ):
        raise HTTPException(status_code=401, detail="Not authenticated")

    device = db.get(Device, credential.device_id)
    if device is None or device.status == "revoked" or device.revoked_at is not None:
        raise HTTPException(status_code=401, detail="Not authenticated")

    credential.last_used_at = now
    db.commit()
    return DeviceContext(device=device, credential=credential)
```

Add `select` to the existing SQLAlchemy import in `deps.py`.

- [ ] **Step 4: Implement device services**

Create `backend/src/nyota_control/services/devices.py`:

```python
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.base import utcnow
from nyota_control.db.models import (
    Device,
    DeviceCredential,
    DeviceHeartbeat,
    Policy,
)
from nyota_control.peers.base import PeerManager, PeerManagerError
from nyota_control.schemas.device import HeartbeatRequest
from nyota_control.schemas.enrolment import TunnelConfig
from nyota_control.schemas.device import RotateKeyRequest
from nyota_control.services.audit import record_audit
from nyota_control.services.enrolment import DuplicateKeyError, PeerUnavailable


def policy_for_device(session: Session, device: Device) -> Policy:
    if device.policy_id:
        policy = session.get(Policy, device.policy_id)
        if policy is not None:
            return policy
    policy = session.scalar(select(Policy).where(Policy.is_default.is_(True)))
    if policy is None:
        raise RuntimeError("Default policy is not configured")
    return policy


def build_device_config(settings, device: Device, policy: Policy) -> TunnelConfig:
    return TunnelConfig(
        server_public_key=settings.wg_server_public_key,
        endpoint=settings.wg_endpoint,
        address=f"{device.tunnel_address}/32",
        dns=settings.dns_address,
        allowed_ips=f"{settings.server_tunnel_ip}/32",
        persistent_keepalive=25,
        config_version=policy.config_version,
        policy=policy.name,
    )


def record_heartbeat(
    session: Session,
    device: Device,
    payload: HeartbeatRequest,
) -> Policy:
    now = utcnow()
    policy = policy_for_device(session, device)
    session.add(
        DeviceHeartbeat(
            device_id=device.id,
            app_version=payload.app_version,
            android_version=payload.android_version,
            vpn_state=payload.vpn_state,
            dns_state=payload.dns_state,
            observed_at=now,
        )
    )
    device.app_version = payload.app_version
    device.android_version = payload.android_version
    device.last_seen_at = now
    session.commit()
    return policy


def rename_device(session: Session, device: Device, display_name: str, admin_id: str) -> None:
    device.display_name = display_name
    record_audit(
        session,
        "device.rename",
        "device",
        actor_admin_id=admin_id,
        target_id=device.id,
        metadata={"display_name": display_name},
    )
    session.commit()


def revoke_device(
    session: Session,
    peer_manager: PeerManager,
    device: Device,
    admin_id: str,
) -> None:
    now = utcnow()
    device.status = "revoked"
    device.revoked_at = now
    for credential in session.scalars(
        select(DeviceCredential).where(DeviceCredential.device_id == device.id)
    ):
        credential.revoked_at = now
    record_audit(
        session,
        "device.revoke",
        "device",
        actor_admin_id=admin_id,
        target_id=device.id,
    )
    session.commit()
    try:
        peer_manager.remove_peer(device.device_public_key)
    except PeerManagerError as error:
        raise PeerUnavailable from error


def rotate_device_key(
    session: Session,
    peer_manager: PeerManager,
    device: Device,
    payload: RotateKeyRequest,
    admin_id: str,
) -> None:
    new_key = payload.device_public_key
    duplicate = session.scalar(
        select(Device).where(Device.device_public_key == new_key, Device.id != device.id)
    )
    if duplicate is not None:
        raise DuplicateKeyError
    old_key = device.device_public_key
    try:
        peer_manager.remove_peer(old_key)
        peer_manager.add_peer(new_key, f"{device.tunnel_address}/32")
    except PeerManagerError as error:
        raise PeerUnavailable from error
    device.device_public_key = new_key
    record_audit(
        session,
        "device.rotate_key",
        "device",
        actor_admin_id=admin_id,
        target_id=device.id,
    )
    session.commit()
```

- [ ] **Step 5: Add device and admin-device routes**

Create `backend/src/nyota_control/api/device.py`:

```python
from fastapi import APIRouter, Depends, Request
from sqlalchemy.orm import Session

from nyota_control.api.deps import DeviceContext, get_current_device
from nyota_control.db.session import get_db
from nyota_control.schemas.device import (
    DeviceStatusResponse,
    HeartbeatRequest,
    HeartbeatResponse,
)
from nyota_control.schemas.enrolment import TunnelConfig
from nyota_control.services.devices import (
    build_device_config,
    policy_for_device,
    record_heartbeat,
)

router = APIRouter(prefix="/device", tags=["device"])


@router.get("/config", response_model=TunnelConfig)
def config(
    request: Request,
    context: DeviceContext = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> TunnelConfig:
    policy = policy_for_device(db, context.device)
    return build_device_config(request.app.state.settings, context.device, policy)


@router.post("/heartbeat", response_model=HeartbeatResponse)
def heartbeat(
    payload: HeartbeatRequest,
    context: DeviceContext = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> HeartbeatResponse:
    policy = record_heartbeat(db, context.device, payload)
    return HeartbeatResponse(config_version=policy.config_version, policy=policy.name)


@router.get("/status", response_model=DeviceStatusResponse)
def status(
    context: DeviceContext = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> DeviceStatusResponse:
    policy = policy_for_device(db, context.device)
    return DeviceStatusResponse(
        id=context.device.id,
        status=context.device.status,
        last_seen_at=context.device.last_seen_at,
        config_version=policy.config_version,
        policy=policy.name,
    )
```

Create `backend/src/nyota_control/api/admin/devices.py`:

```python
from fastapi import APIRouter, Depends, HTTPException, Request
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin, require_csrf
from nyota_control.db.models import Device
from nyota_control.db.session import get_db
from nyota_control.schemas.device import (
    AdminDeviceDetail,
    AdminDeviceSummary,
    DeviceRenameRequest,
    RotateKeyRequest,
)
from nyota_control.services.devices import (
    policy_for_device,
    rename_device,
    revoke_device,
    rotate_device_key,
)
from nyota_control.services.enrolment import DuplicateKeyError, PeerUnavailable

router = APIRouter(prefix="/admin/devices", tags=["admin-devices"])


def _summary(device: Device, policy) -> AdminDeviceSummary:
    return AdminDeviceSummary(
        id=device.id,
        display_name=device.display_name,
        status=device.status,
        tunnel_address=device.tunnel_address,
        app_version=device.app_version,
        android_version=device.android_version,
        last_seen_at=device.last_seen_at,
        policy=policy.name,
    )


@router.get("", response_model=list[AdminDeviceSummary])
def list_devices(
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> list[AdminDeviceSummary]:
    devices = db.scalars(select(Device).order_by(Device.created_at.desc())).all()
    return [_summary(device, policy_for_device(db, device)) for device in devices]


@router.get("/{device_id}", response_model=AdminDeviceDetail)
def get_device(
    device_id: str,
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> AdminDeviceDetail:
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    policy = policy_for_device(db, device)
    return AdminDeviceDetail(
        **_summary(device, policy).model_dump(),
        device_public_key=device.device_public_key,
        config_version=policy.config_version,
        revoked_at=device.revoked_at,
    )


@router.patch("/{device_id}", response_model=AdminDeviceSummary)
def rename(
    device_id: str,
    payload: DeviceRenameRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> AdminDeviceSummary:
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    rename_device(db, device, payload.display_name, context.user.id)
    return _summary(device, policy_for_device(db, device))


@router.post("/{device_id}/revoke", response_model=AdminDeviceSummary)
def revoke(
    device_id: str,
    request: Request,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> AdminDeviceSummary:
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    try:
        revoke_device(db, request.app.state.peer_manager, device, context.user.id)
    except PeerUnavailable as error:
        raise HTTPException(status_code=503, detail="Peer removal unavailable") from error
    return _summary(device, policy_for_device(db, device))


@router.post("/{device_id}/rotate-key", response_model=AdminDeviceSummary)
def rotate_key(
    device_id: str,
    payload: RotateKeyRequest,
    request: Request,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> AdminDeviceSummary:
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    try:
        rotate_device_key(
            db,
            request.app.state.peer_manager,
            device,
            payload,
            context.user.id,
        )
    except DuplicateKeyError as error:
        raise HTTPException(status_code=409, detail="Device key already registered") from error
    except PeerUnavailable as error:
        raise HTTPException(status_code=503, detail="Peer update unavailable") from error
    return _summary(device, policy_for_device(db, device))
```

- [ ] **Step 6: Register routers**

Modify `backend/src/nyota_control/main.py`:

```python
from nyota_control.api.admin.devices import router as admin_devices_router
from nyota_control.api.device import router as device_router

    app.include_router(device_router, prefix="/api/v1")
    app.include_router(admin_devices_router, prefix="/api/v1")
```

- [ ] **Step 7: Run the test to verify it passes**

```bash
cd backend
uv run pytest tests/integration/test_device_api.py -v
```

Expected: both tests pass.

- [ ] **Step 8: Commit**

```bash
git add backend/src/nyota_control/api backend/src/nyota_control/schemas \
  backend/src/nyota_control/services backend/src/nyota_control/main.py \
  backend/tests/integration/test_device_api.py
git commit -m "feat: add device config, heartbeat and revocation APIs"
```

---

### Task 8: WireGuard CLI peer manager and reconciliation

**Files:**
- Create: `backend/src/nyota_control/peers/wg_cli.py`
- Create: `backend/src/nyota_control/services/reconcile.py`
- Create: `backend/src/nyota_control/api/admin/ops.py`
- Modify: `backend/src/nyota_control/main.py`
- Test: `backend/tests/unit/test_wg_cli.py`
- Test: `backend/tests/integration/test_reconcile.py`

**Interfaces:**
- Produces:
  - `WgCliPeerManager(interface, runner=subprocess.run)`
  - `reconcile_peers(session, peer_manager, admin_id=None) -> dict[str, int]`
  - `POST /api/v1/admin/reconcile`
  - `build_peer_manager(settings)`
- Consumes: `PeerManager`, `Device`, `validate_interface_name`, `validate_wireguard_key`.

- [ ] **Step 1: Write the failing `wg` command test**

Create `backend/tests/unit/test_wg_cli.py`:

```python
import subprocess

import pytest

from nyota_control.peers.wg_cli import WgCliPeerManager

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


class FakeRunner:
    def __init__(self):
        self.calls = []

    def __call__(self, args, **kwargs):
        self.calls.append(args)
        return subprocess.CompletedProcess(args, 0, stdout="", stderr="")


def test_add_and_remove_use_argument_arrays():
    runner = FakeRunner()
    manager = WgCliPeerManager("wg-nyota", runner=runner)

    manager.add_peer(KEY, "10.66.0.2/32")
    manager.remove_peer(KEY)

    assert runner.calls == [
        ["wg", "set", "wg-nyota", "peer", KEY, "allowed-ips", "10.66.0.2/32"],
        ["wg", "set", "wg-nyota", "peer", KEY, "remove"],
    ]


def test_invalid_interface_and_key_are_rejected():
    with pytest.raises(ValueError):
        WgCliPeerManager("wg0; rm -rf /", runner=FakeRunner())
    with pytest.raises(ValueError):
        WgCliPeerManager("wg-nyota", runner=FakeRunner()).add_peer("bad", "10.66.0.2/32")
```

- [ ] **Step 2: Write the failing reconciliation test**

Create `backend/tests/integration/test_reconcile.py`:

```python
from nyota_control.db.models import Device
from nyota_control.peers.fake import FakePeerManager
from nyota_control.services.reconcile import reconcile_peers


def test_reconcile_adds_desired_and_removes_unknown(db_session):
    db_session.add(
        Device(
            id="device-1",
            display_name="Living Room",
            device_public_key="MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=",
            tunnel_address="10.66.0.2",
            status="active",
        )
    )
    db_session.commit()

    peers = FakePeerManager()
    peers.add_peer("unknown-key", "10.66.0.99/32")
    result = reconcile_peers(db_session, peers)

    assert result == {"desired": 1, "removed": 1, "added": 1}
    assert peers.peers == {
        "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=": "10.66.0.2/32"
    }
```

- [ ] **Step 3: Run the tests to verify they fail**

```bash
cd backend
uv run pytest tests/unit/test_wg_cli.py tests/integration/test_reconcile.py -v
```

Expected: missing modules.

- [ ] **Step 4: Implement the CLI peer manager**

Create `backend/src/nyota_control/peers/wg_cli.py`:

```python
import ipaddress
import subprocess

from nyota_control.peers.base import PeerManager, PeerManagerError
from nyota_control.security import validate_interface_name, validate_wireguard_key


class WgCliPeerManager:
    def __init__(self, interface: str, runner=subprocess.run):
        self.interface = validate_interface_name(interface)
        self.runner = runner

    def _run(self, args: list[str]) -> subprocess.CompletedProcess:
        try:
            result = self.runner(args, capture_output=True, text=True, timeout=10)
        except (OSError, subprocess.TimeoutExpired) as error:
            raise PeerManagerError(str(error)) from error
        if result.returncode != 0:
            raise PeerManagerError(result.stderr.strip() or "wg command failed")
        return result

    def _validate_allowed_ip(self, allowed_ip: str) -> str:
        try:
            ipaddress.ip_interface(allowed_ip)
        except ValueError as error:
            raise ValueError("Invalid allowed IP") from error
        return allowed_ip

    def add_peer(self, public_key: str, allowed_ip: str) -> None:
        key = validate_wireguard_key(public_key)
        allowed = self._validate_allowed_ip(allowed_ip)
        self._run(
            ["wg", "set", self.interface, "peer", key, "allowed-ips", allowed]
        )

    def remove_peer(self, public_key: str) -> None:
        key = validate_wireguard_key(public_key)
        self._run(["wg", "set", self.interface, "peer", key, "remove"])

    def list_peers(self) -> set[str]:
        result = self._run(["wg", "show", self.interface, "dump"])
        peers = set()
        for line in result.stdout.splitlines()[1:]:
            columns = line.split("\t")
            if columns and columns[0]:
                peers.add(columns[0])
        return peers

    def reconcile(self, desired: dict[str, str]) -> None:
        live = self.list_peers()
        for key, allowed_ip in desired.items():
            if key not in live:
                self.add_peer(key, allowed_ip)
        for key in live - set(desired):
            self.remove_peer(key)
```

- [ ] **Step 5: Implement reconciliation and the admin trigger**

Create `backend/src/nyota_control/services/reconcile.py`:

```python
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.models import Device
from nyota_control.peers.base import PeerManager
from nyota_control.security import validate_wireguard_key
from nyota_control.services.audit import record_audit


def reconcile_peers(
    session: Session,
    peer_manager: PeerManager,
    admin_id: str | None = None,
) -> dict[str, int]:
    devices = session.scalars(
        select(Device).where(Device.status == "active", Device.revoked_at.is_(None))
    ).all()
    desired = {
        validate_wireguard_key(device.device_public_key): f"{device.tunnel_address}/32"
        for device in devices
    }
    before = peer_manager.list_peers()
    peer_manager.reconcile(desired)
    after = peer_manager.list_peers()
    result = {
        "desired": len(desired),
        "removed": len(before - after),
        "added": len(after - before),
    }
    record_audit(
        session,
        "wireguard.reconcile",
        "wireguard",
        actor_admin_id=admin_id,
        metadata=result,
    )
    session.commit()
    return result
```

Create `backend/src/nyota_control/api/admin/ops.py`:

```python
from fastapi import APIRouter, Depends, Request
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, require_csrf
from nyota_control.db.session import get_db
from nyota_control.services.reconcile import reconcile_peers

router = APIRouter(prefix="/admin", tags=["admin-operations"])


@router.post("/reconcile")
def reconcile(
    request: Request,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> dict[str, int]:
    return reconcile_peers(db, request.app.state.peer_manager, context.user.id)
```

- [ ] **Step 6: Wire the production peer manager and routes**

Modify `backend/src/nyota_control/main.py`:

```python
from nyota_control.api.admin.ops import router as admin_ops_router
from nyota_control.config import Settings, get_settings
from nyota_control.peers.fake import FakePeerManager
from nyota_control.peers.wg_cli import WgCliPeerManager


def build_peer_manager(settings: Settings):
    if settings.env == "test":
        return FakePeerManager()
    return WgCliPeerManager(settings.wg_interface)


def create_app(settings: Settings | None = None, peer_manager=None) -> FastAPI:
    settings = settings or get_settings()
    ...
    app.state.peer_manager = peer_manager or build_peer_manager(settings)
    ...
    app.include_router(admin_ops_router, prefix="/api/v1")
```

Add startup reconciliation in the lifespan:

```python
    @asynccontextmanager
    async def lifespan(app: FastAPI):
        if settings.env != "test":
            try:
                from nyota_control.services.reconcile import reconcile_peers
                with session_factory() as session:
                    reconcile_peers(session, app.state.peer_manager)
            except Exception:
                pass  # health reports degraded; do not crash the API
        yield
        engine.dispose()
```

The test environment uses `FakePeerManager` and skips startup reconciliation.

- [ ] **Step 7: Run the tests to verify they pass**

```bash
cd backend
uv run pytest tests/unit/test_wg_cli.py tests/integration/test_reconcile.py -v
```

Expected: all tests pass.

- [ ] **Step 8: Commit**

```bash
git add backend/src/nyota_control/peers backend/src/nyota_control/services \
  backend/src/nyota_control/api/admin/ops.py backend/src/nyota_control/main.py \
  backend/tests
git commit -m "feat: add WireGuard CLI peer management and reconciliation"
```

---

### Task 9: Policies, overview, audit and AdGuard interface

**Files:**
- Create: `backend/src/nyota_control/adguard/__init__.py`
- Create: `backend/src/nyota_control/adguard/base.py`
- Create: `backend/src/nyota_control/adguard/fake.py`
- Create: `backend/src/nyota_control/schemas/admin.py`
- Create: `backend/src/nyota_control/services/policies.py`
- Create: `backend/src/nyota_control/services/overview.py`
- Create: `backend/src/nyota_control/api/admin/policies.py`
- Create: `backend/src/nyota_control/api/admin/overview.py`
- Create: `backend/src/nyota_control/api/admin/audit.py`
- Modify: `backend/src/nyota_control/api/health.py`
- Modify: `backend/src/nyota_control/main.py`
- Modify: `backend/tests/conftest.py`
- Test: `backend/tests/integration/test_policies_overview.py`

**Interfaces:**
- Produces:
  - `AdGuardClient` protocol, `FakeAdGuardClient`, `NullAdGuardClient`
  - `seed_policies(session)`
  - `update_policy(session, policy, payload, admin_id) -> Policy`
  - `build_overview(session, peer_manager, adguard_client) -> dict`
  - Admin policies/overview/audit endpoints.
- Consumes: `Policy`, `Device`, `DeviceHeartbeat`, `AuditEvent`, `PeerManager`.

- [ ] **Step 1: Write the failing policy/overview test**

Create `backend/tests/integration/test_policies_overview.py`:

```python
from nyota_control.adguard.fake import FakeAdGuardClient
from nyota_control.db.models import AdminUser, Device, DeviceHeartbeat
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
    return response.json()["csrf_token"]


def test_seed_update_and_overview(client, db_session):
    csrf = _login(client, db_session)

    policies = client.get("/api/v1/admin/policies")
    assert policies.status_code == 200
    assert {item["name"] for item in policies.json()} == {"standard", "aggressive"}

    aggressive = next(item for item in policies.json() if item["name"] == "aggressive")
    updated = client.put(
        f"/api/v1/admin/policies/{aggressive['id']}",
        headers={"X-CSRF-Token": csrf},
        json={"enabled_categories": ["advertising", "tracking", "malware"]},
    )
    assert updated.status_code == 200
    assert updated.json()["config_version"] == aggressive["config_version"] + 1

    db_session.add(
        Device(
            id="device-1",
            display_name="Living Room",
            device_public_key="MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=",
            tunnel_address="10.66.0.2",
            status="active",
            last_seen_at=None,
        )
    )
    db_session.add(
        DeviceHeartbeat(
            device_id="device-1",
            vpn_state="NOT_CONFIGURED",
            dns_state="NOT_CONFIGURED",
        )
    )
    db_session.commit()

    overview = client.get("/api/v1/admin/overview")
    assert overview.status_code == 200
    body = overview.json()
    assert body["devices"]["total"] == 1
    assert body["devices"]["active"] == 1
    assert body["adguard"]["healthy"] is True
    assert body["adguard"]["statistics"]["queries"] == 100

    audit = client.get("/api/v1/admin/audit")
    assert audit.status_code == 200
    assert any(item["action"] == "policy.update" for item in audit.json()["items"])
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
cd backend
uv run pytest tests/integration/test_policies_overview.py -v
```

Expected: 404 because policy/overview routes do not exist.

- [ ] **Step 3: Add AdGuard and admin schemas**

Create `backend/src/nyota_control/adguard/__init__.py` (empty).

Create `backend/src/nyota_control/adguard/base.py`:

```python
from typing import Protocol


class AdGuardClient(Protocol):
    def health(self) -> bool: ...
    def statistics(self) -> dict: ...
    def filtering_status(self) -> dict: ...
```

Create `backend/src/nyota_control/adguard/fake.py`:

```python
class FakeAdGuardClient:
    def __init__(self):
        self.healthy = True
        self.stats = {
            "queries": 100,
            "blocked": 30,
            "block_rate": 0.3,
        }

    def health(self) -> bool:
        return self.healthy

    def statistics(self) -> dict:
        return dict(self.stats)

    def filtering_status(self) -> dict:
        return {"enabled": True}


class NullAdGuardClient:
    def health(self) -> bool:
        return False

    def statistics(self) -> dict:
        return {}

    def filtering_status(self) -> dict:
        return {}
```

Create `backend/src/nyota_control/schemas/admin.py`:

```python
from datetime import datetime

from pydantic import BaseModel, Field


class PolicyResponse(BaseModel):
    id: str
    name: str
    filtering_profile: str
    enabled_categories: list[str]
    config_version: int
    is_default: bool
    updated_at: datetime


class PolicyUpdateRequest(BaseModel):
    filtering_profile: str | None = Field(default=None, max_length=32)
    enabled_categories: list[str] | None = None
    is_default: bool | None = None


class AuditEventResponse(BaseModel):
    id: int
    actor_admin_id: str | None
    action: str
    target_type: str
    target_id: str | None
    metadata: dict
    created_at: datetime


class AuditListResponse(BaseModel):
    items: list[AuditEventResponse]


class OverviewResponse(BaseModel):
    devices: dict
    wireguard: dict
    adguard: dict
    default_policy: str | None
```

- [ ] **Step 4: Implement policy seeding/update and overview**

Create `backend/src/nyota_control/services/policies.py`:

```python
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.base import utcnow
from nyota_control.db.models import Policy
from nyota_control.schemas.admin import PolicyUpdateRequest
from nyota_control.services.audit import record_audit

STANDARD_CATEGORIES = ["advertising", "tracking", "analytics"]
AGGRESSIVE_CATEGORIES = [
    "advertising",
    "tracking",
    "analytics",
    "telemetry",
    "malware",
    "phishing",
]


class PolicyError(Exception):
    pass


def seed_policies(session: Session) -> None:
    standard = session.scalar(select(Policy).where(Policy.name == "standard"))
    aggressive = session.scalar(select(Policy).where(Policy.name == "aggressive"))
    has_default = session.scalar(select(Policy).where(Policy.is_default.is_(True))) is not None

    if standard is None:
        standard = Policy(
            name="standard",
            filtering_profile="standard",
            enabled_categories=list(STANDARD_CATEGORIES),
            is_default=False,
        )
        session.add(standard)
    if aggressive is None:
        aggressive = Policy(
            name="aggressive",
            filtering_profile="aggressive",
            enabled_categories=list(AGGRESSIVE_CATEGORIES),
            is_default=not has_default,
        )
        session.add(aggressive)
    if not has_default:
        aggressive.is_default = True
    session.commit()


def update_policy(
    session: Session,
    policy: Policy,
    payload: PolicyUpdateRequest,
    admin_id: str,
) -> Policy:
    if payload.is_default is False and policy.is_default:
        raise PolicyError("A default policy is required")

    if payload.filtering_profile is not None:
        policy.filtering_profile = payload.filtering_profile
    if payload.enabled_categories is not None:
        policy.enabled_categories = list(payload.enabled_categories)
    if payload.is_default is True:
        for other in session.scalars(select(Policy).where(Policy.id != policy.id)):
            other.is_default = False
        policy.is_default = True
    policy.config_version += 1
    policy.updated_at = utcnow()
    record_audit(
        session,
        "policy.update",
        "policy",
        actor_admin_id=admin_id,
        target_id=policy.id,
        metadata={"name": policy.name, "config_version": policy.config_version},
    )
    session.commit()
    return policy
```

Create `backend/src/nyota_control/services/overview.py`:

```python
from datetime import timedelta

from sqlalchemy import func, select
from sqlalchemy.orm import Session

from nyota_control.adguard.base import AdGuardClient
from nyota_control.db.base import utcnow
from nyota_control.db.models import Device, Policy
from nyota_control.peers.base import PeerManager


def build_overview(
    session: Session,
    peer_manager: PeerManager,
    adguard_client: AdGuardClient,
) -> dict:
    total = session.scalar(select(func.count()).select_from(Device)) or 0
    active = (
        session.scalar(
            select(func.count()).select_from(Device).where(Device.status == "active")
        )
        or 0
    )
    revoked = (
        session.scalar(
            select(func.count()).select_from(Device).where(Device.status == "revoked")
        )
        or 0
    )
    recent_cutoff = utcnow() - timedelta(minutes=10)
    recent = (
        session.scalar(
            select(func.count())
            .select_from(Device)
            .where(Device.last_seen_at >= recent_cutoff)
        )
        or 0
    )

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

    default_policy = session.scalar(select(Policy).where(Policy.is_default.is_(True)))
    return {
        "devices": {
            "total": total,
            "active": active,
            "revoked": revoked,
            "recently_seen": recent,
        },
        "wireguard": {"healthy": wireguard_healthy, "peer_count": peers},
        "adguard": {"healthy": adguard_healthy, "statistics": adguard_stats},
        "default_policy": default_policy.name if default_policy else None,
    }
```

- [ ] **Step 5: Add policy, overview and audit routes**

Create `backend/src/nyota_control/api/admin/policies.py`:

```python
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin, require_csrf
from nyota_control.db.models import Policy
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import PolicyResponse, PolicyUpdateRequest
from nyota_control.services.policies import PolicyError, update_policy

router = APIRouter(prefix="/admin/policies", tags=["admin-policies"])


def _response(policy: Policy) -> PolicyResponse:
    return PolicyResponse(
        id=policy.id,
        name=policy.name,
        filtering_profile=policy.filtering_profile,
        enabled_categories=policy.enabled_categories,
        config_version=policy.config_version,
        is_default=policy.is_default,
        updated_at=policy.updated_at,
    )


@router.get("", response_model=list[PolicyResponse])
def list_policies(
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> list[PolicyResponse]:
    return [_response(policy) for policy in db.scalars(select(Policy).order_by(Policy.name))]


@router.put("/{policy_id}", response_model=PolicyResponse)
def put_policy(
    policy_id: str,
    payload: PolicyUpdateRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> PolicyResponse:
    policy = db.get(Policy, policy_id)
    if policy is None:
        raise HTTPException(status_code=404, detail="Policy not found")
    try:
        update_policy(db, policy, payload, context.user.id)
    except PolicyError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    return _response(policy)
```

Create `backend/src/nyota_control/api/admin/overview.py`:

```python
from fastapi import APIRouter, Depends, Request
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin
from nyota_control.db.session import get_db
from nyota_control.services.overview import build_overview

router = APIRouter(prefix="/admin", tags=["admin-overview"])


@router.get("/overview")
def overview(
    request: Request,
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> dict:
    return build_overview(
        db,
        request.app.state.peer_manager,
        request.app.state.adguard_client,
    )
```

Create `backend/src/nyota_control/api/admin/audit.py`:

```python
from fastapi import APIRouter, Depends, Query
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin
from nyota_control.db.models import AuditEvent
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import AuditEventResponse, AuditListResponse

router = APIRouter(prefix="/admin/audit", tags=["admin-audit"])


@router.get("", response_model=AuditListResponse)
def list_audit(
    limit: int = Query(default=50, ge=1, le=200),
    offset: int = Query(default=0, ge=0),
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> AuditListResponse:
    events = db.scalars(
        select(AuditEvent)
        .order_by(AuditEvent.created_at.desc())
        .limit(limit)
        .offset(offset)
    ).all()
    return AuditListResponse(
        items=[
            AuditEventResponse(
                id=event.id,
                actor_admin_id=event.actor_admin_id,
                action=event.action,
                target_type=event.target_type,
                target_id=event.target_id,
                metadata=event.metadata_json,
                created_at=event.created_at,
            )
            for event in events
        ]
    )
```

- [ ] **Step 6: Wire AdGuard, seed policies and routers**

Modify `backend/tests/conftest.py`:

```python
from nyota_control.adguard.fake import FakeAdGuardClient

@pytest.fixture
def app(settings):
    return create_app(settings, adguard_client=FakeAdGuardClient())
```

Modify `backend/src/nyota_control/main.py`:

```python
from nyota_control.adguard.fake import NullAdGuardClient
from nyota_control.api.admin.audit import router as admin_audit_router
from nyota_control.api.admin.overview import router as admin_overview_router
from nyota_control.api.admin.policies import router as admin_policies_router
from nyota_control.services.policies import seed_policies


def create_app(settings: Settings | None = None, peer_manager=None, adguard_client=None) -> FastAPI:
    ...
    app.state.peer_manager = peer_manager or build_peer_manager(settings)
    app.state.adguard_client = adguard_client or NullAdGuardClient()
    ...
    app.include_router(admin_policies_router, prefix="/api/v1")
    app.include_router(admin_overview_router, prefix="/api/v1")
    app.include_router(admin_audit_router, prefix="/api/v1")
```

In the lifespan startup, seed policies:

```python
        with session_factory() as session:
            seed_policies(session)
```

- [ ] **Step 7: Update readiness with real checks**

Modify `backend/src/nyota_control/api/health.py`:

```python
@router.get("/health/ready")
def ready(request: Request, db: Session = Depends(get_db)) -> dict:
    checks = {"database": "ok", "wireguard": "unknown", "adguard": "unknown"}
    try:
        db.execute(text("SELECT 1"))
    except Exception:
        return {"status": "error", "checks": {**checks, "database": "error"}}

    try:
        request.app.state.peer_manager.list_peers()
        checks["wireguard"] = "ok"
    except Exception:
        checks["wireguard"] = "degraded"

    try:
        checks["adguard"] = "ok" if request.app.state.adguard_client.health() else "degraded"
    except Exception:
        checks["adguard"] = "degraded"

    return {"status": "ok", "checks": checks}
```

- [ ] **Step 8: Run the test to verify it passes**

```bash
cd backend
uv run pytest tests/integration/test_policies_overview.py -v
```

Expected: test passes.

- [ ] **Step 9: Commit**

```bash
git add backend/src/nyota_control/adguard backend/src/nyota_control/schemas/admin.py \
  backend/src/nyota_control/services backend/src/nyota_control/api \
  backend/src/nyota_control/main.py backend/tests
git commit -m "feat: add policies, overview, audit and readiness checks"
```

---

### Task 10: CLI, deployment examples, docs and final verification

**Files:**
- Create: `backend/src/nyota_control/cli.py`
- Create: `backend/.env.example`
- Create: `backend/README.md`
- Create: `backend/deploy/nyota-control.service`
- Create: `backend/deploy/nyota-control.env.example`
- Create: `backend/deploy/Caddyfile.example`
- Create: `backend/deploy/README.md`
- Test: `backend/tests/integration/test_openapi.py`

**Interfaces:**
- Produces:
  - CLI commands `create-admin`, `seed-policies`, `reconcile`, `purge-heartbeats`
  - Local run/test instructions
  - Additive systemd/Caddy examples
- Consumes: `Settings`, `build_engine`, `build_session_factory`, `build_peer_manager`, services.

- [ ] **Step 1: Write the failing OpenAPI test**

Create `backend/tests/integration/test_openapi.py`:

```python
def test_openapi_contains_the_public_contract(client):
    schema = client.get("/openapi.json").json()
    paths = schema["paths"]
    expected = {
        "/api/v1/enrolment/redeem",
        "/api/v1/device/config",
        "/api/v1/device/heartbeat",
        "/api/v1/device/status",
        "/api/v1/admin/auth/login",
        "/api/v1/admin/auth/logout",
        "/api/v1/admin/me",
        "/api/v1/admin/devices",
        "/api/v1/admin/enrolment-tokens",
        "/api/v1/admin/policies",
        "/api/v1/admin/overview",
        "/api/v1/admin/audit",
        "/api/v1/admin/reconcile",
        "/health/live",
        "/health/ready",
    }
    assert expected.issubset(set(paths))
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
cd backend
uv run pytest tests/integration/test_openapi.py -v
```

Expected: failure listing missing paths. Add any missing router includes before continuing.

- [ ] **Step 3: Implement the CLI**

Create `backend/src/nyota_control/cli.py`:

```python
import argparse
import getpass
from datetime import timedelta

from sqlalchemy import delete, select

from nyota_control.config import get_settings
from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminUser, DeviceHeartbeat
from nyota_control.db.session import build_engine, build_session_factory
from nyota_control.main import build_peer_manager
from nyota_control.security import hash_password
from nyota_control.services.policies import seed_policies
from nyota_control.services.reconcile import reconcile_peers


def _session():
    settings = get_settings()
    engine = build_engine(settings.database_url)
    return settings, build_session_factory(engine)


def create_admin(args) -> None:
    password = getpass.getpass("Admin password: ")
    confirm = getpass.getpass("Confirm password: ")
    if password != confirm or len(password) < 12:
        raise SystemExit("Passwords must match and be at least 12 characters")
    _, factory = _session()
    with factory() as session:
        if session.scalar(select(AdminUser).where(AdminUser.username == args.username)):
            raise SystemExit("Admin already exists")
        session.add(
            AdminUser(
                username=args.username,
                password_hash=hash_password(password),
                role=args.role,
            )
        )
        session.commit()
    print(f"Created {args.role} {args.username}")


def seed(args) -> None:
    _, factory = _session()
    with factory() as session:
        seed_policies(session)
    print("Policies seeded")


def reconcile(args) -> None:
    settings, factory = _session()
    peer_manager = build_peer_manager(settings)
    with factory() as session:
        result = reconcile_peers(session, peer_manager)
    print(result)


def purge_heartbeats(args) -> None:
    _, factory = _session()
    cutoff = utcnow() - timedelta(days=args.days)
    with factory() as session:
        session.execute(delete(DeviceHeartbeat).where(DeviceHeartbeat.observed_at < cutoff))
        session.commit()
    print(f"Purged heartbeats older than {args.days} days")


def main() -> None:
    parser = argparse.ArgumentParser(prog="nyota-control")
    sub = parser.add_subparsers(dest="command", required=True)

    admin = sub.add_parser("create-admin")
    admin.add_argument("--username", required=True)
    admin.add_argument("--role", choices=["owner", "admin"], default="owner")
    admin.set_defaults(func=create_admin)

    sub.add_parser("seed-policies").set_defaults(func=seed)
    sub.add_parser("reconcile").set_defaults(func=reconcile)
    purge = sub.add_parser("purge-heartbeats")
    purge.add_argument("--days", type=int, default=90)
    purge.set_defaults(func=purge_heartbeats)

    args = parser.parse_args()
    args.func(args)


if __name__ == "__main__":
    main()
```

- [ ] **Step 4: Add local documentation and environment example**

Create `backend/.env.example`:

```dotenv
NYOTA_ENV=development
NYOTA_DATABASE_URL=sqlite+pysqlite:///./nyota.db
NYOTA_PUBLIC_BASE_URL=http://127.0.0.1:8000
NYOTA_TUNNEL_SUBNET=10.66.0.0/24
NYOTA_SERVER_TUNNEL_IP=10.66.0.1
NYOTA_WG_INTERFACE=wg-nyota
NYOTA_WG_ENDPOINT=nyota.tands.co.ke:51821
NYOTA_WG_SERVER_PUBLIC_KEY=
NYOTA_DNS_ADDRESS=10.66.0.1
NYOTA_SESSION_TTL_MINUTES=720
NYOTA_COOKIE_SECURE=false
NYOTA_ADGUARD_URL=http://127.0.0.1:3000
NYOTA_RATE_LIMIT_LOGIN=5/15m
NYOTA_RATE_LIMIT_ENROL=10/15m
NYOTA_RATE_LIMIT_HEARTBEAT=120/m
NYOTA_ALLOWED_HOSTS=nyota.tands.co.ke,localhost,127.0.0.1,testserver
```

Create `backend/README.md`:

```markdown
# Nyota Control

FastAPI management service for Nyota TV.

## Local development

```bash
cd backend
uv sync
cp .env.example .env
uv run alembic upgrade head
uv run python -m nyota_control.cli create-admin --username owner
uv run python -m nyota_control.cli seed-policies
uv run uvicorn nyota_control.main:app --reload --host 127.0.0.1 --port 8000
```

OpenAPI: <http://127.0.0.1:8000/docs>

## Tests

```bash
uv run pytest
```

No real WireGuard or AdGuard instance is required; tests use fakes.

## Production

Deployment is intentionally not performed by this sub-project. Read
`deploy/README.md` first. The existing `production server` services must not be
changed or stopped.
```

- [ ] **Step 5: Add additive deployment examples**

Create `backend/deploy/nyota-control.service`:

```ini
[Unit]
Description=Nyota Control API
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
User=nyota-control
Group=nyota-control
WorkingDirectory=<install-dir>
EnvironmentFile=<config-dir>/nyota.env
ExecStart=<install-dir>/.venv/bin/uvicorn nyota_control.main:app --host 127.0.0.1 --port 8000 --proxy-headers
Restart=on-failure
RestartSec=3
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ProtectHome=true
ReadWritePaths=<data-dir>
UMask=0077

[Install]
WantedBy=multi-user.target
```

Create `backend/deploy/nyota-control.env.example`:

```dotenv
NYOTA_ENV=production
NYOTA_DATABASE_URL=sqlite+pysqlite:///<data-dir>/nyota.db
NYOTA_PUBLIC_BASE_URL=https://nyota.tands.co.ke
NYOTA_TUNNEL_SUBNET=10.66.0.0/24
NYOTA_SERVER_TUNNEL_IP=10.66.0.1
NYOTA_WG_INTERFACE=wg-nyota
NYOTA_WG_ENDPOINT=nyota.tands.co.ke:51821
NYOTA_WG_SERVER_PUBLIC_KEY=
NYOTA_DNS_ADDRESS=10.66.0.1
NYOTA_SESSION_TTL_MINUTES=720
NYOTA_COOKIE_SECURE=true
NYOTA_ADGUARD_URL=http://127.0.0.1:3000
NYOTA_ALLOWED_HOSTS=nyota.tands.co.ke
```

Create `backend/deploy/Caddyfile.example`:

```caddyfile
# Add this block to the existing Caddy configuration. Do not replace the file.
nyota.tands.co.ke {
    encode gzip
    reverse_proxy 127.0.0.1:8000
}
```

Create `backend/deploy/README.md`:

```markdown
# Deployment notes

This is an additive deployment example. Do not deploy it over an existing
service without inspecting `production server` first.

1. Read-only inspect existing services, ports, reverse-proxy configuration,
   WireGuard interfaces and firewall rules.
2. Choose an unused WireGuard interface (default `wg-nyota`) and UDP port
   (default 51821). Never touch `wg0` or another existing interface.
3. Create a dedicated `nyota-control` service user and `<data-dir>`.
4. Install the API under `<install-dir>`, run Alembic, seed policies and
   create the owner account via the CLI.
5. Add the Caddy site block additively; do not replace the existing Caddyfile.
6. Keep AdGuard Home's admin UI private.
7. Back up the SQLite database and WireGuard server configuration, and document
   a rollback path.

The API binds to `127.0.0.1:8000`; Caddy terminates TLS for
`nyota.tands.co.ke`.
```

- [ ] **Step 6: Run the full test suite and CLI help**

```bash
cd backend
uv run pytest
uv run python -m nyota_control.cli --help
```

Expected: all tests pass; CLI lists the four commands.

- [ ] **Step 7: Commit**

```bash
git add backend
git commit -m "feat: add CLI, deployment examples and backend documentation"
```

---

## Self-Review

**Spec coverage:**

- FastAPI/SQLAlchemy/SQLite/Alembic: Tasks 1–2.
- Argon2id, sessions, CSRF, roles: Tasks 3, 5.
- Rate limits: Task 4.
- Single-step enrolment, hashed tokens, address allocation: Task 6.
- Device credentials/config/heartbeat/revocation: Task 7.
- Dedicated WireGuard CLI manager and reconciliation: Task 8.
- Policies, audit, overview, AdGuard read-only interface/readiness: Task 9.
- CLI, deployment examples, docs, OpenAPI: Task 10.
- No admin HTML, AdGuard writes, server changes or release signing: global constraints.
- `nyota.tands.co.ke` and `production server` coexistence: config and deploy docs.

**Placeholder scan:** No `TBD`, `TODO`, “implement later”, “similar to Task N” or
unfinished code steps. Generated Alembic files are produced by the explicit
`alembic init`/`revision` commands.

**Type consistency:**

- `PeerManager.add_peer(public_key, allowed_ip)`, `remove_peer`,
  `list_peers`, `reconcile(Map)` are used consistently in Tasks 6–9.
- `TunnelConfig` is defined in Task 6 and reused by device config in Task 7.
- `DeviceContext` and `AdminContext` are defined before use.
- `record_audit` is defined in Task 5 and used in later services.
- `check_rate_limit`/`RateSpec` are defined in Task 4 and used in Tasks 5–6.
- `build_peer_manager` is defined in Task 8 and used by the CLI.

## Execution notes (2026-12-07)

The committed `backend/` code is authoritative where it differs from the
snippets above. The executed deviations are:

- Rate specs accept both `5/15m` and `120/m`; the parser uses
  `^(\d+)/(?:(\d+))?([smh])$` with an implicit window of one unit.
- Admin auth is mounted at `/api/v1/admin` with `/auth/login`,
  `/auth/logout` and `/me`, matching the documented contract.
- Readiness returns HTTP 503 when the database or startup checks fail. Startup
  policy-seed and WireGuard-reconciliation failures are logged, recorded in
  app state and reported as degraded/error; they are not silently swallowed.
- Integration tests rely on lifespan-seeded policies rather than inserting a
  second default policy, which would violate the partial unique index.
- Backend tests pass: `cd backend && uv run pytest` — 24 passed.





