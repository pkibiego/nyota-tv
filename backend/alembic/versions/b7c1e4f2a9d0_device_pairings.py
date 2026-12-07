"""device pairings

Revision ID: b7c1e4f2a9d0
Revises: 9d7ef9d9e3a0
Create Date: 2026-12-08 00:40:00.000000

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "b7c1e4f2a9d0"
down_revision: Union[str, Sequence[str], None] = "9d7ef9d9e3a0"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    op.create_table(
        "device_pairings",
        sa.Column("id", sa.String(length=36), nullable=False),
        sa.Column("code", sa.String(length=9), nullable=False),
        sa.Column("poll_token_hash", sa.String(length=64), nullable=False),
        sa.Column("display_name", sa.String(length=64), nullable=False),
        sa.Column("device_public_key", sa.String(length=128), nullable=False),
        sa.Column("app_version", sa.String(length=32), nullable=True),
        sa.Column("android_version", sa.String(length=32), nullable=True),
        sa.Column("created_at", sa.DateTime(), nullable=False),
        sa.Column("expires_at", sa.DateTime(), nullable=False),
        sa.Column("approved_at", sa.DateTime(), nullable=True),
        sa.Column("approved_by_admin_id", sa.String(length=36), nullable=True),
        sa.Column("denied_at", sa.DateTime(), nullable=True),
        sa.Column("delivered_at", sa.DateTime(), nullable=True),
        sa.ForeignKeyConstraint(["approved_by_admin_id"], ["admin_users.id"]),
        sa.PrimaryKeyConstraint("id"),
    )
    with op.batch_alter_table("device_pairings", schema=None) as batch_op:
        batch_op.create_index(batch_op.f("ix_device_pairings_code"), ["code"], unique=True)
        batch_op.create_index(
            batch_op.f("ix_device_pairings_poll_token_hash"), ["poll_token_hash"], unique=False
        )
        batch_op.create_index(
            batch_op.f("ix_device_pairings_expires_at"), ["expires_at"], unique=False
        )


def downgrade() -> None:
    with op.batch_alter_table("device_pairings", schema=None) as batch_op:
        batch_op.drop_index(batch_op.f("ix_device_pairings_expires_at"))
        batch_op.drop_index(batch_op.f("ix_device_pairings_poll_token_hash"))
        batch_op.drop_index(batch_op.f("ix_device_pairings_code"))
    op.drop_table("device_pairings")
