"""Add local user accounts and associate newly enrolled devices.

Revision ID: 0002_accounts
Revises: 0001_initial
"""
from alembic import op
import sqlalchemy as sa

revision = "0002_accounts"
down_revision = "0001_initial"
branch_labels = None
depends_on = None

def upgrade() -> None:
    op.create_table(
        "users",
        sa.Column("id", sa.String(length=36), primary_key=True),
        sa.Column("email", sa.String(length=254), nullable=False),
        sa.Column("password_hash", sa.String(length=256), nullable=False),
        sa.Column("account_token_hash", sa.String(length=64), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
    )
    op.create_index("ix_users_email", "users", ["email"], unique=True)
    op.create_index("ix_users_account_token_hash", "users", ["account_token_hash"])
    op.add_column("devices", sa.Column("user_id", sa.String(length=36), nullable=True))
    op.create_index("ix_devices_user_id", "devices", ["user_id"])
    op.create_foreign_key("fk_devices_user_id_users", "devices", "users", ["user_id"], ["id"], ondelete="SET NULL")

def downgrade() -> None:
    op.drop_constraint("fk_devices_user_id_users", "devices", type_="foreignkey")
    op.drop_index("ix_devices_user_id", table_name="devices")
    op.drop_column("devices", "user_id")
    op.drop_index("ix_users_account_token_hash", table_name="users")
    op.drop_index("ix_users_email", table_name="users")
    op.drop_table("users")
