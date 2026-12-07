from fastapi import Depends, Form, HTTPException

from nyota_control.admin.page_auth import require_admin_page, require_owner_page
from nyota_control.api.deps import AdminContext
from nyota_control.security import constant_time_equal


def require_form_csrf(
    csrf_token: str = Form(...),
    context: AdminContext = Depends(require_admin_page),
) -> AdminContext:
    if not constant_time_equal(csrf_token, context.session.csrf_token):
        raise HTTPException(status_code=403, detail="Invalid CSRF token")
    return context


def require_owner_form(
    csrf_token: str = Form(...),
    context: AdminContext = Depends(require_owner_page),
) -> AdminContext:
    if not constant_time_equal(csrf_token, context.session.csrf_token):
        raise HTTPException(status_code=403, detail="Invalid CSRF token")
    return context
