import argparse
import getpass
from datetime import timedelta

from sqlalchemy import delete, select

from nyota_control.config import get_settings
from nyota_control.db.base import utcnow
from nyota_control.db.models import AdminUser, DeviceHeartbeat, RateLimit
from nyota_control.db.session import build_engine, build_session_factory
from nyota_control.main import build_peer_manager
from nyota_control.security import hash_password
from nyota_control.services.policies import seed_policies
from nyota_control.services.reconcile import reconcile_peers


def _session():
    settings = get_settings()
    engine = build_engine(settings.database_url)
    return settings, build_session_factory(engine)


def create_admin(args) -> None:
    password = getpass.getpass("Admin password: ")
    confirm = getpass.getpass("Confirm password: ")
    if password != confirm or len(password) < 12:
        raise SystemExit("Passwords must match and be at least 12 characters")
    _, factory = _session()
    with factory() as session:
        if session.scalar(select(AdminUser).where(AdminUser.username == args.username)):
            raise SystemExit("Admin already exists")
        session.add(
            AdminUser(
                username=args.username,
                password_hash=hash_password(password),
                role=args.role,
            )
        )
        session.commit()
    print(f"Created {args.role} {args.username}")


def seed(args) -> None:
    _, factory = _session()
    with factory() as session:
        seed_policies(session)
    print("Policies seeded")


def reconcile(args) -> None:
    settings, factory = _session()
    peer_manager = build_peer_manager(settings)
    with factory() as session:
        result = reconcile_peers(session, peer_manager)
    print(result)


def purge_heartbeats(args) -> None:
    _, factory = _session()
    cutoff = utcnow() - timedelta(days=args.days)
    with factory() as session:
        session.execute(delete(DeviceHeartbeat).where(DeviceHeartbeat.observed_at < cutoff))
        session.commit()
    print(f"Purged heartbeats older than {args.days} days")


def purge_rate_limits(args) -> None:
    """Delete rate-limit rows whose window is long over; nothing reads them again."""
    _, factory = _session()
    cutoff = utcnow() - timedelta(hours=args.hours)
    with factory() as session:
        result = session.execute(delete(RateLimit).where(RateLimit.window_start < cutoff))
        session.commit()
        removed = result.rowcount
    print(f"Purged {removed} rate-limit rows older than {args.hours}h")


def main() -> None:
    parser = argparse.ArgumentParser(prog="nyota-control")
    sub = parser.add_subparsers(dest="command", required=True)

    admin = sub.add_parser("create-admin")
    admin.add_argument("--username", required=True)
    admin.add_argument("--role", choices=["owner", "admin"], default="owner")
    admin.set_defaults(func=create_admin)

    sub.add_parser("seed-policies").set_defaults(func=seed)
    sub.add_parser("reconcile").set_defaults(func=reconcile)
    purge = sub.add_parser("purge-heartbeats")
    purge.add_argument("--days", type=int, default=90)
    purge.set_defaults(func=purge_heartbeats)
    limits = sub.add_parser("purge-rate-limits")
    limits.add_argument("--hours", type=int, default=24)
    limits.set_defaults(func=purge_rate_limits)

    args = parser.parse_args()
    args.func(args)


if __name__ == "__main__":
    main()
