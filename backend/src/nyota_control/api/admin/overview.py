from fastapi import APIRouter, Depends, Request
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin
from nyota_control.db.session import get_db
from nyota_control.services.overview import build_overview

router = APIRouter(prefix="/admin", tags=["admin-overview"])


@router.get("/overview")
def overview(
    request: Request,
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> dict:
    return build_overview(
        db,
        request.app.state.peer_manager,
        request.app.state.adguard_client,
    )
