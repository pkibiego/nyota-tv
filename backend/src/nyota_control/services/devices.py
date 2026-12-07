from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.base import utcnow
from nyota_control.db.models import (
    Device,
    DeviceCredential,
    DeviceHeartbeat,
    Policy,
)
from nyota_control.peers.base import PeerManager, PeerManagerError
from nyota_control.schemas.device import HeartbeatRequest, RotateKeyRequest
from nyota_control.schemas.enrolment import TunnelConfig
from nyota_control.services.audit import record_audit
from nyota_control.services.enrolment import DuplicateKeyError, PeerUnavailable


def policy_for_device(session: Session, device: Device) -> Policy:
    if device.policy_id:
        policy = session.get(Policy, device.policy_id)
        if policy is not None:
            return policy
    policy = session.scalar(select(Policy).where(Policy.is_default.is_(True)))
    if policy is None:
        raise RuntimeError("Default policy is not configured")
    return policy


def build_device_config(settings, device: Device, policy: Policy) -> TunnelConfig:
    return TunnelConfig(
        server_public_key=settings.wg_server_public_key,
        endpoint=settings.wg_endpoint,
        address=f"{device.tunnel_address}/32",
        dns=settings.dns_address,
        allowed_ips=f"{settings.server_tunnel_ip}/32",
        persistent_keepalive=25,
        config_version=policy.config_version,
        policy=policy.name,
    )


def record_heartbeat(
    session: Session,
    device: Device,
    payload: HeartbeatRequest,
) -> Policy:
    now = utcnow()
    policy = policy_for_device(session, device)
    session.add(
        DeviceHeartbeat(
            device_id=device.id,
            app_version=payload.app_version,
            android_version=payload.android_version,
            vpn_state=payload.vpn_state,
            dns_state=payload.dns_state,
            observed_at=now,
        )
    )
    device.app_version = payload.app_version
    device.android_version = payload.android_version
    device.last_seen_at = now
    session.commit()
    return policy


def rename_device(session: Session, device: Device, display_name: str, admin_id: str) -> None:
    device.display_name = display_name
    record_audit(
        session,
        "device.rename",
        "device",
        actor_admin_id=admin_id,
        target_id=device.id,
        metadata={"display_name": display_name},
    )
    session.commit()


def revoke_device(
    session: Session,
    peer_manager: PeerManager,
    device: Device,
    admin_id: str,
) -> None:
    now = utcnow()
    device.status = "revoked"
    device.revoked_at = now
    for credential in session.scalars(
        select(DeviceCredential).where(DeviceCredential.device_id == device.id)
    ):
        credential.revoked_at = now
    record_audit(
        session,
        "device.revoke",
        "device",
        actor_admin_id=admin_id,
        target_id=device.id,
    )
    session.commit()
    try:
        peer_manager.remove_peer(device.device_public_key)
    except PeerManagerError as error:
        raise PeerUnavailable from error


def rotate_device_key(
    session: Session,
    peer_manager: PeerManager,
    device: Device,
    payload: RotateKeyRequest,
    admin_id: str,
) -> None:
    new_key = payload.device_public_key
    duplicate = session.scalar(
        select(Device).where(Device.device_public_key == new_key, Device.id != device.id)
    )
    if duplicate is not None:
        raise DuplicateKeyError
    old_key = device.device_public_key
    try:
        peer_manager.remove_peer(old_key)
        peer_manager.add_peer(new_key, f"{device.tunnel_address}/32")
    except PeerManagerError as error:
        raise PeerUnavailable from error
    device.device_public_key = new_key
    record_audit(
        session,
        "device.rotate_key",
        "device",
        actor_admin_id=admin_id,
        target_id=device.id,
    )
    session.commit()
