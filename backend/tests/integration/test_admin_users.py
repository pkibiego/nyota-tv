from nyota_control.db.models import AdminUser
from nyota_control.security import hash_password


def _owner(db_session):
    owner = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
    )
    db_session.add(owner)
    db_session.commit()
    return owner


def _login(client, username="owner", password="correct horse"):
    response = client.post(
        "/api/v1/admin/auth/login",
        json={"username": username, "password": password},
    )
    assert response.status_code == 200
    return response.json()


def test_owner_creates_user_and_new_user_changes_password(client, db_session):
    _owner(db_session)
    owner = _login(client)

    created = client.post(
        "/api/v1/admin/users",
        headers={"X-CSRF-Token": owner["csrf_token"]},
        json={"username": "alex", "role": "admin"},
    )
    assert created.status_code == 201
    temp_password = created.json()["temporary_password"]
    assert created.json()["user"]["must_change_password"] is True

    alex = _login(client, "alex", temp_password)
    assert alex["user"]["must_change_password"] is True

    changed = client.post(
        "/api/v1/admin/me/password",
        headers={"X-CSRF-Token": alex["csrf_token"]},
        json={"current_password": temp_password, "new_password": "a long new password"},
    )
    assert changed.status_code == 204
    assert _login(client, "alex", "a long new password")["csrf_token"]


def test_admin_cannot_manage_users_and_last_owner_is_protected(client, db_session):
    owner = _owner(db_session)
    owner_login = _login(client)
    created = client.post(
        "/api/v1/admin/users",
        headers={"X-CSRF-Token": owner_login["csrf_token"]},
        json={"username": "alex", "role": "admin"},
    )
    assert created.status_code == 201

    alex = _login(client, "alex", created.json()["temporary_password"])
    forbidden = client.get("/api/v1/admin/users", headers={"X-CSRF-Token": alex["csrf_token"]})
    assert forbidden.status_code == 403

    owner_again = _login(client, "owner", "correct horse")
    deactivate = client.patch(
        f"/api/v1/admin/users/{owner.id}",
        headers={"X-CSRF-Token": owner_again["csrf_token"]},
        json={"is_active": False},
    )
    assert deactivate.status_code == 400
