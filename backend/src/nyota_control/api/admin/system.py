from fastapi import APIRouter, Depends, Request
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin
from nyota_control.db.session import get_db
from nyota_control.services.system_status import build_system_status

router = APIRouter(prefix="/admin/system", tags=["admin-system"])


@router.get("")
def system_status(
    request: Request,
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> dict:
    return build_system_status(
        db,
        request.app.state.settings,
        request.app.state.peer_manager,
        request.app.state.adguard_client,
    )
