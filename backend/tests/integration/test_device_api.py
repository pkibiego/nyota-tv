from nyota_control.db.models import (
    AdminUser,
    Device,
    DeviceCredential,
    Policy,
)
from nyota_control.security import hash_password, hash_token, validate_wireguard_key

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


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
        device_public_key=KEY,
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
