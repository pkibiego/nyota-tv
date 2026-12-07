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
