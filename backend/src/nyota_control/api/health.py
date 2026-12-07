from fastapi import APIRouter, Depends, Request
from fastapi.responses import JSONResponse
from sqlalchemy import text
from sqlalchemy.orm import Session

from nyota_control.db.session import get_db

router = APIRouter(tags=["health"])


@router.get("/health/live")
def live() -> dict[str, str]:
    return {"status": "ok"}


@router.get("/health/ready")
def ready(request: Request, db: Session = Depends(get_db)):
    checks = {"database": "ok", "wireguard": "unknown", "adguard": "unknown"}
    try:
        db.execute(text("SELECT 1"))
    except Exception:
        return JSONResponse(
            status_code=503,
            content={"status": "error", "checks": {**checks, "database": "error"}},
        )

    if getattr(request.app.state, "startup_errors", []):
        return JSONResponse(
            status_code=503,
            content={"status": "error", "checks": {**checks, "startup": "error"}},
        )

    try:
        request.app.state.peer_manager.list_peers()
        checks["wireguard"] = (
            "degraded" if getattr(request.app.state, "reconcile_failed", False) else "ok"
        )
    except Exception:
        checks["wireguard"] = "degraded"

    try:
        checks["adguard"] = (
            "ok" if request.app.state.adguard_client.health() else "degraded"
        )
    except Exception:
        checks["adguard"] = "degraded"

    return {"status": "ok", "checks": checks}
