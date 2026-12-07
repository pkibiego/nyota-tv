from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, require_csrf, require_owner
from nyota_control.db.models import AdminUser
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import (
    AdminUserCreateRequest,
    AdminUserResponse,
    AdminUserUpdateRequest,
    TemporaryPasswordResponse,
)
from nyota_control.services.admin_users import (
    AdminUserError,
    create_admin_user,
    reset_admin_mfa,
    reset_admin_password,
    update_admin_user,
)

router = APIRouter(prefix="/admin/users", tags=["admin-users"])


def _response(user: AdminUser) -> AdminUserResponse:
    return AdminUserResponse(
        id=user.id,
        username=user.username,
        role=user.role,
        is_active=user.is_active,
        mfa_enabled=user.mfa_enabled,
        must_change_password=user.must_change_password,
        created_at=user.created_at,
        last_login_at=user.last_login_at,
    )


def _require_owner(context: AdminContext) -> None:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")


@router.get("", response_model=list[AdminUserResponse])
def list_users(
    context: AdminContext = Depends(require_owner),
    db: Session = Depends(get_db),
) -> list[AdminUserResponse]:
    return [_response(user) for user in db.scalars(select(AdminUser).order_by(AdminUser.username))]


@router.post("", response_model=TemporaryPasswordResponse, status_code=status.HTTP_201_CREATED)
def create_user(
    payload: AdminUserCreateRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> TemporaryPasswordResponse:
    _require_owner(context)
    try:
        user, password = create_admin_user(db, payload.username, payload.role, context.user.id)
    except AdminUserError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    return TemporaryPasswordResponse(user=_response(user), temporary_password=password)


@router.patch("/{user_id}", response_model=AdminUserResponse)
def update_user(
    user_id: str,
    payload: AdminUserUpdateRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> AdminUserResponse:
    _require_owner(context)
    user = db.get(AdminUser, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    try:
        update_admin_user(db, user, payload, context.user.id)
    except AdminUserError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    return _response(user)


@router.post("/{user_id}/reset-password", response_model=TemporaryPasswordResponse)
def reset_password(
    user_id: str,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> TemporaryPasswordResponse:
    _require_owner(context)
    user = db.get(AdminUser, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    password = reset_admin_password(db, user, context.user.id)
    return TemporaryPasswordResponse(user=_response(user), temporary_password=password)


@router.post("/{user_id}/reset-mfa", status_code=status.HTTP_204_NO_CONTENT)
def reset_mfa(
    user_id: str,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> None:
    _require_owner(context)
    user = db.get(AdminUser, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    reset_admin_mfa(db, user, context.user.id)
