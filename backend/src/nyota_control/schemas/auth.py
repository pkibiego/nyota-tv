from pydantic import BaseModel, Field


class LoginRequest(BaseModel):
    username: str = Field(min_length=1, max_length=64)
    password: str = Field(min_length=1, max_length=256)


class UserResponse(BaseModel):
    id: str
    username: str
    role: str
    must_change_password: bool = False


class LoginResponse(BaseModel):
    csrf_token: str | None = None
    user: UserResponse | None = None
    mfa_required: bool = False
    challenge_token: str | None = None


class MfaVerifyRequest(BaseModel):
    challenge_token: str = Field(min_length=20, max_length=128)
    code: str = Field(min_length=4, max_length=32)
