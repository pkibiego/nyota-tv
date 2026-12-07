from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.base import utcnow
from nyota_control.db.models import Policy
from nyota_control.schemas.admin import PolicyUpdateRequest
from nyota_control.services.audit import record_audit

STANDARD_CATEGORIES = ["advertising", "tracking", "analytics"]
AGGRESSIVE_CATEGORIES = [
    "advertising",
    "tracking",
    "analytics",
    "telemetry",
    "malware",
    "phishing",
]


class PolicyError(Exception):
    pass


def seed_policies(session: Session) -> None:
    standard = session.scalar(select(Policy).where(Policy.name == "standard"))
    aggressive = session.scalar(select(Policy).where(Policy.name == "aggressive"))
    has_default = session.scalar(select(Policy).where(Policy.is_default.is_(True))) is not None

    if standard is None:
        standard = Policy(
            name="standard",
            filtering_profile="standard",
            enabled_categories=list(STANDARD_CATEGORIES),
            is_default=False,
        )
        session.add(standard)
    if aggressive is None:
        aggressive = Policy(
            name="aggressive",
            filtering_profile="aggressive",
            enabled_categories=list(AGGRESSIVE_CATEGORIES),
            is_default=not has_default,
        )
        session.add(aggressive)
    if not has_default:
        aggressive.is_default = True
    session.commit()


def update_policy(
    session: Session,
    policy: Policy,
    payload: PolicyUpdateRequest,
    admin_id: str,
) -> Policy:
    if payload.is_default is False and policy.is_default:
        raise PolicyError("A default policy is required")

    if payload.filtering_profile is not None:
        policy.filtering_profile = payload.filtering_profile
    if payload.enabled_categories is not None:
        policy.enabled_categories = list(payload.enabled_categories)
    if payload.is_default is True:
        for other in session.scalars(select(Policy).where(Policy.id != policy.id)):
            other.is_default = False
        policy.is_default = True
    policy.config_version += 1
    policy.updated_at = utcnow()
    record_audit(
        session,
        "policy.update",
        "policy",
        actor_admin_id=admin_id,
        target_id=policy.id,
        metadata={"name": policy.name, "config_version": policy.config_version},
    )
    session.commit()
    return policy
