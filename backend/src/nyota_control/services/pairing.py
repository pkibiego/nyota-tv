import secrets
from datetime import timedelta

from sqlalchemy import delete, select, update
from sqlalchemy.orm import Session

from nyota_control.db.base import new_id, utcnow
from nyota_control.db.models import Device, DevicePairing, EnrolmentToken
from nyota_control.schemas.pairing import PairingRequest
from nyota_control.security import hash_token, new_token
from nyota_control.services.audit import record_audit

ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
PAIRING_TTL = timedelta(minutes=10)
PRUNE_AFTER = timedelta(days=1)
# How long after the first delivery a repeat poll may still be answered with a usable
# token. Matches the enrolment token TTL: within it the token the TV may have missed would
# still have been valid, so re-issuing one cannot extend the window indefinitely.
DELIVERY_RETRY_WINDOW = timedelta(minutes=5)


class PairingError(Exception):
    def __init__(self, message: str, status_code: int = 400):
        super().__init__(message)
        self.status_code = status_code


def _new_code(session: Session) -> str:
    for _ in range(20):
        raw = "".join(secrets.choice(ALPHABET) for _ in range(8))
        code = raw[:4] + "-" + raw[4:]
        if session.scalar(select(DevicePairing).where(DevicePairing.code == code)) is None:
            return code
    raise PairingError("Could not allocate a pairing code", 503)


def create_pairing(session: Session, payload: PairingRequest) -> tuple[DevicePairing, str]:
    now = utcnow()
    session.execute(
        delete(DevicePairing).where(DevicePairing.expires_at < now - PRUNE_AFTER)
    )
    poll_token = new_token()
    pairing = DevicePairing(
        id=new_id(),
        code=_new_code(session),
        poll_token_hash=hash_token(poll_token),
        display_name=payload.display_name,
        device_public_key=payload.device_public_key,
        app_version=payload.app_version,
        android_version=payload.android_version,
        created_at=now,
        expires_at=now + PAIRING_TTL,
    )
    session.add(pairing)
    session.commit()
    return pairing, poll_token


def _find(session: Session, code: str, poll_token: str) -> DevicePairing:
    pairing = session.scalar(
        select(DevicePairing).where(
            DevicePairing.code == code,
            DevicePairing.poll_token_hash == hash_token(poll_token),
        )
    )
    if pairing is None:
        raise PairingError("Pairing not found", 404)
    return pairing


def pairing_status(
    session: Session, code: str, poll_token: str, now=None
) -> tuple[str, str | None]:
    now = now or utcnow()
    pairing = _find(session, code, poll_token)
    if pairing.denied_at is not None:
        return "denied", None
    if pairing.expires_at <= now and pairing.approved_at is None:
        return "expired", None
    if (
        pairing.delivered_at is not None
        and now - pairing.delivered_at > DELIVERY_RETRY_WINDOW
    ):
        # Outside the retry window: the client has to pair again.
        return "delivered", None
    if pairing.approved_at is None:
        return "pending", None
    if pairing.approved_by_admin_id is None:
        raise PairingError("Pairing approval is incomplete", 409)

    # A lost HTTP response must not strand the TV: re-issue a token while the pairing is
    # approved and the retry window is open. Any token previously issued for this device key
    # that is still unredeemed is expired in the same transaction, so there is never more
    # than one redeemable token per pairing.
    session.execute(
        update(EnrolmentToken)
        .where(
            EnrolmentToken.device_public_key == pairing.device_public_key,
            EnrolmentToken.redeemed_at.is_(None),
        )
        .values(expires_at=now)
    )
    token = new_token()
    session.add(
        EnrolmentToken(
            token_hash=hash_token(token),
            display_name=pairing.display_name,
            created_by_admin_id=pairing.approved_by_admin_id,
            device_public_key=pairing.device_public_key,
            created_at=now,
            expires_at=now + timedelta(minutes=5),
        )
    )
    if pairing.delivered_at is None:
        claimed = session.execute(
            update(DevicePairing)
            .where(
                DevicePairing.id == pairing.id,
                DevicePairing.approved_at.is_not(None),
                DevicePairing.delivered_at.is_(None),
            )
            .values(delivered_at=now)
        )
        if claimed.rowcount != 1:
            session.rollback()
            return "delivered", None
    record_audit(
        session,
        "enrolment_token.create",
        "device_pairing",
        target_id=pairing.id,
        metadata={"display_name": pairing.display_name},
    )
    session.commit()
    return "approved", token


def approve_pairing(
    session: Session, pairing_id: str, admin_id: str, display_name: str | None = None
) -> DevicePairing:
    now = utcnow()
    pairing = session.get(DevicePairing, pairing_id)
    if pairing is None:
        raise PairingError("Pairing not found", 404)
    if pairing.denied_at is not None or pairing.approved_at is not None:
        raise PairingError("Pairing is no longer pending", 409)
    if pairing.expires_at <= now:
        raise PairingError("Pairing has expired", 409)
    duplicate = session.scalar(
        select(Device).where(Device.device_public_key == pairing.device_public_key)
    )
    if duplicate is not None:
        raise PairingError("Device key already registered", 409)
    values = {
        "approved_at": now,
        "approved_by_admin_id": admin_id,
    }
    clean_name = display_name.strip() if display_name else None
    if clean_name:
        values["display_name"] = clean_name
    claimed = session.execute(
        update(DevicePairing)
        .where(
            DevicePairing.id == pairing.id,
            DevicePairing.approved_at.is_(None),
            DevicePairing.denied_at.is_(None),
            DevicePairing.expires_at > now,
        )
        .values(**values)
    )
    if claimed.rowcount != 1:
        session.rollback()
        raise PairingError("Pairing is no longer pending", 409)
    record_audit(
        session,
        "device_pairing.approve",
        "device_pairing",
        actor_admin_id=admin_id,
        target_id=pairing.id,
        metadata={"display_name": clean_name or pairing.display_name},
    )
    session.commit()
    session.refresh(pairing)
    return pairing


def deny_pairing(session: Session, pairing_id: str, admin_id: str) -> DevicePairing:
    now = utcnow()
    pairing = session.get(DevicePairing, pairing_id)
    if pairing is None:
        raise PairingError("Pairing not found", 404)
    if pairing.approved_at is not None or pairing.denied_at is not None:
        raise PairingError("Pairing is no longer pending", 409)
    if pairing.expires_at <= now:
        raise PairingError("Pairing has expired", 409)
    claimed = session.execute(
        update(DevicePairing)
        .where(
            DevicePairing.id == pairing.id,
            DevicePairing.approved_at.is_(None),
            DevicePairing.denied_at.is_(None),
            DevicePairing.expires_at > now,
        )
        .values(denied_at=now)
    )
    if claimed.rowcount != 1:
        session.rollback()
        raise PairingError("Pairing is no longer pending", 409)
    record_audit(
        session,
        "device_pairing.deny",
        "device_pairing",
        actor_admin_id=admin_id,
        target_id=pairing.id,
    )
    session.commit()
    session.refresh(pairing)
    return pairing
