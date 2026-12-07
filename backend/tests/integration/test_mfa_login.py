import pyotp
from cryptography.fernet import Fernet

from nyota_control.db.models import AdminUser
from nyota_control.security import hash_password
from nyota_control.services.mfa import generate_recovery_codes

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


def _mfa_admin(db_session):
    secret = pyotp.random_base32()
    admin = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
        mfa_enabled=True,
        totp_secret_encrypted=Fernet(KEY).encrypt(secret.encode()).decode(),
    )
    db_session.add(admin)
    db_session.commit()
    return admin, secret


def test_login_requires_totp_then_creates_session(client, db_session):
    _, secret = _mfa_admin(db_session)

    password_step = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    )
    assert password_step.status_code == 200
    assert password_step.json()["mfa_required"] is True
    challenge = password_step.json()["challenge_token"]
    assert "nyota_session" not in client.cookies

    code = pyotp.TOTP(secret).now()
    verified = client.post(
        "/api/v1/admin/auth/mfa/verify",
        json={"challenge_token": challenge, "code": code},
    )
    assert verified.status_code == 200
    assert verified.json()["csrf_token"]
    assert "nyota_session" in client.cookies
    assert client.get("/api/v1/admin/me").status_code == 200


def test_recovery_code_can_complete_login(client, db_session):
    admin, _ = _mfa_admin(db_session)
    codes = generate_recovery_codes(db_session, admin)
    challenge = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    ).json()["challenge_token"]

    response = client.post(
        "/api/v1/admin/auth/mfa/verify",
        json={"challenge_token": challenge, "code": codes[0]},
    )
    assert response.status_code == 200
