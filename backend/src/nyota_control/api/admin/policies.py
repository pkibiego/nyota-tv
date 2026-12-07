from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.api.deps import AdminContext, get_current_admin, require_csrf
from nyota_control.db.models import Policy
from nyota_control.db.session import get_db
from nyota_control.schemas.admin import PolicyResponse, PolicyUpdateRequest
from nyota_control.services.policies import PolicyError, update_policy

router = APIRouter(prefix="/admin/policies", tags=["admin-policies"])


def _response(policy: Policy) -> PolicyResponse:
    return PolicyResponse(
        id=policy.id,
        name=policy.name,
        filtering_profile=policy.filtering_profile,
        enabled_categories=policy.enabled_categories,
        config_version=policy.config_version,
        is_default=policy.is_default,
        updated_at=policy.updated_at,
    )


@router.get("", response_model=list[PolicyResponse])
def list_policies(
    context: AdminContext = Depends(get_current_admin),
    db: Session = Depends(get_db),
) -> list[PolicyResponse]:
    return [_response(policy) for policy in db.scalars(select(Policy).order_by(Policy.name))]


@router.put("/{policy_id}", response_model=PolicyResponse)
def put_policy(
    policy_id: str,
    payload: PolicyUpdateRequest,
    context: AdminContext = Depends(require_csrf),
    db: Session = Depends(get_db),
) -> PolicyResponse:
    policy = db.get(Policy, policy_id)
    if policy is None:
        raise HTTPException(status_code=404, detail="Policy not found")
    try:
        update_policy(db, policy, payload, context.user.id)
    except PolicyError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
    return _response(policy)
