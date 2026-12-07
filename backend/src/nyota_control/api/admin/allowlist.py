from fastapi import APIRouter, Depends, HTTPException, Request, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin, require_csrf
from nyota_control.db.models import AllowlistEntry
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import AllowlistCreateRequest, AllowlistResponse
from nyota_control.services.allowlist import (
    AdGuardApplyError,
    AllowlistError,
    apply_allowlist,
    create_allowlist_entry,
    delete_allowlist_entry,
)

router = APIRouter(prefix="/admin/allowlist", tags=["admin-allowlist"])


def _response(entry: AllowlistEntry) -> AllowlistResponse:
    return AllowlistResponse(
        id=entry.id,
        domain=entry.domain,
        reason=entry.reason,
        created_at=entry.created_at,
        sync_state=entry.sync_state,
    )


@router.get("", response_model=list[AllowlistResponse])
def list_entries(
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> list[AllowlistResponse]:
    return [
        _response(entry)
        for entry in db.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain))
    ]


@router.post("", response_model=AllowlistResponse, status_code=status.HTTP_201_CREATED)
def create_entry(
    payload: AllowlistCreateRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> AllowlistResponse:
    try:
        entry = create_allowlist_entry(db, payload.domain, payload.reason, context.user.id)
    except AllowlistError as error:
        raise HTTPException(status_code=409, detail=str(error)) from error
    except ValueError as error:
        raise HTTPException(status_code=422, detail=str(error)) from error
    return _response(entry)


@router.delete("/{entry_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_entry(
    entry_id: str,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> None:
    entry = db.get(AllowlistEntry, entry_id)
    if entry is None:
        raise HTTPException(status_code=404, detail="Allowlist entry not found")
    delete_allowlist_entry(db, entry, context.user.id)


@router.post("/apply", response_model=list[AllowlistResponse])
def apply_entries(
    request: Request,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> list[AllowlistResponse]:
    try:
        entries = apply_allowlist(db, request.app.state.adguard_client, context.user.id)
    except AdGuardApplyError as error:
        raise HTTPException(status_code=503, detail=str(error)) from error
    return [_response(entry) for entry in entries]
