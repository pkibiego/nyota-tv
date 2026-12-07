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
