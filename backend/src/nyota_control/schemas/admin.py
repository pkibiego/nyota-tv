from datetime import datetime

from pydantic import BaseModel, Field


class AdminUserResponse(BaseModel):
    id: str
    username: str
    role: str
    is_active: bool
    mfa_enabled: bool
    must_change_password: bool
    created_at: datetime
    last_login_at: datetime | None


class AdminUserCreateRequest(BaseModel):
    username: str = Field(min_length=1, max_length=64)
    role: str = Field(pattern="^(owner|admin)$")


class AdminUserUpdateRequest(BaseModel):
    username: str | None = Field(default=None, min_length=1, max_length=64)
    role: str | None = Field(default=None, pattern="^(owner|admin)$")
    is_active: bool | None = None


class TemporaryPasswordResponse(BaseModel):
    user: AdminUserResponse
    temporary_password: str


class ChangePasswordRequest(BaseModel):
    current_password: str = Field(min_length=1, max_length=256)
    new_password: str = Field(min_length=12, max_length=256)


class AllowlistCreateRequest(BaseModel):
    domain: str = Field(min_length=1, max_length=253)
    reason: str = Field(min_length=5, max_length=500)


class AllowlistResponse(BaseModel):
    id: str
    domain: str
    reason: str
    created_at: datetime
    sync_state: str


class QueryLogSettingsRequest(BaseModel):
    enabled: bool


class QueryLogSettingsResponse(BaseModel):
    enabled: bool
    retention_hours: int
    enabled_at: datetime | None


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
