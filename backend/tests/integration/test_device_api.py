from nyota_control.db.models import (
    AdminUser,
    Device,
    DeviceCredential,
)
from nyota_control.security import hash_password, hash_token, validate_wireguard_key

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


def _seed(db_session, credential="device-token"):
    admin = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
    )
    db_session.add(admin)
    db_session.flush()
    device = Device(
        id="device-1",
        display_name="Living Room",
        device_public_key=KEY,
        tunnel_address="10.66.0.2",
        status="active",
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
    login = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    ).json()

    key = validate_wireguard_key(KEY)
    client.app.state.peer_manager.add_peer(key, "10.66.0.2/32")

    revoked = client.post(
        "/api/v1/admin/devices/device-1/revoke",
        headers={"X-CSRF-Token": login["csrf_token"]},
    )
    assert revoked.status_code == 200
    assert client.get("/api/v1/device/config", headers=_auth()).status_code == 401
    assert key not in client.app.state.peer_manager.list_peers()


def test_heartbeat_is_rate_limited_per_device(client, db_session, app):
    _seed(db_session)
    app.state.settings.rate_limit_heartbeat = "2/m"
    body = {
        "app_version": "0.3.3",
        "android_version": "12",
        "vpn_state": "CONNECTED",
        "dns_state": "CONNECTED",
    }
    for _ in range(2):
        assert client.post("/api/v1/device/heartbeat", headers=_auth(), json=body).status_code == 200

    limited = client.post("/api/v1/device/heartbeat", headers=_auth(), json=body)
    assert limited.status_code == 429
    assert int(limited.headers["Retry-After"]) >= 1
