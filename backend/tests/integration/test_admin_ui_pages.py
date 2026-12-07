from sqlalchemy import select

from nyota_control.db.models import AdminUser, Device, Policy
from nyota_control.security import hash_password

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
