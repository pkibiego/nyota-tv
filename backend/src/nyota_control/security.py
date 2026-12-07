import base64
import hashlib
import hmac
import re
import secrets

from pwdlib import PasswordHash

_password_hash = PasswordHash.recommended()
DUMMY_HASH = _password_hash.hash("nyota-dummy-password-for-timing")
_INTERFACE_RE = re.compile(r"^[a-zA-Z0-9_=+.-]{1,15}$")


def hash_password(password: str) -> str:
    return _password_hash.hash(password)


def verify_password(password: str, password_hash: str) -> bool:
    return _password_hash.verify(password, password_hash)


def new_token() -> str:
    return secrets.token_urlsafe(32)


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def constant_time_equal(left: str, right: str) -> bool:
    return hmac.compare_digest(left, right)


def validate_wireguard_key(value: str) -> str:
    candidate = value.strip()
    try:
        decoded = base64.b64decode(candidate, validate=True)
    except Exception as exc:
        raise ValueError("Invalid WireGuard public key") from exc
    if len(decoded) != 32:
        raise ValueError("Invalid WireGuard public key")
    return candidate


def validate_interface_name(value: str) -> str:
    if not _INTERFACE_RE.fullmatch(value):
        raise ValueError("Invalid WireGuard interface name")
    return value


def rate_key(ip: str, identifier: str = "") -> str:
    return hashlib.sha256(f"{ip}|{identifier}".encode("utf-8")).hexdigest()
