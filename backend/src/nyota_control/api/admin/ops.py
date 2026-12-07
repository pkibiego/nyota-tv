from fastapi import APIRouter, Depends, Request
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, require_csrf
from nyota_control.db.session import get_db
from nyota_control.services.reconcile import reconcile_peers

router = APIRouter(prefix="/admin", tags=["admin-operations"])


@router.post("/reconcile")
def reconcile(
    request: Request,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> dict[str, int]:
    return reconcile_peers(db, request.app.state.peer_manager, context.user.id)
