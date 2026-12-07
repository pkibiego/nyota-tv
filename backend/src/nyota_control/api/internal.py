from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi.responses import PlainTextResponse
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.models import AllowlistEntry
from nyota_control.db.session import get_db

router = APIRouter(tags=["internal"])


@router.get("/internal/allowlist.txt", response_class=PlainTextResponse)
def allowlist_feed(
    request: Request,
    db: Session = Depends(get_db),
) -> PlainTextResponse:
    allowed_hosts = {"127.0.0.1", "::1"}
    if request.app.state.settings.env == "test":
        allowed_hosts.add("testclient")
    client_host = request.client.host if request.client else ""
    if client_host not in allowed_hosts:
        raise HTTPException(status_code=404, detail="Not found")

    entries = db.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain)).all()
    lines = ["! Nyota allowlist"]
    lines.extend(f"@@||{entry.domain}^" for entry in entries)
    return PlainTextResponse("\n".join(lines) + "\n")
