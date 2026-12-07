from fastapi import APIRouter, Depends, HTTPException, Request

from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin, require_csrf
from nyota_control.db.models import Device
from nyota_control.db.session import get_db
from nyota_control.schemas.device import (
    AdminDeviceDetail,
    AdminDeviceSummary,
    DeviceRenameRequest,
    RotateKeyRequest,
)
from nyota_control.services.devices import (
    policy_for_device,
    rename_device,
    revoke_device,
    rotate_device_key,
)
from nyota_control.services.enrolment import DuplicateKeyError, PeerUnavailable

router = APIRouter(prefix="/admin/devices", tags=["admin-devices"])


def _summary(device: Device, policy) -> AdminDeviceSummary:
    return AdminDeviceSummary(
        id=device.id,
        display_name=device.display_name,
        status=device.status,
        tunnel_address=device.tunnel_address,
        app_version=device.app_version,
        android_version=device.android_version,
        last_seen_at=device.last_seen_at,
        policy=policy.name,
    )


@router.get("", response_model=list[AdminDeviceSummary])
def list_devices(
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> list[AdminDeviceSummary]:
    devices = db.scalars(select(Device).order_by(Device.created_at.desc())).all()
    return [_summary(device, policy_for_device(db, device)) for device in devices]


@router.get("/{device_id}", response_model=AdminDeviceDetail)
def get_device(
    device_id: str,
    request: Request,
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> AdminDeviceDetail:
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    policy = policy_for_device(db, device)
    try:
        peer_present = device.device_public_key in request.app.state.peer_manager.list_peers()
    except Exception:
        peer_present = False
    return AdminDeviceDetail(
        **_summary(device, policy).model_dump(),
        device_public_key=device.device_public_key,
        config_version=policy.config_version,
        revoked_at=device.revoked_at,
        peer_present=peer_present,
    )


@router.patch("/{device_id}", response_model=AdminDeviceSummary)
def rename(
    device_id: str,
    payload: DeviceRenameRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> AdminDeviceSummary:
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    rename_device(db, device, payload.display_name, context.user.id)
    return _summary(device, policy_for_device(db, device))


@router.post("/{device_id}/revoke", response_model=AdminDeviceSummary)
def revoke(
    device_id: str,
    request: Request,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> AdminDeviceSummary:
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    try:
        revoke_device(db, request.app.state.peer_manager, device, context.user.id)
    except PeerUnavailable as error:
        raise HTTPException(status_code=503, detail="Peer removal unavailable") from error
    return _summary(device, policy_for_device(db, device))


@router.post("/{device_id}/rotate-key", response_model=AdminDeviceSummary)
def rotate_key(
    device_id: str,
    payload: RotateKeyRequest,
    request: Request,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> AdminDeviceSummary:
    device = db.get(Device, device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="Device not found")
    try:
        rotate_device_key(
            db,
            request.app.state.peer_manager,
            device,
            payload,
            context.user.id,
        )
    except DuplicateKeyError as error:
        raise HTTPException(status_code=409, detail="Device key already registered") from error
    except PeerUnavailable as error:
        raise HTTPException(status_code=503, detail="Peer update unavailable") from error
    return _summary(device, policy_for_device(db, device))
