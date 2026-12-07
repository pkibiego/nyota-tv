from datetime import datetime

from pydantic import BaseModel, Field


class PolicyResponse(BaseModel):
    id: str
    name: str
    filtering_profile: str
    enabled_categories: list[str]
    config_version: int
    is_default: bool
    updated_at: datetime


class PolicyUpdateRequest(BaseModel):
    filtering_profile: str | None = Field(default=None, max_length=32)
    enabled_categories: list[str] | None = None
    is_default: bool | None = None


class AuditEventResponse(BaseModel):
    id: int
    actor_admin_id: str | None
    action: str
    target_type: str
    target_id: str | None
    metadata: dict
    created_at: datetime


class AuditListResponse(BaseModel):
    items: list[AuditEventResponse]


class OverviewResponse(BaseModel):
    devices: dict
    wireguard: dict
    adguard: dict
    default_policy: str | None
