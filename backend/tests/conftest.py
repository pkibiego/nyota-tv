import pytest
from fastapi.testclient import TestClient

from nyota_control.adguard.fake import FakeAdGuardClient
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
        mfa_encryption_key="MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=",
    )


@pytest.fixture
def app(settings):
    return create_app(settings, adguard_client=FakeAdGuardClient())


@pytest.fixture
def client(app):
    Base.metadata.create_all(app.state.engine)
    with TestClient(app) as test_client:
        yield test_client


@pytest.fixture
def db_session(app):
    Base.metadata.create_all(app.state.engine)
    with app.state.session_factory() as session:
        yield session
