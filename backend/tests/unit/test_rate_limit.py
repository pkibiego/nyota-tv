from datetime import datetime, timedelta

import pytest

from nyota_control.security import rate_key
from nyota_control.services.rate_limit import (
    RateLimitExceeded,
    check_rate_limit,
    parse_rate,
)


def test_parse_rate_units():
    assert parse_rate("5/15m").limit == 5
    assert parse_rate("5/15m").window_seconds == 900
    assert parse_rate("120/m").window_seconds == 60
    assert parse_rate("2/30s").window_seconds == 30
    with pytest.raises(ValueError):
        parse_rate("five per minute")


def test_limit_is_enforced_and_resets_in_next_window(db_session):
    spec = parse_rate("2/60s")
    key = rate_key("127.0.0.1", "alice")
    now = datetime(2026, 12, 7, 12, 0, 0)

    check_rate_limit(db_session, "login", key, spec, now=now)
    check_rate_limit(db_session, "login", key, spec, now=now)
    with pytest.raises(RateLimitExceeded) as error:
        check_rate_limit(db_session, "login", key, spec, now=now)
    assert error.value.retry_after == 60

    later = now + timedelta(seconds=61)
    check_rate_limit(db_session, "login", key, spec, now=later)


def test_rate_limit_rows_are_prunable(db_session):
    from nyota_control.db.models import RateLimit
    from nyota_control.db.base import utcnow
    from datetime import timedelta

    stale = RateLimit(
        bucket="admin_login",
        key_hash="stale",
        window_start=utcnow() - timedelta(days=2),
        count=3,
    )
    fresh = RateLimit(
        bucket="admin_login",
        key_hash="fresh",
        window_start=utcnow(),
        count=1,
    )
    db_session.add_all([stale, fresh])
    db_session.commit()

    from sqlalchemy import delete
    cutoff = utcnow() - timedelta(hours=24)
    db_session.execute(delete(RateLimit).where(RateLimit.window_start < cutoff))
    db_session.commit()

    remaining = [row.key_hash for row in db_session.query(RateLimit).all()]
    assert remaining == ["fresh"]
