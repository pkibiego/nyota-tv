from fastapi import APIRouter, Depends, Query
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin
from nyota_control.db.models import AuditEvent
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import AuditEventResponse, AuditListResponse

router = APIRouter(prefix="/admin/audit", tags=["admin-audit"])


@router.get("", response_model=AuditListResponse)
def list_audit(
    limit: int = Query(default=50, ge=1, le=200),
    offset: int = Query(default=0, ge=0),
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> AuditListResponse:
    events = db.scalars(
        select(AuditEvent)
        .order_by(AuditEvent.created_at.desc())
        .limit(limit)
        .offset(offset)
    ).all()
    return AuditListResponse(
        items=[
            AuditEventResponse(
                id=event.id,
                actor_admin_id=event.actor_admin_id,
                action=event.action,
                target_type=event.target_type,
                target_id=event.target_id,
                metadata=event.metadata_json,
                created_at=event.created_at,
            )
            for event in events
        ]
    )
