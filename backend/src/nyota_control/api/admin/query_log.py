import time

from fastapi import APIRouter, Depends, HTTPException, Request
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin, require_csrf
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import QueryLogSettingsRequest, QueryLogSettingsResponse
from nyota_control.services.query_log import (
    QueryLogError,
    clear_query_log,
    get_query_log_settings,
    recent_queries,
    set_query_log_enabled,
)

router = APIRouter(prefix="/admin/query-log", tags=["admin-query-log"])


def _settings_response(settings) -> QueryLogSettingsResponse:
    return QueryLogSettingsResponse(
        enabled=settings.enabled,
        retention_hours=settings.retention_hours,
        enabled_at=settings.enabled_at,
    )


@router.get("/settings", response_model=QueryLogSettingsResponse)
def get_settings(
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> QueryLogSettingsResponse:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    return _settings_response(get_query_log_settings(db))


@router.post("/settings", response_model=QueryLogSettingsResponse)
def set_settings(
    payload: QueryLogSettingsRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> QueryLogSettingsResponse:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    return _settings_response(set_query_log_enabled(db, payload.enabled, context.user.id))


@router.get("")
def get_queries(
    request: Request,
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> list[dict]:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    try:
        return recent_queries(db, request.app.state.adguard_client, int(time.time()) - 86400)
    except QueryLogError as error:
        raise HTTPException(status_code=409, detail=str(error)) from error


@router.delete("", status_code=204)
def clear(
    request: Request,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> None:
    if context.user.role != "owner":
        raise HTTPException(status_code=403, detail="Owner role required")
    try:
        clear_query_log(db, request.app.state.adguard_client, context.user.id)
    except QueryLogError as error:
        raise HTTPException(status_code=503, detail=str(error)) from error
