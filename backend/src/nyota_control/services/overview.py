from datetime import timedelta

from sqlalchemy import func, select
from sqlalchemy.orm import Session

from nyota_control.adguard.base import AdGuardClient
from nyota_control.db.base import utcnow
from nyota_control.db.models import Device, Policy
from nyota_control.peers.base import PeerManager


def build_overview(
    session: Session,
    peer_manager: PeerManager,
    adguard_client: AdGuardClient,
) -> dict:
    total = session.scalar(select(func.count()).select_from(Device)) or 0
    active = (
        session.scalar(
            select(func.count()).select_from(Device).where(Device.status == "active")
        )
        or 0
    )
    revoked = (
        session.scalar(
            select(func.count()).select_from(Device).where(Device.status == "revoked")
        )
        or 0
    )
    recent_cutoff = utcnow() - timedelta(minutes=10)
    recent = (
        session.scalar(
            select(func.count())
            .select_from(Device)
            .where(Device.last_seen_at >= recent_cutoff)
        )
        or 0
    )

    try:
        peers = len(peer_manager.list_peers())
        wireguard_healthy = True
    except Exception:
        peers = 0
        wireguard_healthy = False
    try:
        adguard_healthy = adguard_client.health()
        adguard_stats = adguard_client.statistics() if adguard_healthy else {}
    except Exception:
        adguard_healthy = False
        adguard_stats = {}

    default_policy = session.scalar(select(Policy).where(Policy.is_default.is_(True)))
    return {
        "devices": {
            "total": total,
            "active": active,
            "revoked": revoked,
            "recently_seen": recent,
        },
        "wireguard": {"healthy": wireguard_healthy, "peer_count": peers},
        "adguard": {"healthy": adguard_healthy, "statistics": adguard_stats},
        "default_policy": default_policy.name if default_policy else None,
    }
