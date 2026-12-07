from pathlib import Path

from alembic import command
from alembic.config import Config
from sqlalchemy import create_engine, inspect


def test_admin_ui_tables_and_columns_exist(tmp_path):
    database_url = f"sqlite+pysqlite:///{tmp_path / 'admin.db'}"
    config = Config(str(Path(__file__).parents[2] / "alembic.ini"))
    config.set_main_option("script_location", str(Path(__file__).parents[2] / "alembic"))
    config.set_main_option("sqlalchemy.url", database_url)

    command.upgrade(config, "head")

    engine = create_engine(database_url)
    inspector = inspect(engine)
    tables = set(inspector.get_table_names())
    assert {
        "mfa_recovery_codes",
        "mfa_challenges",
        "allowlist_entries",
        "query_log_settings",
    }.issubset(tables)

    admin_columns = {column["name"] for column in inspector.get_columns("admin_users")}
    assert {
        "mfa_enabled",
        "totp_secret_encrypted",
        "totp_pending_secret_encrypted",
        "last_totp_step",
        "must_change_password",
    }.issubset(admin_columns)
