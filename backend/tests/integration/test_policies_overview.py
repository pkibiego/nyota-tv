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
