from datetime import datetime

from pydantic import BaseModel, Field, field_validator

from nyota_control.security import validate_wireguard_key


class HeartbeatRequest(BaseModel):
    app_version: str | None = Field(default=None, max_length=32)
    android_version: str | None = Field(default=None, max_length=32)
    vpn_state: str | None = Field(default=None, max_length=32)
    dns_state: str | None = Field(default=None, max_length=32)


class HeartbeatResponse(BaseModel):
    config_version: int
    policy: str


class DeviceStatusResponse(BaseModel):
    id: str
    status: str
    last_seen_at: datetime | None
    config_version: int
    policy: str


class DeviceRenameRequest(BaseModel):
    display_name: str = Field(min_length=1, max_length=64)


class RotateKeyRequest(BaseModel):
    device_public_key: str = Field(min_length=40, max_length=128)

    @field_validator("device_public_key")
    @classmethod
    def validate_key(cls, value: str) -> str:
        return validate_wireguard_key(value)


class AdminDeviceSummary(BaseModel):
    id: str
    display_name: str
    status: str
    tunnel_address: str
    app_version: str | None
    android_version: str | None
    last_seen_at: datetime | None
    policy: str


class AdminDeviceDetail(AdminDeviceSummary):
    device_public_key: str
    config_version: int
    revoked_at: datetime | None
    peer_present: bool
