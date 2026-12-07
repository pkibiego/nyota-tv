from fastapi import APIRouter, Depends, HTTPException, Request, status
from sqlalchemy.orm import Session

from nyota_control.db.session import get_db
from nyota_control.schemas.enrolment import RedeemRequest, RedeemResponse, TunnelConfig
from nyota_control.security import rate_key
from nyota_control.services.enrolment import (
    AddressPoolExhausted,
    DuplicateKeyError,
    EnrolmentError,
    PeerUnavailable,
    redeem_enrolment,
)
from nyota_control.services.rate_limit import (
    RateLimitExceeded,
    check_rate_limit,
    parse_rate,
)

router = APIRouter(prefix="/enrolment", tags=["enrolment"])


@router.post("/redeem", response_model=RedeemResponse, status_code=status.HTTP_201_CREATED)
def redeem(
    payload: RedeemRequest,
    request: Request,
    db: Session = Depends(get_db),
) -> RedeemResponse:
    settings = request.app.state.settings
    ip = request.client.host if request.client else "unknown"
    try:
        check_rate_limit(
            db,
            "enrolment_redeem",
            rate_key(ip),
            parse_rate(settings.rate_limit_enrol),
        )
    except RateLimitExceeded as error:
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="Too many enrolment attempts",
            headers={"Retry-After": str(error.retry_after)},
        ) from error

    try:
        device, credential_token, policy = redeem_enrolment(
            db,
            settings,
            request.app.state.peer_manager,
            payload,
        )
    except EnrolmentError as error:
        db.rollback()
        raise HTTPException(status_code=400, detail="Invalid or expired token") from error
    except DuplicateKeyError as error:
        db.rollback()
        raise HTTPException(status_code=409, detail="Device key already registered") from error
    except AddressPoolExhausted as error:
        db.rollback()
        raise HTTPException(status_code=503, detail="No tunnel addresses available") from error
    except PeerUnavailable as error:
        db.rollback()
        raise HTTPException(status_code=503, detail="Peer provisioning unavailable") from error

    return RedeemResponse(
        device_id=device.id,
        api_token=credential_token,
        config=TunnelConfig(
            server_public_key=settings.wg_server_public_key,
            endpoint=settings.wg_endpoint,
            address=f"{device.tunnel_address}/32",
            dns=settings.dns_address,
            allowed_ips=f"{settings.server_tunnel_ip}/32",
            persistent_keepalive=25,
            config_version=policy.config_version,
            policy=policy.name,
        ),
    )
