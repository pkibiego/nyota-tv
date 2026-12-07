from datetime import datetime

from pydantic import BaseModel, Field, field_validator

from nyota_control.security import validate_wireguard_key


class RedeemRequest(BaseModel):
    token: str = Field(min_length=20, max_length=128)
    display_name: str = Field(min_length=1, max_length=64)
    device_public_key: str = Field(min_length=40, max_length=128)
    app_version: str | None = Field(default=None, max_length=32)
    android_version: str | None = Field(default=None, max_length=32)

    @field_validator("device_public_key")
    @classmethod
    def validate_key(cls, value: str) -> str:
        return validate_wireguard_key(value)


class TunnelConfig(BaseModel):
    server_public_key: str
    endpoint: str
    address: str
    dns: str
    allowed_ips: str
    persistent_keepalive: int
    config_version: int
    policy: str


class RedeemResponse(BaseModel):
    device_id: str
    api_token: str
    config: TunnelConfig


class TokenCreateRequest(BaseModel):
    display_name: str = Field(min_length=1, max_length=64)


class TokenCreateResponse(BaseModel):
    id: str
    token: str
    expires_at: datetime


class TokenSummary(BaseModel):
    id: str
    display_name: str
    created_at: datetime
    expires_at: datetime
    redeemed_at: datetime | None


class TokenListResponse(BaseModel):
    items: list[TokenSummary]
