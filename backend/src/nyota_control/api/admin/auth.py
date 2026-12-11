import hashlib

from fastapi import APIRouter, Depends, HTTPException, Request, Response, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import (
    SESSION_COOKIE,
    AdminContext,
    get_current_admin,
    require_csrf,
)
from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminUser
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import ChangePasswordRequest
from nyota_control.schemas.auth import (
    LoginRequest,
    LoginResponse,
    MfaVerifyRequest,
    UserResponse,
)
from nyota_control.security import rate_key
from nyota_control.services.admin_users import AdminUserError, change_own_password
from nyota_control.services.audit import record_audit
from nyota_control.services.auth import authenticate, create_session
from nyota_control.services.mfa import (
    MfaError,
    consume_challenge,
    consume_recovery_code,
    create_challenge,
    find_challenge,
    record_failed_attempt,
    verify_totp,
)
from nyota_control.services.rate_limit import (
    RateLimitExceeded,
    check_rate_limit,
    parse_rate,
)

router = APIRouter(prefix="/admin", tags=["admin-auth"])


@router.post("/auth/login", response_model=LoginResponse)
def login(
    payload: LoginRequest,
    request: Request,
    response: Response,
    db: Session = Depends(get_db),
) -> LoginResponse:
    settings = request.app.state.settings
    key = rate_key(
        request.client.host if request.client else "unknown",
        payload.username.strip().lower(),
    )
    ip = request.client.host if request.client else "unknown"
    try:
        check_rate_limit(db, "admin_login", key, parse_rate(settings.rate_limit_login))
        # Second bucket keyed by IP only: the (ip, username) limit alone lets one password
        # be sprayed across many usernames. This ceiling is deliberately higher so normal
        # retries by a legitimate admin are not punished.
        check_rate_limit(
            db,
            "admin_login_ip",
            rate_key(ip),
            parse_rate(settings.rate_limit_login_ip),
        )
    except RateLimitExceeded as error:
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="Too many login attempts",
            headers={"Retry-After": str(error.retry_after)},
        ) from error

    user = authenticate(db, payload.username, payload.password)
    if user is None:
        typed = payload.username.strip()
        known = db.scalar(
            select(AdminUser.id).where(AdminUser.username == typed)
        ) is not None
        record_audit(
            db,
            "admin.login_failed",
            "admin",
            metadata={
                # Never store the typed name: a mistyped password in the username field
                # would otherwise be persisted in the audit log.
                "username_match": known,
                "username_hash": hashlib.sha256(typed.lower().encode("utf-8")).hexdigest()[:12],
            },
        )
        db.commit()
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid credentials",
        )

    if user.mfa_enabled:
        challenge_token, _ = create_challenge(db, user)
        record_audit(
            db,
            "admin.mfa_challenge",
            "admin",
            actor_admin_id=user.id,
            target_id=user.id,
        )
        db.commit()
        return LoginResponse(mfa_required=True, challenge_token=challenge_token)

    token, record = create_session(db, user, settings.session_ttl_minutes)
    record_audit(
        db,
        "admin.login",
        "admin",
        actor_admin_id=user.id,
        target_id=user.id,
    )
    db.commit()
    response.set_cookie(
        key=SESSION_COOKIE,
        value=token,
        httponly=True,
        secure=settings.cookie_secure,
        samesite="strict",
        max_age=settings.session_ttl_minutes * 60,
        path="/",
    )
    return LoginResponse(
        csrf_token=record.csrf_token,
        user=UserResponse(
            id=user.id,
            username=user.username,
            role=user.role,
            must_change_password=user.must_change_password,
        ),
    )


@router.post("/auth/mfa/verify", response_model=LoginResponse)
def verify_mfa(
    payload: MfaVerifyRequest,
    request: Request,
    response: Response,
    db: Session = Depends(get_db),
) -> LoginResponse:
    settings = request.app.state.settings
    ip = request.client.host if request.client else "unknown"
    try:
        check_rate_limit(db, "admin_mfa", rate_key(ip), parse_rate(settings.rate_limit_login))
    except RateLimitExceeded as error:
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="Too many attempts",
            headers={"Retry-After": str(error.retry_after)},
        ) from error

    try:
        challenge = find_challenge(db, payload.challenge_token)
    except MfaError as error:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or expired MFA challenge",
        ) from error

    user = db.get(AdminUser, challenge.admin_user_id)
    if user is None or not user.is_active:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid credentials")

    valid = verify_totp(db, user, payload.code, settings) or consume_recovery_code(
        db, user, payload.code
    )
    if not valid:
        record_failed_attempt(db, challenge)
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid authentication code")

    consume_challenge(db, challenge)
    token, record = create_session(db, user, settings.session_ttl_minutes)
    record_audit(
        db,
        "admin.login_mfa",
        "admin",
        actor_admin_id=user.id,
        target_id=user.id,
    )
    db.commit()
    response.set_cookie(
        key=SESSION_COOKIE,
        value=token,
        httponly=True,
        secure=settings.cookie_secure,
        samesite="strict",
        max_age=settings.session_ttl_minutes * 60,
        path="/",
    )
    return LoginResponse(
        csrf_token=record.csrf_token,
        user=UserResponse(
            id=user.id,
            username=user.username,
            role=user.role,
            must_change_password=user.must_change_password,
        ),
    )


@router.get("/me", response_model=LoginResponse)
def me(context: AdminContext = Depends(get_current_admin)) -> LoginResponse:
    return LoginResponse(
        csrf_token=context.session.csrf_token,
        user=UserResponse(
            id=context.user.id,
            username=context.user.username,
            role=context.user.role,
            must_change_password=context.user.must_change_password,
        ),
    )


@router.post("/me/password", status_code=status.HTTP_204_NO_CONTENT)
def change_password(
    payload: ChangePasswordRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> Response:
    try:
        change_own_password(
            db,
            context.user,
            payload.current_password,
            payload.new_password,
            context.session.id,
        )
    except AdminUserError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post("/auth/logout", status_code=status.HTTP_204_NO_CONTENT)
def logout(
    response: Response,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> Response:
    context.session.revoked_at = utcnow()
    record_audit(
        db,
        "admin.logout",
        "admin",
        actor_admin_id=context.user.id,
        target_id=context.user.id,
    )
    db.commit()
    response.status_code = status.HTTP_204_NO_CONTENT
    response.delete_cookie(SESSION_COOKIE, path="/")
    return response
