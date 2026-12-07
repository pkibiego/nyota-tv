from sqlalchemy.orm import Session

from nyota_control.db.models import AuditEvent


def record_audit(
    session: Session,
    action: str,
    target_type: str,
    *,
    actor_admin_id: str | None = None,
    target_id: str | None = None,
    metadata: dict | None = None,
) -> None:
    session.add(
        AuditEvent(
            actor_admin_id=actor_admin_id,
            action=action,
            target_type=target_type,
            target_id=target_id,
            metadata_json=metadata or {},
        )
    )
