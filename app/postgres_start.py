"""Arranque local sin depender del motor de Docker."""
import subprocess
from pathlib import Path

import psycopg
from psycopg.conninfo import conninfo_to_dict

from app.settings import ROOT, Settings


def ensure_native(settings, run, log):
    # Nunca inicializar ni sustituir una biblioteca desde el supervisor.
    data = ROOT / "private" / "postgres17"
    ctl = Path(settings.pg_bin) / "pg_ctl.exe"
    url = settings.database_url.get_secret_value()
    try:
        params = conninfo_to_dict(url)
        if params.get("host") != "127.0.0.1" or params.get("port") != "55440":
            return 1
        if not (data / "PG_VERSION").is_file():
            return 1
        base = [str(ctl), "-D", str(data)]
        status = run(base + ["status"], subprocess.DEVNULL)
        if status == 3:
            # Un log separado evita que postgres retenga el archivo del supervisor.
            if run(base + ["-l", str(data / "startup.log"), "-w", "start"], log):
                return 1
        elif status:
            return 1
        with psycopg.connect(url, connect_timeout=5) as db:
            # Rechazar un servidor ajeno si el puerto estuviera ocupado.
            actual = db.execute("SHOW data_directory").fetchone()[0]
            return int(not data.samefile(actual))
    except (OSError, psycopg.Error):
        return 1


if __name__ == "__main__":
    import sys

    def run(args, log):
        try:
            return subprocess.run(args, stdout=log, stderr=log, timeout=75).returncode
        except (OSError, subprocess.TimeoutExpired):
            return 1

    settings = Settings()
    if settings.pg_bin:
        sys.exit(ensure_native(settings, run, sys.stderr))
    sys.exit(run(["docker", "compose", "up", "-d", "--wait"], sys.stderr))
