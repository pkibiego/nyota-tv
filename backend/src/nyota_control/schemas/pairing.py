from datetime import datetime

from pydantic import BaseModel, Field, field_validator

from nyota_control.security import validate_wireguard_key


class PairingRequest(BaseModel):
    display_name: str = Field(min_length=1, max_length=64)
    device_public_key: str = Field(min_length=40, max_length=128)
    app_version: str | None = Field(default=None, max_length=32)
    android_version: str | None = Field(default=None, max_length=32)

    @field_validator("device_public_key")
    @classmethod
    def validate_key(cls, value: str) -> str:
        return validate_wireguard_key(value)


class PairingCreated(BaseModel):
    code: str
    poll_token: str
    expires_at: datetime


class PairingStatus(BaseModel):
    status: str
    expires_at: datetime | None = None
    enrolment_token: str | None = None


class AdminPairingSummary(BaseModel):
    id: str
    code: str
    display_name: str
    app_version: str | None
    android_version: str | None
    created_at: datetime
    expires_at: datetime
    status: str
