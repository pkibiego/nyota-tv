from urllib.parse import quote

from fastapi import Depends, HTTPException, Request
from sqlalchemy.orm import Session

from nyota_control.api.deps import SESSION_COOKIE, AdminContext
from nyota_control.db.models import AdminUser
from nyota_control.db.session import get_db
from nyota_control.services.auth import find_session

_PASSWORD_PATH = "/admin/password"


def require_admin_page(
    request: Request,
    db: Session = Depends(get_db),
) -> AdminContext:
    token = request.cookies.get(SESSION_COOKIE)
    record = find_session(db, token) if token else None
    if record is None:
        raise HTTPException(
            status_code=303,
            headers={"Location": f"/admin/login?next={quote(request.url.path)}"},
        )
    user = db.get(AdminUser, record.admin_user_id)
    if user is None or not user.is_active:
        raise HTTPException(status_code=303, headers={"Location": "/admin/login"})
    if user.must_change_password and request.url.path != _PASSWORD_PATH:
        raise HTTPException(status_code=303, headers={"Location": _PASSWORD_PATH})
    return AdminContext(user=user, session=record)


def require_owner_page(context: AdminContext = Depends(require_admin_page)) -> AdminContext:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    return context
