import secrets
import time
from datetime import timedelta

import pyotp
from cryptography.fernet import Fernet, InvalidToken
from sqlalchemy import delete, select, update
from sqlalchemy.orm import Session

from nyota_control.config import Settings
from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminUser, MfaChallenge, MfaRecoveryCode
from nyota_control.security import hash_token, new_token


class MfaError(Exception):
    pass


def _fernet(settings: Settings) -> Fernet:
    if not settings.mfa_encryption_key:
        raise MfaError("MFA encryption key is not configured")
    try:
        return Fernet(settings.mfa_encryption_key.encode())
    except Exception as error:
        raise MfaError("Invalid MFA encryption key") from error


def encrypt_secret(secret: str, settings: Settings) -> str:
    return _fernet(settings).encrypt(secret.encode()).decode()


def decrypt_secret(value: str, settings: Settings) -> str:
    try:
        return _fernet(settings).decrypt(value.encode()).decode()
    except InvalidToken as error:
        raise MfaError("Could not decrypt MFA secret") from error


def _current_step() -> int:
    return int(time.time() // 30)


def verify_totp(
    session: Session,
    admin: AdminUser,
    code: str,
    settings: Settings,
) -> bool:
    if not admin.totp_secret_encrypted:
        return False
    secret = decrypt_secret(admin.totp_secret_encrypted, settings)
    if not pyotp.TOTP(secret).verify(code.strip(), valid_window=1):
        return False
    step = _current_step()
    result = session.execute(
        update(AdminUser)
        .where(AdminUser.id == admin.id, AdminUser.last_totp_step < step)
        .values(last_totp_step=step)
    )
    if result.rowcount != 1:
        session.rollback()
        return False
    admin.last_totp_step = step
    session.commit()
    return True


def generate_recovery_codes(session: Session, admin: AdminUser, count: int = 10) -> list[str]:
    session.execute(delete(MfaRecoveryCode).where(MfaRecoveryCode.admin_user_id == admin.id))
    plaintext = []
    for _ in range(count):
        raw = secrets.token_hex(16)
        code = "-".join(raw[index:index + 8] for index in range(0, 32, 8))
        plaintext.append(code)
        session.add(MfaRecoveryCode(admin_user_id=admin.id, code_hash=hash_token(code)))
    session.commit()
    return plaintext


def consume_recovery_code(session: Session, admin: AdminUser, code: str) -> bool:
    result = session.execute(
        update(MfaRecoveryCode)
        .where(
            MfaRecoveryCode.admin_user_id == admin.id,
            MfaRecoveryCode.code_hash == hash_token(code.strip().lower()),
            MfaRecoveryCode.used_at.is_(None),
        )
        .values(used_at=utcnow())
    )
    if result.rowcount != 1:
        session.rollback()
        return False
    session.commit()
    return True


def start_enrollment(session: Session, admin: AdminUser, settings: Settings) -> tuple[str, str]:
    secret = pyotp.random_base32()
    admin.totp_pending_secret_encrypted = encrypt_secret(secret, settings)
    session.commit()
    uri = pyotp.TOTP(secret).provisioning_uri(name=admin.username, issuer_name="Nyota TV")
    return secret, uri


def confirm_enrollment(
    session: Session,
    admin: AdminUser,
    code: str,
    settings: Settings,
) -> list[str]:
    if not admin.totp_pending_secret_encrypted:
        raise MfaError("No pending MFA enrollment")
    secret = decrypt_secret(admin.totp_pending_secret_encrypted, settings)
    if not pyotp.TOTP(secret).verify(code.strip(), valid_window=1):
        raise MfaError("Invalid authenticator code")
    admin.totp_secret_encrypted = admin.totp_pending_secret_encrypted
    admin.totp_pending_secret_encrypted = None
    admin.mfa_enabled = True
    admin.last_totp_step = _current_step()
    session.commit()
    return generate_recovery_codes(session, admin)


def disable_mfa(session: Session, admin: AdminUser) -> None:
    admin.mfa_enabled = False
    admin.totp_secret_encrypted = None
    admin.totp_pending_secret_encrypted = None
    admin.last_totp_step = 0
    session.execute(delete(MfaRecoveryCode).where(MfaRecoveryCode.admin_user_id == admin.id))
    session.commit()


def create_challenge(session: Session, admin: AdminUser) -> tuple[str, MfaChallenge]:
    token = new_token()
    now = utcnow()
    challenge = MfaChallenge(
        admin_user_id=admin.id,
        token_hash=hash_token(token),
        created_at=now,
        expires_at=now + timedelta(minutes=5),
    )
    session.add(challenge)
    session.commit()
    return token, challenge


def find_challenge(session: Session, token: str) -> MfaChallenge:
    challenge = session.scalar(
        select(MfaChallenge).where(MfaChallenge.token_hash == hash_token(token))
    )
    if (
        challenge is None
        or challenge.consumed_at is not None
        or challenge.expires_at <= utcnow()
        or challenge.attempts >= 5
    ):
        raise MfaError("Invalid or expired MFA challenge")
    return challenge


def record_failed_attempt(session: Session, challenge: MfaChallenge) -> None:
    challenge.attempts += 1
    session.commit()


def consume_challenge(session: Session, challenge: MfaChallenge) -> None:
    challenge.consumed_at = utcnow()
    session.commit()
