from fastapi import APIRouter, Depends, Form, HTTPException, Request, status
from fastapi.responses import RedirectResponse
from sqlalchemy.orm import Session

from nyota_control.admin.csrf import require_form_csrf
from nyota_control.admin.page_auth import require_admin_page
from nyota_control.admin.templates import templates
from nyota_control.api.deps import SESSION_COOKIE, AdminContext
from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminUser
from nyota_control.db.session import get_db
from nyota_control.security import rate_key, verify_password
from nyota_control.services.admin_users import AdminUserError, change_own_password
from nyota_control.services.audit import record_audit
from nyota_control.services.auth import authenticate, create_session, find_session
from nyota_control.services.mfa import (
    MfaError,
    confirm_enrollment,
    consume_challenge,
    consume_recovery_code,
    create_challenge,
    disable_mfa,
    find_challenge,
    generate_recovery_codes,
    record_failed_attempt,
    start_enrollment,
    verify_totp,
)
from nyota_control.services.rate_limit import (
    RateLimitExceeded,
    check_rate_limit,
    parse_rate,
)

router = APIRouter(prefix="/admin", tags=["admin-ui"])


def _context(request: Request, user, session, **extra):
    return {"request": request, "user": user, "csrf_token": session.csrf_token, **extra}


def _safe_next(value: str | None) -> str:
    if value and value.startswith("/admin") and not value.startswith("//"):
        return value
    return "/admin"


def _set_cookie(response, token: str, settings) -> None:
    response.set_cookie(
        key=SESSION_COOKIE,
        value=token,
        httponly=True,
        secure=settings.cookie_secure,
        samesite="strict",
        max_age=settings.session_ttl_minutes * 60,
        path="/",
    )


@router.get("/login")
def login_page(request: Request, next: str = "/admin"):
    token = request.cookies.get(SESSION_COOKIE)
    if token:
        db = request.app.state.session_factory()
        try:
            if find_session(db, token) is not None:
                return RedirectResponse("/admin", status_code=303)
        finally:
            db.close()
    return templates.TemplateResponse(
        request,
        "admin/login.html",
        {"request": request, "next": _safe_next(next), "error": None},
    )


@router.post("/login")
def login_submit(
    request: Request,
    username: str = Form(...),
    password: str = Form(...),
    next: str = Form("/admin"),
    db: Session = Depends(get_db),
):
    settings = request.app.state.settings
    ip = request.client.host if request.client else "unknown"
    try:
        check_rate_limit(
            db,
            "admin_login",
            rate_key(ip, username.strip().lower()),
            parse_rate(settings.rate_limit_login),
        )
    except RateLimitExceeded:
        return templates.TemplateResponse(
            request,
            "admin/login.html",
            {"request": request, "next": _safe_next(next), "error": "Too many attempts. Try again later."},
            status_code=429,
        )

    user = authenticate(db, username, password)
    if user is None:
        record_audit(db, "admin.login_failed", "admin", metadata={"username": username})
        db.commit()
        return templates.TemplateResponse(
            request,
            "admin/login.html",
            {"request": request, "next": _safe_next(next), "error": "Invalid credentials"},
            status_code=401,
        )

    if user.mfa_enabled:
        challenge_token, _ = create_challenge(db, user)
        record_audit(db, "admin.mfa_challenge", "admin", actor_admin_id=user.id, target_id=user.id)
        db.commit()
        return templates.TemplateResponse(
            request,
            "admin/login_mfa.html",
            {
                "request": request,
                "challenge_token": challenge_token,
                "next": _safe_next(next),
                "error": None,
            },
        )

    token, record = create_session(db, user, settings.session_ttl_minutes)
    record_audit(db, "admin.login", "admin", actor_admin_id=user.id, target_id=user.id)
    db.commit()
    response = RedirectResponse(_safe_next(next), status_code=303)
    _set_cookie(response, token, settings)
    return response


@router.post("/login/mfa")
def login_mfa(
    request: Request,
    challenge_token: str = Form(...),
    code: str = Form(...),
    next: str = Form("/admin"),
    db: Session = Depends(get_db),
):
    settings = request.app.state.settings
    ip = request.client.host if request.client else "unknown"
    try:
        check_rate_limit(
            db,
            "admin_mfa",
            rate_key(ip),
            parse_rate(settings.rate_limit_login),
        )
    except RateLimitExceeded:
        return templates.TemplateResponse(
            request,
            "admin/login_mfa.html",
            {
                "request": request,
                "challenge_token": challenge_token,
                "next": _safe_next(next),
                "error": "Too many attempts. Try again later.",
            },
            status_code=429,
        )
    try:
        challenge = find_challenge(db, challenge_token)
    except MfaError:
        return templates.TemplateResponse(
            request,
            "admin/login_mfa.html",
            {
                "request": request,
                "challenge_token": challenge_token,
                "next": _safe_next(next),
                "error": "Challenge expired. Sign in again.",
            },
            status_code=401,
        )

    user = db.get(AdminUser, challenge.admin_user_id)
    valid = bool(user) and (
        verify_totp(db, user, code, settings) or consume_recovery_code(db, user, code)
    )
    if not valid:
        record_failed_attempt(db, challenge)
        return templates.TemplateResponse(
            request,
            "admin/login_mfa.html",
            {
                "request": request,
                "challenge_token": challenge_token,
                "next": _safe_next(next),
                "error": "Invalid code",
            },
            status_code=401,
        )

    consume_challenge(db, challenge)
    token, record = create_session(db, user, settings.session_ttl_minutes)
    record_audit(db, "admin.login_mfa", "admin", actor_admin_id=user.id, target_id=user.id)
    db.commit()
    response = RedirectResponse(_safe_next(next), status_code=303)
    _set_cookie(response, token, settings)
    return response


@router.post("/logout")
def logout(
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    context.session.revoked_at = utcnow()
    record_audit(db, "admin.logout", "admin", actor_admin_id=context.user.id, target_id=context.user.id)
    db.commit()
    response = RedirectResponse("/admin/login", status_code=303)
    response.delete_cookie(SESSION_COOKIE, path="/")
    return response


@router.get("/password")
def password_page(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
):
    return templates.TemplateResponse(
        request,
        "admin/password_change.html",
        _context(request, context.user, context.session, error=None),
    )


@router.post("/password")
def password_submit(
    request: Request,
    current_password: str = Form(...),
    new_password: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    try:
        change_own_password(db, context.user, current_password, new_password, context.session.id)
    except AdminUserError as error:
        return templates.TemplateResponse(
            request,
            "admin/password_change.html",
            _context(request, context.user, context.session, error=str(error)),
            status_code=400,
        )
    return RedirectResponse("/admin", status_code=303)


@router.get("/security")
def security_page(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
):
    return templates.TemplateResponse(
        request,
        "admin/security.html",
        _context(request, context.user, context.session, enrollment=None, recovery_codes=None, error=None),
    )


@router.post("/security/enroll")
def security_enroll(
    request: Request,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    settings = request.app.state.settings
    if context.user.mfa_enabled:
        return templates.TemplateResponse(
            request,
            "admin/security.html",
            _context(request, context.user, context.session, enrollment=None, recovery_codes=None, error="MFA is already enabled. Disable it before enrolling again."),
            status_code=400,
        )
    import segno

    secret, uri = start_enrollment(db, context.user, settings)
    qr_svg = segno.make(uri).svg_inline()
    return templates.TemplateResponse(
        request,
        "admin/security.html",
        _context(
            request,
            context.user,
            context.session,
            enrollment={"secret": secret, "uri": uri, "qr_svg": qr_svg},
            recovery_codes=None,
            error=None,
        ),
    )


@router.post("/security/confirm")
def security_confirm(
    request: Request,
    code: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    settings = request.app.state.settings
    try:
        codes = confirm_enrollment(db, context.user, code, settings)
    except MfaError as error:
        return templates.TemplateResponse(
            request,
            "admin/security.html",
            _context(request, context.user, context.session, enrollment=None, recovery_codes=None, error=str(error)),
            status_code=400,
        )
    record_audit(db, "admin.mfa_enable", "admin", actor_admin_id=context.user.id, target_id=context.user.id)
    db.commit()
    return templates.TemplateResponse(
        request,
        "admin/security.html",
        _context(request, context.user, context.session, enrollment=None, recovery_codes=codes, error=None),
    )


@router.post("/security/disable")
def security_disable(
    request: Request,
    current_password: str = Form(...),
    code: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    settings = request.app.state.settings
    if not verify_password(current_password, context.user.password_hash) or not (
        verify_totp(db, context.user, code, settings)
        or consume_recovery_code(db, context.user, code)
    ):
        return templates.TemplateResponse(
            request,
            "admin/security.html",
            _context(request, context.user, context.session, enrollment=None, recovery_codes=None, error="Password or code is incorrect"),
            status_code=400,
        )
    disable_mfa(db, context.user)
    record_audit(db, "admin.mfa_disable", "admin", actor_admin_id=context.user.id, target_id=context.user.id)
    db.commit()
    return RedirectResponse("/admin/security", status_code=303)


@router.post("/security/recovery-codes")
def security_recovery_codes(
    request: Request,
    current_password: str = Form(...),
    code: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    settings = request.app.state.settings
    if not verify_password(current_password, context.user.password_hash) or not (
        verify_totp(db, context.user, code, settings)
        or consume_recovery_code(db, context.user, code)
    ):
        return templates.TemplateResponse(
            request,
            "admin/security.html",
            _context(request, context.user, context.session, enrollment=None, recovery_codes=None, error="Password or code is incorrect"),
            status_code=400,
        )
    codes = generate_recovery_codes(db, context.user)
    record_audit(db, "admin.mfa_recovery_codes", "admin", actor_admin_id=context.user.id, target_id=context.user.id)
    db.commit()
    return templates.TemplateResponse(
        request,
        "admin/security.html",
        _context(request, context.user, context.session, enrollment=None, recovery_codes=codes, error=None),
    )
