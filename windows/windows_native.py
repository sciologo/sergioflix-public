"""Preparación de una instalación nueva. Nunca sustituye una base existente."""
import secrets
import subprocess
import sys
from pathlib import Path

import psycopg
from psycopg import sql
from psycopg.conninfo import conninfo_to_dict
from app.settings import ROOT, Settings

data = ROOT / "private" / "postgres17"


def initialize():
    from app.manage import initialize as configure, migrate
    from app.postgres_start import ensure_native

    env = ROOT / ".env"
    if env.exists() or data.exists():
        raise RuntimeError("La configuración ya existe")
    pg = Path("C:/Program Files/PostgreSQL/17/bin")
    data.parent.mkdir(exist_ok=True)
    configure()
    env.write_text(env.read_text(encoding="utf8").replace(":55439/", ":55440/")
                   + "VIDEO_PG_BIN=" + pg.as_posix() + "\n", encoding="utf8")
    password = ROOT / "private" / "pg-admin"
    with password.open("x") as f:
        f.write(secrets.token_urlsafe(36))
    subprocess.run([pg / "initdb.exe", "-D", data, "-U", "postgres",
                    "--pwfile=" + str(password), "-A", "scram-sha-256",
                    "-E", "UTF8", "--locale=C", "--locale-provider=icu",
                    "--icu-locale=en-US"], check=True)
    with (data / "postgresql.conf").open("a") as f:
        f.write("\nlisten_addresses='127.0.0.1'\nport=55440\nshared_buffers='64MB'\n")
    subprocess.run([pg / "pg_ctl.exe", "-D", data, "-l", data / "startup.log",
                    "-w", "start"], check=True)
    settings = Settings()
    params = conninfo_to_dict(settings.database_url.get_secret_value())
    with psycopg.connect(host="127.0.0.1", port=55440, user="postgres",
                         password=password.read_text(), autocommit=True) as db:
        db.execute(sql.SQL("CREATE ROLE android_video LOGIN PASSWORD {}").format(
            sql.Literal(params["password"])))
        db.execute("GRANT pg_read_all_settings TO android_video")
        db.execute("CREATE DATABASE android_video OWNER android_video")
    migrate()


def stop():
    settings = Settings()
    if settings.pg_bin and (data / "postmaster.pid").exists():
        subprocess.run([Path(settings.pg_bin) / "pg_ctl.exe", "-D", data,
                        "-m", "fast", "-w", "stop"], check=True)


if __name__ == "__main__":
    if sys.argv[1:] == ["init"]:
        initialize()
    elif sys.argv[1:] == ["stop"]:
        stop()
    else:
        sys.exit(2)
