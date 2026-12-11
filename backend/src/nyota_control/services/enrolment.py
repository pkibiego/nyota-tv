from datetime import timedelta
from typing import cast
from ipaddress import IPv4Network

from sqlalchemy import select, update
from sqlalchemy.engine import CursorResult
from sqlalchemy.orm import Session

from nyota_control.db.base import new_id, utcnow
from nyota_control.db.models import (
    Device,
    DeviceCredential,
    EnrolmentToken,
    Policy,
)
from nyota_control.peers.base import PeerManager, PeerManagerError
from nyota_control.schemas.enrolment import RedeemRequest
from nyota_control.security import (
    hash_token,
    new_token,
    validate_wireguard_key,
)
from nyota_control.services.audit import record_audit


class EnrolmentError(Exception):
    pass


class DuplicateKeyError(Exception):
    pass


class AddressPoolExhausted(Exception):
    pass


class PeerUnavailable(Exception):
    pass


def allocate_address(network: IPv4Network, server_ip: str, used: set[str]) -> str:
    for host in network.hosts():
        candidate = str(host)
        if candidate == server_ip or candidate in used:
            continue
        return candidate
    raise AddressPoolExhausted


def create_enrolment_token(
    session: Session,
    admin_id: str,
    display_name: str,
    ttl_minutes: int = 15,
) -> tuple[str, EnrolmentToken]:
    token = new_token()
    now = utcnow()
    record = EnrolmentToken(
        token_hash=hash_token(token),
        display_name=display_name,
        created_by_admin_id=admin_id,
        created_at=now,
        expires_at=now + timedelta(minutes=ttl_minutes),
    )
    session.add(record)
    session.flush()
    record_audit(
        session,
        "enrolment_token.create",
        "enrolment_token",
        actor_admin_id=admin_id,
        target_id=record.id,
        metadata={"display_name": display_name},
    )
    session.commit()
    return token, record


def claim_enrolment_token(session: Session, token_id: str, now=None) -> bool:
    """Atomically mark a token redeemed.

    Returns False when another request already claimed it or when it expired, so callers
    never enrol two devices from one token.
    """
    moment = now or utcnow()
    claimed = cast(
        CursorResult,
        session.execute(
            update(EnrolmentToken)
            .where(
                EnrolmentToken.id == token_id,
                EnrolmentToken.redeemed_at.is_(None),
                EnrolmentToken.expires_at > moment,
            )
            .values(redeemed_at=moment)
        ),
    )
    return claimed.rowcount == 1


def redeem_enrolment(
    session: Session,
    settings,
    peer_manager: PeerManager,
    payload: RedeemRequest,
) -> tuple[Device, str, Policy]:
    now = utcnow()
    token = session.scalar(
        select(EnrolmentToken).where(
            EnrolmentToken.token_hash == hash_token(payload.token)
        )
    )
    if token is None or token.redeemed_at is not None or token.expires_at <= now:
        raise EnrolmentError("Invalid or expired token")

    public_key = validate_wireguard_key(payload.device_public_key)
    if token.device_public_key is not None and token.device_public_key != public_key:
        # Tokens issued through pairing belong to exactly one device key.
        raise EnrolmentError("Token is not valid for this device key")
    duplicate = session.scalar(
        select(Device).where(Device.device_public_key == public_key)
    )
    if duplicate is not None:
        raise DuplicateKeyError

    network = IPv4Network(settings.tunnel_subnet)
    used = set(session.scalars(select(Device.tunnel_address)).all())
    address = allocate_address(network, settings.server_tunnel_ip, used)

    policy = session.scalar(select(Policy).where(Policy.is_default.is_(True)))
    if policy is None:
        raise EnrolmentError("Default policy is not configured")

    # Claim the token atomically before creating anything. The previous check-then-set
    # could be interleaved by two concurrent redeems, both of which then enrolled a device.
    if not claim_enrolment_token(session, token.id, now):
        session.rollback()
        raise EnrolmentError("Invalid or expired token")

    device = Device(
        id=new_id(),
        display_name=payload.display_name,
        device_public_key=public_key,
        tunnel_address=address,
        status="active",
        app_version=payload.app_version,
        android_version=payload.android_version,
        policy_id=policy.id,
    )
    credential_token = new_token()
    credential = DeviceCredential(
        device_id=device.id,
        credential_hash=hash_token(credential_token),
    )
    session.add_all([device, credential])
    record_audit(
        session,
        "device.register",
        "device",
        target_id=device.id,
        metadata={"display_name": device.display_name, "address": address},
    )

    try:
        peer_manager.add_peer(public_key, f"{address}/32")
        session.commit()
    except PeerManagerError as error:
        session.rollback()
        raise PeerUnavailable from error
    except Exception:
        session.rollback()
        try:
            peer_manager.remove_peer(public_key)
        except Exception:
            pass
        raise

    return device, credential_token, policy
