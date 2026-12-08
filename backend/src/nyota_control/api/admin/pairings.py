from fastapi import APIRouter, Depends, HTTPException, Query
from pydantic import BaseModel, Field
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin, require_csrf
from nyota_control.db.base import utcnow
from nyota_control.db.models import DevicePairing
from nyota_control.db.session import get_db
from nyota_control.schemas.pairing import AdminPairingSummary
from nyota_control.services.pairing import (
    PairingError,
    approve_pairing,
    deny_pairing,
)

router = APIRouter(prefix="/admin/pairings", tags=["admin-pairings"])


class PairingApproveRequest(BaseModel):
    display_name: str | None = Field(default=None, min_length=1, max_length=64)


def _status(pairing: DevicePairing, now) -> str:
    if pairing.denied_at is not None:
        return "denied"
    if pairing.expires_at <= now and pairing.approved_at is None:
        return "expired"
    if pairing.delivered_at is not None:
        return "delivered"
    if pairing.approved_at is not None:
        return "approved"
    return "pending"


def _summary(pairing: DevicePairing, now) -> AdminPairingSummary:
    return AdminPairingSummary(
        id=pairing.id,
        code=pairing.code,
        display_name=pairing.display_name,
        app_version=pairing.app_version,
        android_version=pairing.android_version,
        created_at=pairing.created_at,
        expires_at=pairing.expires_at,
        status=_status(pairing, now),
    )


@router.get("", response_model=list[AdminPairingSummary])
def list_pairings(
    status: str | None = Query(default=None),
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
):
    now = utcnow()
    records = db.scalars(
        select(DevicePairing).order_by(DevicePairing.created_at.desc())
    ).all()
    summaries = [_summary(record, now) for record in records]
    if status:
        summaries = [item for item in summaries if item.status == status]
    return summaries


@router.post("/{pairing_id}/approve", response_model=AdminPairingSummary)
def approve(
    pairing_id: str,
    payload: PairingApproveRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
):
    try:
        pairing = approve_pairing(
            db, pairing_id, context.user.id, payload.display_name
        )
    except PairingError as error:
        raise HTTPException(status_code=error.status_code, detail=str(error)) from error
    return _summary(pairing, utcnow())


@router.post("/{pairing_id}/deny", response_model=AdminPairingSummary)
def deny(
    pairing_id: str,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
):
    try:
        pairing = deny_pairing(db, pairing_id, context.user.id)
    except PairingError as error:
        raise HTTPException(status_code=error.status_code, detail=str(error)) from error
    return _summary(pairing, utcnow())
