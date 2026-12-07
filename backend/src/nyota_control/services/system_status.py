import os
import shutil
import time
from importlib.metadata import version
from pathlib import Path

from sqlalchemy import text
from sqlalchemy.orm import Session

from nyota_control.adguard.base import AdGuardClient
from nyota_control.config import Settings
from nyota_control.peers.base import PeerManager

_STARTED = time.monotonic()


def _memory() -> dict:
    total = available = None
    try:
        for line in Path("/proc/meminfo").read_text().splitlines():
            key, value = line.split(":", 1)
            if key == "MemTotal":
                total = int(value.split()[0]) * 1024
            elif key == "MemAvailable":
                available = int(value.split()[0]) * 1024
    except OSError:
        pass
    return {"total_bytes": total, "available_bytes": available}


def _database_size(settings: Settings) -> int | None:
    if not settings.database_url.startswith("sqlite"):
        return None
    path = settings.database_url.split("///", 1)[-1]
    try:
        return os.path.getsize(path)
    except OSError:
        return None


def build_system_status(
    session: Session,
    settings: Settings,
    peer_manager: PeerManager,
    adguard_client: AdGuardClient,
) -> dict:
    database_ok = True
    try:
        session.execute(text("SELECT 1"))
    except Exception:
        database_ok = False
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
    disk = shutil.disk_usage("/")
    try:
        load = os.getloadavg()[0]
    except OSError:
        load = None
    return {
        "api": {
            "version": version("nyota-control"),
            "uptime_seconds": int(time.monotonic() - _STARTED),
        },
        "database": {
            "reachable": database_ok,
            "size_bytes": _database_size(settings),
        },
        "wireguard": {
            "interface": settings.wg_interface,
            "healthy": wireguard_healthy,
            "peer_count": peers,
        },
        "adguard": {"healthy": adguard_healthy, "statistics": adguard_stats},
        "host": {
            "cpu_count": os.cpu_count(),
            "load_1m": load,
            "memory": _memory(),
            "disk": {"total_bytes": disk.total, "free_bytes": disk.free},
        },
        "backup": {"status": "not_configured", "last_backup_at": None},
        "upstream_dns": {"status": "unknown", "last_success_at": None},
    }
