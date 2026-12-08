from datetime import timedelta

from sqlalchemy import select

from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminUser, Device, DevicePairing, Policy
from nyota_control.security import hash_password, hash_token

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


def _seed(db_session):
    admin = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
    )
    policy = db_session.scalar(select(Policy).where(Policy.name == "aggressive"))
    assert policy is not None
    db_session.add(admin)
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
            expires_at=utcnow() + timedelta(minutes=10),
        )
    )
    db_session.commit()
    _login(client)

    page = client.get("/admin/devices")
    assert page.status_code == 200
    assert "K7M4-P9Q2" in page.text
    assert "Authorize" in page.text

    marker = 'name="csrf_token" value="'
    start = page.text.index(marker) + len(marker)
    csrf = page.text[start:page.text.index('"', start)]
    response = client.post(
        "/admin/pairings/pair-1/approve",
        data={"csrf_token": csrf},
        follow_redirects=False,
    )
    assert response.status_code == 303
    db_session.expire_all()
    assert db_session.get(DevicePairing, "pair-1").approved_at is not None
