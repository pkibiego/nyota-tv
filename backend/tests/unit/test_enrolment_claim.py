from datetime import timedelta

from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminUser, EnrolmentToken
from nyota_control.security import hash_password, hash_token, new_token
from nyota_control.services.enrolment import claim_enrolment_token


def _admin(session) -> AdminUser:
    admin = AdminUser(username="owner", password_hash=hash_password("correct horse"), role="owner")
    session.add(admin)
    session.commit()
    return admin


def _token(session, *, expires_in=timedelta(minutes=5), redeemed_at=None) -> EnrolmentToken:
    now = utcnow()
    record = EnrolmentToken(
        token_hash=hash_token(new_token()),
        display_name="Test TV",
        created_by_admin_id=_admin(session).id,
        created_at=now,
        expires_at=now + expires_in,
        redeemed_at=redeemed_at,
    )
    session.add(record)
    session.commit()
    return record


def test_claim_succeeds_once_and_then_refuses(db_session):
    token = _token(db_session)

    assert claim_enrolment_token(db_session, token.id) is True
    db_session.commit()

    # A second redeem of the same token must never enrol another device.
    assert claim_enrolment_token(db_session, token.id) is False
    db_session.commit()


def test_claim_refuses_an_already_redeemed_token(db_session):
    token = _token(db_session, redeemed_at=utcnow())

    assert claim_enrolment_token(db_session, token.id) is False


def test_claim_refuses_an_expired_token(db_session):
    token = _token(db_session, expires_in=timedelta(minutes=-1))

    assert claim_enrolment_token(db_session, token.id) is False
