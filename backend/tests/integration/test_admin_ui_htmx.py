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
    page = client.get("/admin/login")
    assert page.status_code == 200
    login = client.post(
        "/admin/login",
        data={"username": "owner", "password": "correct horse"},
        follow_redirects=False,
    )
    assert login.status_code == 303
    page = client.get("/admin/allowlist")
    return page.text.split('name="csrf_token" value="', 1)[1].split('"', 1)[0]


def test_htmx_token_allowlist_and_system_partials(client, db_session):
    csrf = _login(client, db_session)
    headers = {"HX-Request": "true"}

    token = client.post(
        "/admin/tokens",
        data={"csrf_token": csrf, "display_name": "Living Room"},
        headers=headers,
    )
    assert token.status_code == 200
    assert "<!doctype html>" not in token.text.lower()
    assert "Token created" in token.text

    added = client.post(
        "/admin/allowlist",
        data={"csrf_token": csrf, "domain": "example.com", "reason": "School portal"},
        headers=headers,
    )
    assert added.status_code == 200
    assert "example.com" in added.text
    assert "<tbody>" not in added.text

    system = client.get("/admin/system", headers=headers)
    assert system.status_code == 200
    assert "WireGuard" in system.text
    assert "<!doctype html>" not in system.text.lower()


def test_security_page_and_mfa_enrollment_render(client, db_session):
    csrf = _login(client, db_session)
    page = client.get("/admin/security")
    assert page.status_code == 200
    assert "Authenticator app" in page.text
    assert "Set up authenticator" in page.text

    enrolled = client.post(
        "/admin/security/enroll",
        data={"csrf_token": csrf},
    )
    assert enrolled.status_code == 200
    assert "otpauth://" in enrolled.text
    assert "svg" in enrolled.text.lower()
