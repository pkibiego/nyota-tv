from fastapi.testclient import TestClient

from nyota_control.config import Settings
from nyota_control.db import models  # noqa: F401
from nyota_control.db.base import Base
from nyota_control.main import create_app


def test_live_and_ready_health(tmp_path):
    settings = Settings(
        env="test",
        database_url=f"sqlite+pysqlite:///{tmp_path / 'nyota.db'}",
        cookie_secure=False,
    )
    app = create_app(settings)
    Base.metadata.create_all(app.state.engine)

    with TestClient(app) as client:
        live = client.get("/health/live")
        ready = client.get("/health/ready")

    assert live.status_code == 200
    assert live.json() == {"status": "ok"}
    assert ready.status_code == 200
    assert ready.json()["status"] == "ok"
    assert ready.json()["checks"]["database"] == "ok"


def test_ready_returns_503_when_database_is_unavailable(tmp_path):
    settings = Settings(
        env="test",
        database_url=f"sqlite+pysqlite:///{tmp_path / 'missing' / 'nyota.db'}",
        cookie_secure=False,
    )
    app = create_app(settings)

    with TestClient(app) as client:
        ready = client.get("/health/ready")

    assert ready.status_code == 503
    assert ready.json()["status"] == "error"
    assert ready.json()["checks"]["database"] == "error"
