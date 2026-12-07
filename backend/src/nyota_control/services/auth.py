from datetime import timedelta

from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminSession, AdminUser
from nyota_control.security import (
    DUMMY_HASH,
    constant_time_equal,
    hash_token,
    new_token,
    verify_password,
)


def authenticate(session: Session, username: str, password: str) -> AdminUser | None:
    user = session.scalar(
        select(AdminUser).where(AdminUser.username == username.strip())
    )
    if user is None:
        verify_password(password, DUMMY_HASH)
        return None
    if not verify_password(password, user.password_hash):
        return None
    if not user.is_active:
        return None
    return user


def create_session(
    session: Session,
    user: AdminUser,
    ttl_minutes: int,
) -> tuple[str, AdminSession]:
    token = new_token()
    now = utcnow()
    record = AdminSession(
        admin_user_id=user.id,
        token_hash=hash_token(token),
        csrf_token=new_token(),
        created_at=now,
        expires_at=now + timedelta(minutes=ttl_minutes),
        last_seen_at=now,
    )
    user.last_login_at = now
    session.add(record)
    session.commit()
    return token, record


def find_session(session: Session, token: str) -> AdminSession | None:
    record = session.scalar(
        select(AdminSession).where(AdminSession.token_hash == hash_token(token))
    )
    if record is None or record.revoked_at is not None:
        return None
    if record.expires_at <= utcnow():
        return None
    return record


def csrf_matches(record: AdminSession, provided: str) -> bool:
    return bool(provided) and constant_time_equal(record.csrf_token, provided)
