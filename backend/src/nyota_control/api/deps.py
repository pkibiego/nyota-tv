from dataclasses import dataclass

from fastapi import Depends, HTTPException, Request, status
from sqlalchemy.orm import Session

from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminSession, AdminUser
from nyota_control.db.session import get_db
from nyota_control.security import constant_time_equal
from nyota_control.services.auth import find_session

SESSION_COOKIE = "nyota_session"
CSRF_HEADER = "X-CSRF-Token"


@dataclass(frozen=True)
class AdminContext:
    user: AdminUser
    session: AdminSession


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

    record.last_seen_at = utcnow()
    db.commit()
    return AdminContext(user=user, session=record)


def require_csrf(
    request: Request,
    context: AdminContext = Depends(get_current_admin),
) -> AdminContext:
    provided = request.headers.get(CSRF_HEADER, "")
    if not provided or not constant_time_equal(provided, context.session.csrf_token):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Invalid CSRF token")
    return context
