from fastapi import APIRouter, Depends, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin, require_csrf
from nyota_control.db.models import EnrolmentToken
from nyota_control.db.session import get_db
from nyota_control.schemas.enrolment import (
    TokenCreateRequest,
    TokenCreateResponse,
    TokenListResponse,
    TokenSummary,
)
from nyota_control.services.enrolment import create_enrolment_token

router = APIRouter(prefix="/admin/enrolment-tokens", tags=["admin-enrolment"])


@router.post("", response_model=TokenCreateResponse, status_code=status.HTTP_201_CREATED)
def create_token(
    payload: TokenCreateRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> TokenCreateResponse:
    token, record = create_enrolment_token(db, context.user.id, payload.display_name)
    return TokenCreateResponse(id=record.id, token=token, expires_at=record.expires_at)


@router.get("", response_model=TokenListResponse)
def list_tokens(
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> TokenListResponse:
    records = db.scalars(
        select(EnrolmentToken).order_by(EnrolmentToken.created_at.desc())
    ).all()
    return TokenListResponse(
        items=[
            TokenSummary(
                id=record.id,
                display_name=record.display_name,
                created_at=record.created_at,
                expires_at=record.expires_at,
                redeemed_at=record.redeemed_at,
            )
            for record in records
        ]
    )
