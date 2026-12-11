from datetime import timedelta

from sqlalchemy import create_engine, select
from sqlalchemy.orm import Session

from nyota_control.db.base import Base, utcnow
from nyota_control.db.models import AdminUser, Device, EnrolmentToken
from nyota_control.schemas.pairing import PairingRequest
from nyota_control.security import hash_password, hash_token
from nyota_control.services.pairing import (
    DELIVERY_RETRY_WINDOW,
    PairingError,
    approve_pairing,
    create_pairing,
    deny_pairing,
    pairing_status,
)

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


def _session():
    engine = create_engine("sqlite+pysqlite:///:memory:")
    Base.metadata.create_all(engine)
    return Session(engine)


def _admin(session):
    admin = AdminUser(username="owner", password_hash=hash_password("x"), role="owner")
    session.add(admin)
    session.commit()
    return admin


def _request():
    return PairingRequest(
        display_name="Living Room",
        device_public_key=KEY,
        app_version="0.2.0",
        android_version="9",
    )


def test_create_pairing_returns_code_and_stores_only_hash():
    session = _session()
    pairing, poll_token = create_pairing(session, _request())
    assert len(pairing.code) == 9
    assert pairing.code[4] == "-"
    assert pairing.poll_token_hash == hash_token(poll_token)
    assert poll_token not in pairing.poll_token_hash


def test_a_lost_response_is_retried_within_the_window():
    # The TV may never see the first token; a repeat poll must still yield a usable one.
    session = _session()
    admin = _admin(session)
    pairing, poll_token = create_pairing(session, _request())
    approve_pairing(session, pairing.id, admin.id)

    state, first = pairing_status(session, pairing.code, poll_token)
    assert (state, first is not None) == ("approved", True)

    # The response was lost, so the TV polls again moments later.
    state, second = pairing_status(session, pairing.code, poll_token)
    assert state == "approved"
    assert second is not None and second != first

    # A re-issue expires the previous unredeemed token: never two redeemable tokens.
    previous = session.scalar(
        select(EnrolmentToken).where(EnrolmentToken.token_hash == hash_token(first))
    )
    latest = session.scalar(
        select(EnrolmentToken).where(EnrolmentToken.token_hash == hash_token(second))
    )
    assert previous.expires_at <= latest.created_at
    assert latest.expires_at > latest.created_at

    # Tokens issued through pairing are bound to the pairing device key.
    assert latest.device_public_key == KEY

    # Once the retry window has passed the pairing reports delivered instead.
    later = utcnow() + DELIVERY_RETRY_WINDOW + timedelta(seconds=1)
    assert pairing_status(session, pairing.code, poll_token, now=later)[0] == "delivered"


def test_wrong_poll_token_is_not_found():
    session = _session()
    pairing, _ = create_pairing(session, _request())
    try:
        pairing_status(session, pairing.code, "wrong")
    except PairingError as error:
        assert error.status_code == 404
    else:
        raise AssertionError("expected PairingError")


def test_approve_rejects_duplicate_public_key():
    session = _session()
    admin = _admin(session)
    session.add(Device(display_name="Old", device_public_key=KEY, tunnel_address="10.66.0.9"))
    session.commit()
    pairing, _ = create_pairing(session, _request())
    try:
        approve_pairing(session, pairing.id, admin.id)
    except PairingError as error:
        assert error.status_code == 409
    else:
        raise AssertionError("expected PairingError")


def test_expired_pairing_is_expired_and_denied_is_terminal():
    session = _session()
    admin = _admin(session)
    pairing, poll_token = create_pairing(session, _request())
    pairing.expires_at = utcnow() - timedelta(seconds=1)
    session.commit()
    assert pairing_status(session, pairing.code, poll_token)[0] == "expired"
    pairing2, poll_token2 = create_pairing(session, _request())
    deny_pairing(session, pairing2.id, admin.id)
    assert pairing_status(session, pairing2.code, poll_token2)[0] == "denied"
