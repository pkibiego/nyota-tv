from dataclasses import dataclass

from fastapi import Depends, HTTPException, Request, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminSession, AdminUser, Device, DeviceCredential
from nyota_control.db.session import get_db
from nyota_control.security import constant_time_equal, hash_token
from nyota_control.services.auth import find_session

SESSION_COOKIE = "nyota_session"
CSRF_HEADER = "X-CSRF-Token"


@dataclass(frozen=True)
class AdminContext:
    user: AdminUser
    session: AdminSession


@dataclass(frozen=True)
class DeviceContext:
    device: Device
    credential: DeviceCredential


def get_current_admin(
    request: Request,
    db: Session = Depends(get_db),
) -> AdminContext:
    token = request.cookies.get(SESSION_COOKIE)
    if not token:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Not authenticated")

    record = find_session(db, token)
    if record is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Not authenticated")

    user = db.get(AdminUser, record.admin_user_id)
    if user is None or not user.is_active:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Not authenticated")

    if user.must_change_password and request.url.path not in {
        "/api/v1/admin/me",
        "/api/v1/admin/me/password",
        "/api/v1/admin/auth/logout",
    }:
        raise HTTPException(status_code=403, detail="Password change required")

    record.last_seen_at = utcnow()
    db.commit()
    return AdminContext(user=user, session=record)


def require_owner(context: AdminContext = Depends(get_current_admin)) -> AdminContext:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    return context


def require_csrf(
    request: Request,
    context: AdminContext = Depends(get_current_admin),
) -> AdminContext:
    provided = request.headers.get(CSRF_HEADER, "")
    if not provided or not constant_time_equal(provided, context.session.csrf_token):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Invalid CSRF token")
    return context


def get_current_device(
    request: Request,
    db: Session = Depends(get_db),
) -> DeviceContext:
    header = request.headers.get("Authorization", "")
    scheme, _, token = header.partition(" ")
    if scheme.lower() != "bearer" or not token:
        raise HTTPException(status_code=401, detail="Not authenticated")

    credential = db.scalar(
        select(DeviceCredential).where(
            DeviceCredential.credential_hash == hash_token(token)
        )
    )
    now = utcnow()
    if (
        credential is None
        or credential.revoked_at is not None
        or (credential.expires_at is not None and credential.expires_at <= now)
    ):
        raise HTTPException(status_code=401, detail="Not authenticated")

    device = db.get(Device, credential.device_id)
    if device is None or device.status == "revoked" or device.revoked_at is not None:
        raise HTTPException(status_code=401, detail="Not authenticated")

    credential.last_used_at = now
    db.commit()
    return DeviceContext(device=device, credential=credential)
