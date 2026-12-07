import re
from dataclasses import dataclass
from datetime import datetime, timezone

from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.db.base import utcnow
from nyota_control.db.models import RateLimit

_RATE_RE = re.compile(r"^(\d+)/(?:(\d+))?([smh])$")
_UNIT_SECONDS = {"s": 1, "m": 60, "h": 3600}


@dataclass(frozen=True)
class RateSpec:
    limit: int
    window_seconds: int


class RateLimitExceeded(Exception):
    def __init__(self, retry_after: int):
        self.retry_after = retry_after
        super().__init__("Rate limit exceeded")


def parse_rate(value: str) -> RateSpec:
    match = _RATE_RE.fullmatch(value.strip())
    if match is None:
        raise ValueError(f"Invalid rate spec: {value}")
    limit = int(match.group(1))
    window = int(match.group(2) or 1)
    unit = match.group(3)
    return RateSpec(limit=limit, window_seconds=window * _UNIT_SECONDS[unit])


def check_rate_limit(
    session: Session,
    bucket: str,
    key_hash: str,
    spec: RateSpec,
    now: datetime | None = None,
) -> None:
    current = now or utcnow()
    epoch = int(current.timestamp())
    window_epoch = epoch - (epoch % spec.window_seconds)
    window_start = datetime.fromtimestamp(window_epoch, tz=timezone.utc).replace(tzinfo=None)

    row = session.scalar(
        select(RateLimit).where(
            RateLimit.bucket == bucket,
            RateLimit.key_hash == key_hash,
            RateLimit.window_start == window_start,
        )
    )
    if row is None:
        session.add(
            RateLimit(
                bucket=bucket,
                key_hash=key_hash,
                window_start=window_start,
                count=1,
            )
        )
        session.commit()
        return

    if row.count >= spec.limit:
        retry_after = max(window_epoch + spec.window_seconds - epoch, 1)
        raise RateLimitExceeded(retry_after)

    row.count += 1
    session.commit()
