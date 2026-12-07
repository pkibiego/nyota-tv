from nyota_control.db.models import AdminUser
from nyota_control.security import hash_password


def _admin(db_session, must_change=False):
    admin = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
        must_change_password=must_change,
    )
    db_session.add(admin)
    db_session.commit()
    return admin


def test_anonymous_redirect_and_login(client, db_session):
    _admin(db_session)
    anonymous = client.get("/admin/security", follow_redirects=False)
    assert anonymous.status_code == 303
    assert anonymous.headers["location"].startswith("/admin/login?next=")

    page = client.get("/admin/login")
    assert page.status_code == 200
    assert "Nyota Admin" in page.text

    login = client.post(
        "/admin/login",
        data={"username": "owner", "password": "correct horse"},
        follow_redirects=False,
    )
    assert login.status_code == 303
    assert login.headers["location"] == "/admin"
    assert "nyota_session" in client.cookies


def test_password_change_gate_and_form_csrf(client, db_session):
    _admin(db_session, must_change=True)
    client.post(
        "/admin/login",
        data={"username": "owner", "password": "correct horse"},
        follow_redirects=False,
    )
    gate = client.get("/admin/security", follow_redirects=False)
    assert gate.status_code == 303
    assert gate.headers["location"] == "/admin/password"

    page = client.get("/admin/password")
    assert page.status_code == 200
    assert "csrf_token" in page.text

    missing_csrf = client.post(
        "/admin/password",
        data={"current_password": "correct horse", "new_password": "a long new password"},
        follow_redirects=False,
    )
    assert missing_csrf.status_code == 422
