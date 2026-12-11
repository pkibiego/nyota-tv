"""bind enrolment tokens to a pairing device key

Revision ID: c4a1b7e9f2d3
Revises: b7c1e4f2a9d0
Create Date: 2026-12-11 22:05:00.000000

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


# revision identifiers, used by Alembic.
revision: str = 'c4a1b7e9f2d3'
down_revision: Union[str, Sequence[str], None] = 'b7c1e4f2a9d0'
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    """Add the optional device key a token is bound to (NULL for admin-created tokens)."""
    op.add_column(
        'enrolment_tokens',
        sa.Column('device_public_key', sa.String(length=128), nullable=True),
    )


def downgrade() -> None:
    """Drop the binding column."""
    op.drop_column('enrolment_tokens', 'device_public_key')
