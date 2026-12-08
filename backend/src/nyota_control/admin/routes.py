import time

from fastapi import APIRouter, Depends, Form, HTTPException, Request
from fastapi.responses import RedirectResponse
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.admin.csrf import require_form_csrf, require_owner_form
from nyota_control.admin.page_auth import require_admin_page, require_owner_page
from nyota_control.admin.templates import templates
from nyota_control.api.deps import AdminContext
from nyota_control.db.base import utcnow
from nyota_control.db.models import (
    AdminUser,
    AllowlistEntry,
    AuditEvent,
    Device,
    DevicePairing,
    EnrolmentToken,
    Policy,
)
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import AdminUserUpdateRequest, PolicyUpdateRequest
from nyota_control.schemas.device import RotateKeyRequest
from nyota_control.services.admin_users import (
    AdminUserError,
    create_admin_user,
    reset_admin_mfa,
    reset_admin_password,
    update_admin_user,
)
from nyota_control.services.allowlist import (
    AdGuardApplyError,
    AllowlistError,
    apply_allowlist,
    create_allowlist_entry,
    delete_allowlist_entry,
)
from nyota_control.services.devices import (
    policy_for_device,
    rename_device,
    revoke_device,
    rotate_device_key,
)
from nyota_control.services.enrolment import PeerUnavailable, create_enrolment_token
from nyota_control.services.pairing import PairingError, approve_pairing, deny_pairing
from nyota_control.services.overview import build_overview
from nyota_control.services.policies import update_policy
from nyota_control.services.query_log import (
    QueryLogError,
    clear_query_log,
    get_query_log_settings,
    recent_queries,
    set_query_log_enabled,
)
from nyota_control.services.system_status import build_system_status

router = APIRouter(prefix="/admin", tags=["admin-pages"])


def _ctx(request: Request, context: AdminContext, **extra):
    return {
        "request": request,
        "user": context.user,
        "csrf_token": context.session.csrf_token,
        **extra,
    }


def _wants_partial(request: Request) -> bool:
    return request.headers.get("HX-Request") == "true"


def _peer_present(request: Request, device: Device) -> bool:
    try:
        return device.device_public_key in request.app.state.peer_manager.list_peers()
    except Exception:
        return False


@router.get("")
def overview(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    data = build_overview(
        db, request.app.state.peer_manager, request.app.state.adguard_client
    )
    return templates.TemplateResponse(
        request, "admin/overview.html", _ctx(request, context, overview=data)
    )


@router.get("/devices")
def devices(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    records = db.scalars(select(Device).order_by(Device.created_at.desc())).all()
    rows = [
        {
            "device": device,
            "policy": policy_for_device(db, device),
            "peer_present": _peer_present(request, device),
        }
        for device in records
    ]
    now = utcnow()
    pending = [
        pairing
        for pairing in db.scalars(
            select(DevicePairing).order_by(DevicePairing.created_at.desc())
        ).all()
        if pairing.approved_at is None
        and pairing.denied_at is None
        and pairing.expires_at > now
    ]
    template = (
        "admin/partials/device_rows.html"
        if _wants_partial(request)
        else "admin/devices.html"
    )
    return templates.TemplateResponse(
        request, template, _ctx(request, context, rows=rows, pending=pending)
    )


@router.get("/devices/{device_id}")
def device_detail(
    device_id: str,
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    return templates.TemplateResponse(
        request,
        "admin/device_detail.html",
        _ctx(
            request,
            context,
            device=device,
            policy=policy_for_device(db, device),
            peer_present=_peer_present(request, device),
        ),
    )


@router.post("/devices/{device_id}/rename")
def device_rename(
    device_id: str,
    display_name: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    rename_device(db, device, display_name.strip(), context.user.id)
    return RedirectResponse("/admin/devices/" + device_id, status_code=303)


@router.post("/devices/{device_id}/revoke")
def device_revoke(
    device_id: str,
    request: Request,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    try:
        revoke_device(db, request.app.state.peer_manager, device, context.user.id)
    except PeerUnavailable as error:
        raise HTTPException(status_code=503, detail=str(error)) from error
    return RedirectResponse("/admin/devices", status_code=303)


@router.post("/devices/{device_id}/rotate-key")
def device_rotate(
    device_id: str,
    request: Request,
    device_public_key: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    try:
        rotate_device_key(
            db,
            request.app.state.peer_manager,
            device,
            RotateKeyRequest(device_public_key=device_public_key),
            context.user.id,
        )
    except Exception as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    return RedirectResponse("/admin/devices/" + device_id, status_code=303)


@router.post("/pairings/{pairing_id}/approve")
def pairing_approve(
    pairing_id: str,
    display_name: str = Form(""),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    try:
        approve_pairing(
            db,
            pairing_id,
            context.user.id,
            display_name.strip() or None,
        )
    except PairingError as error:
        raise HTTPException(status_code=error.status_code, detail=str(error)) from error
    return RedirectResponse("/admin/devices", status_code=303)


@router.post("/pairings/{pairing_id}/deny")
def pairing_deny(
    pairing_id: str,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    try:
        deny_pairing(db, pairing_id, context.user.id)
    except PairingError as error:
        raise HTTPException(status_code=error.status_code, detail=str(error)) from error
    return RedirectResponse("/admin/devices", status_code=303)


@router.get("/tokens")
def tokens(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    records = db.scalars(
        select(EnrolmentToken).order_by(EnrolmentToken.created_at.desc())
    ).all()
    return templates.TemplateResponse(
        request,
        "admin/tokens.html",
        _ctx(request, context, tokens=records, new_token=None),
    )


@router.post("/tokens")
def create_token(
    request: Request,
    display_name: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    token, record = create_enrolment_token(db, context.user.id, display_name.strip())
    if _wants_partial(request):
        return templates.TemplateResponse(
            request,
            "admin/partials/token_result.html",
            {"request": request, "token": token, "record": record},
        )
    records = db.scalars(
        select(EnrolmentToken).order_by(EnrolmentToken.created_at.desc())
    ).all()
    return templates.TemplateResponse(
        request,
        "admin/tokens.html",
        _ctx(
            request,
            context,
            tokens=records,
            new_token={"token": token, "record": record},
        ),
    )


@router.get("/policies")
def policies(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    records = db.scalars(select(Policy).order_by(Policy.name)).all()
    return templates.TemplateResponse(
        request, "admin/policies.html", _ctx(request, context, policies=records)
    )


@router.post("/policies/{policy_id}")
async def update_policy_page(
    policy_id: str,
    request: Request,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    policy = db.get(Policy, policy_id)
    if policy is None:
        raise HTTPException(status_code=404, detail="Policy not found")
    form = await request.form()
    categories = [value for value in form.getlist("categories") if value]
    is_default = form.get("is_default") == "1"
    payload = PolicyUpdateRequest(
        enabled_categories=categories,
        is_default=is_default if is_default else None,
    )
    update_policy(db, policy, payload, context.user.id)
    return RedirectResponse("/admin/policies", status_code=303)


@router.get("/allowlist")
def allowlist_page(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    entries = db.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain)).all()
    template = (
        "admin/partials/allowlist_rows.html"
        if _wants_partial(request)
        else "admin/allowlist.html"
    )
    return templates.TemplateResponse(
        request, template, _ctx(request, context, entries=entries, error=None)
    )


@router.post("/allowlist")
def allowlist_add(
    request: Request,
    domain: str = Form(...),
    reason: str = Form(...),
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    try:
        create_allowlist_entry(db, domain, reason, context.user.id)
    except (AllowlistError, ValueError) as error:
        entries = db.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain)).all()
        return templates.TemplateResponse(
            request,
            "admin/allowlist.html",
            _ctx(request, context, entries=entries, error=str(error)),
            status_code=400,
        )
    if _wants_partial(request):
        entries = db.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain)).all()
        return templates.TemplateResponse(
            request,
            "admin/partials/allowlist_rows.html",
            _ctx(request, context, entries=entries),
        )
    return RedirectResponse("/admin/allowlist", status_code=303)


@router.post("/allowlist/{entry_id}/delete")
def allowlist_delete(
    entry_id: str,
    request: Request,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    entry = db.get(AllowlistEntry, entry_id)
    if entry is None:
        raise HTTPException(status_code=404, detail="Allowlist entry not found")
    delete_allowlist_entry(db, entry, context.user.id)
    if _wants_partial(request):
        entries = db.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain)).all()
        return templates.TemplateResponse(
            request,
            "admin/partials/allowlist_rows.html",
            _ctx(request, context, entries=entries),
        )
    return RedirectResponse("/admin/allowlist", status_code=303)


@router.post("/allowlist/apply")
def allowlist_apply(
    request: Request,
    context: AdminContext = Depends(require_form_csrf),
    db: Session = Depends(get_db),
):
    try:
        apply_allowlist(db, request.app.state.adguard_client, context.user.id)
    except AdGuardApplyError as error:
        raise HTTPException(status_code=503, detail=str(error)) from error
    return RedirectResponse("/admin/allowlist", status_code=303)


@router.get("/system")
def system_page(
    request: Request,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    data = build_system_status(
        db,
        request.app.state.settings,
        request.app.state.peer_manager,
        request.app.state.adguard_client,
    )
    template = (
        "admin/partials/system_metrics.html"
        if _wants_partial(request)
        else "admin/system.html"
    )
    return templates.TemplateResponse(request, template, _ctx(request, context, system=data))


@router.get("/audit")
def audit_page(
    request: Request,
    limit: int = 100,
    context: AdminContext = Depends(require_admin_page),
    db: Session = Depends(get_db),
):
    events = db.scalars(
        select(AuditEvent)
        .order_by(AuditEvent.created_at.desc())
        .limit(min(max(limit, 1), 200))
    ).all()
    return templates.TemplateResponse(
        request, "admin/audit.html", _ctx(request, context, events=events)
    )


@router.get("/users")
def users_page(
    request: Request,
    context: AdminContext = Depends(require_owner_page),
    db: Session = Depends(get_db),
):
    users = db.scalars(select(AdminUser).order_by(AdminUser.username)).all()
    return templates.TemplateResponse(
        request,
        "admin/users.html",
        _ctx(request, context, users=users, temporary_password=None),
    )


@router.post("/users")
def users_create(
    request: Request,
    username: str = Form(...),
    role: str = Form(...),
    context: AdminContext = Depends(require_owner_form),
    db: Session = Depends(get_db),
):
    try:
        _, temporary_password = create_admin_user(db, username, role, context.user.id)
    except AdminUserError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    users = db.scalars(select(AdminUser).order_by(AdminUser.username)).all()
    return templates.TemplateResponse(
        request,
        "admin/users.html",
        _ctx(request, context, users=users, temporary_password=temporary_password),
    )


@router.post("/users/{user_id}/update")
def users_update(
    user_id: str,
    role: str = Form(...),
    is_active: str = Form("0"),
    context: AdminContext = Depends(require_owner_form),
    db: Session = Depends(get_db),
):
    user = db.get(AdminUser, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    try:
        update_admin_user(
            db,
            user,
            AdminUserUpdateRequest(role=role, is_active=is_active == "1"),
            context.user.id,
        )
    except AdminUserError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    return RedirectResponse("/admin/users", status_code=303)


@router.post("/users/{user_id}/reset-password")
def users_reset_password(
    user_id: str,
    request: Request,
    context: AdminContext = Depends(require_owner_form),
    db: Session = Depends(get_db),
):
    user = db.get(AdminUser, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    password = reset_admin_password(db, user, context.user.id)
    users = db.scalars(select(AdminUser).order_by(AdminUser.username)).all()
    return templates.TemplateResponse(
        request,
        "admin/users.html",
        _ctx(request, context, users=users, temporary_password=password),
    )


@router.post("/users/{user_id}/reset-mfa")
def users_reset_owner_mfa(
    user_id: str,
    context: AdminContext = Depends(require_owner_form),
    db: Session = Depends(get_db),
):
    user = db.get(AdminUser, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    reset_admin_mfa(db, user, context.user.id)
    return RedirectResponse("/admin/users", status_code=303)


@router.get("/query-log")
def query_log_page(
    request: Request,
    context: AdminContext = Depends(require_owner_page),
    db: Session = Depends(get_db),
):
    settings_row = get_query_log_settings(db)
    queries = []
    error = None
    if settings_row.enabled:
        try:
            queries = recent_queries(
                db, request.app.state.adguard_client, int(time.time()) - 86400
            )
        except QueryLogError as exc:
            error = str(exc)
    return templates.TemplateResponse(
        request,
        "admin/query_log.html",
        _ctx(request, context, settings=settings_row, queries=queries, error=error),
    )


@router.post("/query-log/settings")
def query_log_settings(
    enabled: str = Form("0"),
    context: AdminContext = Depends(require_owner_form),
    db: Session = Depends(get_db),
):
    set_query_log_enabled(db, enabled == "1", context.user.id)
    return RedirectResponse("/admin/query-log", status_code=303)


@router.post("/query-log/clear")
def query_log_clear(
    request: Request,
    context: AdminContext = Depends(require_owner_form),
    db: Session = Depends(get_db),
):
    try:
        clear_query_log(db, request.app.state.adguard_client, context.user.id)
    except QueryLogError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
    return RedirectResponse("/admin/query-log", status_code=303)
