from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.models import Device
from nyota_control.peers.base import PeerManager
from nyota_control.security import validate_wireguard_key
from nyota_control.services.audit import record_audit


def reconcile_peers(
    session: Session,
    peer_manager: PeerManager,
    admin_id: str | None = None,
) -> dict[str, int]:
    devices = session.scalars(
        select(Device).where(Device.status == "active", Device.revoked_at.is_(None))
    ).all()
    desired = {
        validate_wireguard_key(device.device_public_key): f"{device.tunnel_address}/32"
        for device in devices
    }
    before = peer_manager.list_peers()
    peer_manager.reconcile(desired)
    after = peer_manager.list_peers()
    result = {
        "desired": len(desired),
        "removed": len(before - after),
        "added": len(after - before),
    }
    record_audit(
        session,
        "wireguard.reconcile",
        "wireguard",
        actor_admin_id=admin_id,
        metadata=result,
    )
    session.commit()
    return result
