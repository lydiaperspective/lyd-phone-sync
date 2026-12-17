import subprocess
import sys
from pathlib import Path

from sqlalchemy import inspect

from app.db import engine

REQUIRED_LEGACY_TABLES = {"devices", "profiles", "backups"}


def main() -> None:
    existing = set(inspect(engine).get_table_names())
    if "alembic_version" not in existing:
        application_tables = existing & REQUIRED_LEGACY_TABLES
        if application_tables and application_tables != REQUIRED_LEGACY_TABLES:
            missing = ", ".join(sorted(REQUIRED_LEGACY_TABLES - application_tables))
            raise RuntimeError(f"Refusing to baseline a partial legacy schema; missing tables: {missing}")
        if application_tables == REQUIRED_LEGACY_TABLES:
            subprocess.run([sys.executable, "-m", "alembic", "stamp", "0001_initial"], check=True)
    subprocess.run([sys.executable, "-m", "alembic", "upgrade", "head"], check=True)


if __name__ == "__main__":
    main()
