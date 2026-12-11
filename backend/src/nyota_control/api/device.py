from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi import status as http_status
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
from nyota_control.services.rate_limit import (
    RateLimitExceeded,
    check_rate_limit,
    parse_rate,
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
    request: Request,
    context: DeviceContext = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> HeartbeatResponse:
    settings = request.app.state.settings
    try:
        # Keyed per device: one misbehaving TV must not throttle the others. The default
        # 120/m budget is twice the client's 60 s interval.
        check_rate_limit(
            db,
            "device_heartbeat",
            context.device.id,
            parse_rate(settings.rate_limit_heartbeat),
        )
    except RateLimitExceeded as error:
        raise HTTPException(
            status_code=http_status.HTTP_429_TOO_MANY_REQUESTS,
            detail="Too many heartbeats",
            headers={"Retry-After": str(error.retry_after)},
        ) from error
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
