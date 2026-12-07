from fastapi import APIRouter, Depends, Form, HTTPException, Request
from fastapi.responses import RedirectResponse
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.admin.csrf import require_form_csrf
from nyota_control.admin.page_auth import require_admin_page
from nyota_control.admin.templates import templates
from nyota_control.api.deps import AdminContext
from nyota_control.db.models import Device, EnrolmentToken, Policy
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import PolicyUpdateRequest
from nyota_control.schemas.device import RotateKeyRequest
from nyota_control.services.devices import (
    policy_for_device,
    rename_device,
    revoke_device,
    rotate_device_key,
)
from nyota_control.services.enrolment import PeerUnavailable, create_enrolment_token
from nyota_control.services.overview import build_overview
from nyota_control.services.policies import update_policy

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
    template = (
        "admin/partials/device_rows.html"
        if _wants_partial(request)
        else "admin/devices.html"
    )
    return templates.TemplateResponse(request, template, _ctx(request, context, rows=rows))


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
