import secrets

from sqlalchemy import func, select, update
from sqlalchemy.orm import Session

from nyota_control.db.base import new_id, utcnow
from nyota_control.db.models import AdminSession, AdminUser
from nyota_control.schemas.admin import AdminUserUpdateRequest
from nyota_control.security import hash_password, verify_password
from nyota_control.services.audit import record_audit
from nyota_control.services.mfa import disable_mfa


class AdminUserError(Exception):
    pass


def _active_owners(session: Session) -> int:
    return session.scalar(
        select(func.count())
        .select_from(AdminUser)
        .where(AdminUser.role == "owner", AdminUser.is_active.is_(True))
    ) or 0


def _revoke_sessions(session: Session, user_id: str, except_id: str | None = None) -> None:
    statement = update(AdminSession).where(
        AdminSession.admin_user_id == user_id,
        AdminSession.revoked_at.is_(None),
    )
    if except_id is not None:
        statement = statement.where(AdminSession.id != except_id)
    session.execute(statement.values(revoked_at=utcnow()))


def create_admin_user(
    session: Session,
    username: str,
    role: str,
    actor_id: str,
) -> tuple[AdminUser, str]:
    username = username.strip()
    if session.scalar(select(AdminUser).where(AdminUser.username == username)):
        raise AdminUserError("Username already exists")
    temporary_password = secrets.token_urlsafe(12)
    user = AdminUser(
        id=new_id(),
        username=username,
        password_hash=hash_password(temporary_password),
        role=role,
        must_change_password=True,
    )
    session.add(user)
    record_audit(
        session,
        "admin_user.create",
        "admin_user",
        actor_admin_id=actor_id,
        target_id=user.id,
        metadata={"username": username, "role": role},
    )
    session.commit()
    return user, temporary_password


def update_admin_user(
    session: Session,
    user: AdminUser,
    payload: AdminUserUpdateRequest,
    actor_id: str,
) -> AdminUser:
    if payload.is_active is False and user.id == actor_id:
        raise AdminUserError("You cannot deactivate your own account")

    target_role = payload.role or user.role
    target_active = user.is_active if payload.is_active is None else payload.is_active
    if user.role == "owner" and (target_role != "owner" or not target_active):
        if _active_owners(session) <= 1:
            raise AdminUserError("The last active owner cannot be removed")

    if payload.username is not None:
        username = payload.username.strip()
        duplicate = session.scalar(
            select(AdminUser).where(AdminUser.username == username, AdminUser.id != user.id)
        )
        if duplicate is not None:
            raise AdminUserError("Username already exists")
        user.username = username
    if payload.role is not None:
        user.role = payload.role
    if payload.is_active is not None:
        user.is_active = payload.is_active
        if not payload.is_active:
            _revoke_sessions(session, user.id)
    record_audit(
        session,
        "admin_user.update",
        "admin_user",
        actor_admin_id=actor_id,
        target_id=user.id,
    )
    session.commit()
    return user


def reset_admin_password(session: Session, user: AdminUser, actor_id: str) -> str:
    temporary_password = secrets.token_urlsafe(12)
    user.password_hash = hash_password(temporary_password)
    user.must_change_password = True
    _revoke_sessions(session, user.id)
    record_audit(
        session,
        "admin_user.reset_password",
        "admin_user",
        actor_admin_id=actor_id,
        target_id=user.id,
    )
    session.commit()
    return temporary_password


def reset_admin_mfa(session: Session, user: AdminUser, actor_id: str) -> None:
    disable_mfa(session, user)
    record_audit(
        session,
        "admin_user.reset_mfa",
        "admin_user",
        actor_admin_id=actor_id,
        target_id=user.id,
    )
    session.commit()


def change_own_password(
    session: Session,
    user: AdminUser,
    current_password: str,
    new_password: str,
    current_session_id: str,
) -> None:
    if not verify_password(current_password, user.password_hash):
        raise AdminUserError("Current password is incorrect")
    user.password_hash = hash_password(new_password)
    user.must_change_password = False
    _revoke_sessions(session, user.id, except_id=current_session_id)
    record_audit(
        session,
        "admin_user.change_password",
        "admin_user",
        actor_admin_id=user.id,
        target_id=user.id,
    )
    session.commit()
