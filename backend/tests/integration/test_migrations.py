from pathlib import Path

from alembic import command
from alembic.config import Config
from sqlalchemy import create_engine, inspect


def test_upgrade_empty_database_to_head(tmp_path):
    database_url = f"sqlite+pysqlite:///{tmp_path / 'migration.db'}"
    config = Config(str(Path(__file__).parents[2] / "alembic.ini"))
    config.set_main_option("script_location", str(Path(__file__).parents[2] / "alembic"))
    config.set_main_option("sqlalchemy.url", database_url)

    command.upgrade(config, "head")

    engine = create_engine(database_url)
    tables = set(inspect(engine).get_table_names())
    assert {
        "admin_users",
        "admin_sessions",
        "enrolment_tokens",
        "devices",
        "device_credentials",
        "policies",
        "audit_events",
        "device_heartbeats",
        "rate_limits",
        "device_pairings",
    }.issubset(tables)
