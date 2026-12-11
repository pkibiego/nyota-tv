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


def test_login_failures_never_store_the_typed_username(client, db_session):
    from nyota_control.db.models import AuditEvent

    db_session.add(
        AdminUser(username="owner", password_hash=hash_password("correct horse"), role="owner")
    )
    db_session.commit()

    response = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "Owner", "password": "wrong"},
    )
    assert response.status_code == 401

    event = db_session.query(AuditEvent).filter_by(action="admin.login_failed").first()
    assert event is not None
    payload = event.metadata_json
    assert payload["username_match"] is True
    assert len(payload["username_hash"]) == 12
    assert "username" not in payload
    assert "Owner" not in str(payload)


def test_per_ip_login_bucket_stops_username_spraying(client, db_session, app):
    db_session.add(
        AdminUser(username="owner", password_hash=hash_password("correct horse"), role="owner")
    )
    db_session.commit()
    # Per-(ip, username) budget stays generous; the IP ceiling is what must bite.
    app.state.settings.rate_limit_login = "100/15m"
    app.state.settings.rate_limit_login_ip = "3/15m"

    statuses = [
        client.post(
            "/api/v1/admin/auth/login",
            json={"username": f"spray{index}", "password": "x"},
        ).status_code
        for index in range(4)
    ]
    assert statuses[:3] == [401, 401, 401]
    assert statuses[3] == 429
