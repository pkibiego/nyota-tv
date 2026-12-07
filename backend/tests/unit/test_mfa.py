import pyotp

from nyota_control.config import Settings
from nyota_control.db.models import AdminUser
from nyota_control.security import hash_password
from nyota_control.services.mfa import (
    confirm_enrollment,
    consume_recovery_code,
    generate_recovery_codes,
    start_enrollment,
    verify_totp,
)

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


def _settings():
    return Settings(
        env="test",
        database_url="sqlite+pysqlite:///:memory:",
        cookie_secure=False,
        mfa_encryption_key=KEY,
    )


def test_totp_enrollment_and_replay(db_session):
    admin = AdminUser(username="owner", password_hash=hash_password("correct horse"))
    db_session.add(admin)
    db_session.commit()

    secret, uri = start_enrollment(db_session, admin, _settings())
    assert "otpauth://" in uri
    code = pyotp.TOTP(secret).now()
    codes = confirm_enrollment(db_session, admin, code, _settings())
    assert len(codes) == 10
    assert admin.mfa_enabled is True

    admin.last_totp_step = 0
    db_session.commit()
    first_code = pyotp.TOTP(secret).now()
    assert verify_totp(db_session, admin, first_code, _settings()) is True
    assert verify_totp(db_session, admin, first_code, _settings()) is False


def test_recovery_code_is_single_use(db_session):
    admin = AdminUser(username="owner", password_hash=hash_password("correct horse"))
    db_session.add(admin)
    db_session.commit()
    codes = generate_recovery_codes(db_session, admin)
    assert consume_recovery_code(db_session, admin, codes[0]) is True
    assert consume_recovery_code(db_session, admin, codes[0]) is False
