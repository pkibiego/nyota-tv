from sqlalchemy.orm import Session

from nyota_control.adguard.base import AdGuardClient, AdGuardUnavailable
from nyota_control.db.base import utcnow
from nyota_control.db.models import QueryLogSettings
from nyota_control.services.audit import record_audit


class QueryLogError(Exception):
    pass


def get_query_log_settings(session: Session) -> QueryLogSettings:
    settings = session.get(QueryLogSettings, 1)
    if settings is None:
        settings = QueryLogSettings(id=1, enabled=False, retention_hours=24)
        session.add(settings)
        session.commit()
    return settings


def set_query_log_enabled(
    session: Session,
    enabled: bool,
    admin_id: str,
) -> QueryLogSettings:
    settings = get_query_log_settings(session)
    settings.enabled = enabled
    settings.enabled_by_admin_id = admin_id if enabled else None
    settings.enabled_at = utcnow() if enabled else None
    record_audit(
        session,
        "query_log.enable" if enabled else "query_log.disable",
        "query_log",
        actor_admin_id=admin_id,
    )
    session.commit()
    return settings


def recent_queries(
    session: Session,
    adguard_client: AdGuardClient,
    since_epoch: int,
    limit: int = 200,
) -> list[dict]:
    if not get_query_log_settings(session).enabled:
        raise QueryLogError("Query log is disabled")
    try:
        return adguard_client.recent_queries(since_epoch, limit)
    except AdGuardUnavailable as error:
        raise QueryLogError(str(error)) from error


def clear_query_log(session: Session, adguard_client: AdGuardClient, admin_id: str) -> None:
    try:
        adguard_client.clear_query_log()
    except AdGuardUnavailable as error:
        raise QueryLogError(str(error)) from error
    record_audit(
        session,
        "query_log.clear",
        "query_log",
        actor_admin_id=admin_id,
    )
    session.commit()
