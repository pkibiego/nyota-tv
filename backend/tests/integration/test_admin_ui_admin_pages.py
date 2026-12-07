from nyota_control.db.models import AdminUser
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
    login = client.post(
        "/admin/login",
        data={"username": "owner", "password": "correct horse"},
        follow_redirects=False,
    )
    assert login.status_code == 303
    page = client.get("/admin/allowlist")
    assert page.status_code == 200
    csrf = page.text.split('name="csrf_token" value="', 1)[1].split('"', 1)[0]
    return csrf


def test_admin_pages_and_actions(client, db_session):
    csrf = _login(client, db_session)

    assert client.get("/admin/system").status_code == 200
    assert client.get("/admin/audit").status_code == 200
    assert client.get("/admin/users").status_code == 200
    assert client.get("/admin/query-log").status_code == 200

    created = client.post(
        "/admin/allowlist",
        data={"csrf_token": csrf, "domain": "example.com", "reason": "School portal"},
        follow_redirects=False,
    )
    assert created.status_code == 303
    page = client.get("/admin/allowlist")
    assert "example.com" in page.text

    user = client.post(
        "/admin/users",
        data={"csrf_token": csrf, "username": "alex", "role": "admin"},
        follow_redirects=False,
    )
    assert user.status_code == 200
    assert "Temporary password" in user.text
    assert "alex" in user.text
