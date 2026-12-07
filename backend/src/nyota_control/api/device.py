from fastapi import APIRouter, Depends, Request
from sqlalchemy.orm import Session

from nyota_control.api.deps import DeviceContext, get_current_device
from nyota_control.db.session import get_db
from nyota_control.schemas.device import (
    DeviceStatusResponse,
    HeartbeatRequest,
    HeartbeatResponse,
)
from nyota_control.schemas.enrolment import TunnelConfig
from nyota_control.services.devices import (
    build_device_config,
    policy_for_device,
    record_heartbeat,
)

router = APIRouter(prefix="/device", tags=["device"])


@router.get("/config", response_model=TunnelConfig)
def config(
    request: Request,
    context: DeviceContext = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> TunnelConfig:
    policy = policy_for_device(db, context.device)
    return build_device_config(request.app.state.settings, context.device, policy)


@router.post("/heartbeat", response_model=HeartbeatResponse)
def heartbeat(
    payload: HeartbeatRequest,
    context: DeviceContext = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> HeartbeatResponse:
    policy = record_heartbeat(db, context.device, payload)
    return HeartbeatResponse(config_version=policy.config_version, policy=policy.name)


@router.get("/status", response_model=DeviceStatusResponse)
def status(
    context: DeviceContext = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> DeviceStatusResponse:
    policy = policy_for_device(db, context.device)
    return DeviceStatusResponse(
        id=context.device.id,
        status=context.device.status,
        last_seen_at=context.device.last_seen_at,
        config_version=policy.config_version,
        policy=policy.name,
    )
