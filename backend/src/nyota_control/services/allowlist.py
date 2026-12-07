import re

from sqlalchemy import select
from sqlalchemy.orm import Session

from nyota_control.adguard.base import AdGuardClient, AdGuardUnavailable
from nyota_control.db.models import AllowlistEntry
from nyota_control.services.audit import record_audit

_LABEL_RE = re.compile(r"^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")


class AllowlistError(Exception):
    pass


class AdGuardApplyError(Exception):
    pass


def normalize_domain(value: str) -> str:
    candidate = value.strip().lower().rstrip(".")
    if not candidate or any(char in candidate for char in ("/", ":", "*", " ")):
        raise ValueError("Enter an exact domain without a scheme, path or wildcard")
    try:
        ascii_domain = candidate.encode("idna").decode("ascii")
    except UnicodeError as error:
        raise ValueError("Invalid domain") from error
    if "." not in ascii_domain or len(ascii_domain) > 253:
        raise ValueError("Enter a fully qualified domain")
    if any(not _LABEL_RE.fullmatch(label) for label in ascii_domain.split(".")):
        raise ValueError("Invalid domain label")
    return ascii_domain


def create_allowlist_entry(
    session: Session,
    domain: str,
    reason: str,
    admin_id: str,
) -> AllowlistEntry:
    normalized = normalize_domain(domain)
    if session.scalar(select(AllowlistEntry).where(AllowlistEntry.domain == normalized)):
        raise AllowlistError("Domain is already allowlisted")
    entry = AllowlistEntry(
        domain=normalized,
        reason=reason.strip(),
        created_by_admin_id=admin_id,
        sync_state="pending",
    )
    session.add(entry)
    record_audit(
        session,
        "allowlist.create",
        "allowlist",
        actor_admin_id=admin_id,
        target_id=entry.id,
        metadata={"domain": normalized, "reason": entry.reason},
    )
    session.commit()
    return entry


def delete_allowlist_entry(session: Session, entry: AllowlistEntry, admin_id: str) -> None:
    record_audit(
        session,
        "allowlist.delete",
        "allowlist",
        actor_admin_id=admin_id,
        target_id=entry.id,
        metadata={"domain": entry.domain},
    )
    session.delete(entry)
    session.commit()


def apply_allowlist(
    session: Session,
    adguard_client: AdGuardClient,
    admin_id: str,
) -> list[AllowlistEntry]:
    entries = list(session.scalars(select(AllowlistEntry).order_by(AllowlistEntry.domain)))
    try:
        adguard_client.apply_allowlist([entry.domain for entry in entries])
    except AdGuardUnavailable as error:
        raise AdGuardApplyError(str(error)) from error
    for entry in entries:
        entry.sync_state = "applied"
    record_audit(
        session,
        "allowlist.apply",
        "allowlist",
        actor_admin_id=admin_id,
        metadata={"count": len(entries)},
    )
    session.commit()
    return entries
