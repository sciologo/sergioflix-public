"""Arranque de aplicaciones locales ya instaladas. Sin crear ni migrar bases."""
import json
import os
from pathlib import Path
import socket
import subprocess as sp
import threading
import time
from urllib.request import build_opener, ProxyHandler

DATA = Path(os.environ["LOCALAPPDATA"]) / "PanelSergioFlix"
CONFIG = DATA / "apps.json"
LOCK = threading.Lock()
HIDDEN = dict(creationflags=sp.CREATE_NO_WINDOW, stdout=sp.DEVNULL, stderr=sp.DEVNULL)
HTTP = build_opener(ProxyHandler({}))


def wait_for(test, seconds, error):
    deadline = time.monotonic() + seconds
    while not test():
        if time.monotonic() >= deadline:
            raise RuntimeError(error)
        time.sleep(1)


def database(container):
    def docker(*args):
        try:
            return sp.run(["docker.exe", "--context", "desktop-linux", *args],
                          timeout=6, **HIDDEN).returncode == 0
        except sp.TimeoutExpired:
            return False

    # Ambos botones comparten Docker Desktop, incluso en un arranque en frío.
    with LOCK:
        if not docker("ps"):
            os.startfile(Path(os.environ["ProgramFiles"]) / "Docker/Docker/Docker Desktop.exe")
            wait_for(lambda: docker("ps"), 240, "Docker Desktop no responde.")
        def available():
            return docker("exec", container, "pg_isready", "-q")
        if not available():
            docker("start", container)
            wait_for(available, 60, "PostgreSQL no está disponible.")


def launch(name, progress):
    app = json.loads(CONFIG.read_text(encoding="utf-8-sig"))[name]
    host, port = app["host"], app["port"]
    if host not in ("127.0.0.1", "127.0.0.2"):
        raise RuntimeError("Se requiere una dirección local.")
    url = f"http://{host}:{port}/"

    def ready():
        try:
            with HTTP.open(url + "api/v1/health/ready", timeout=2) as response:
                result = json.load(response)
                if app.get("worker"):
                    return result.get("status") == "ready"
                return result.get("status") == "ok" and result.get("database") == "available"
        except (OSError, ValueError):
            return False

    if ready():
        return url
    progress("Base de datos…")
    database(app["db"])
    progress("Iniciando…")
    folder = Path(app["root"])
    cmd = ["powershell.exe", "-NoProfile", "-NonInteractive", "-File", folder / app["script"]]
    # Un servidor en proceso de arranque puede tener ya el puerto reservado.
    with socket.socket() as sock:
        occupied = sock.connect_ex((host, port)) == 0
    if not occupied:
        if app.get("worker"):
            server = sp.Popen(cmd + ["Serve"], cwd=folder, **HIDDEN)
            def started():
                if server.poll() is not None:
                    raise RuntimeError("El servidor local terminó durante el inicio.")
                return ready()
            wait_for(started, 90, "El servidor no respondió.")
            worker = sp.Popen(cmd + ["Worker"], cwd=folder, **HIDDEN)
            time.sleep(2)
            if worker.poll() is not None:
                raise RuntimeError("No se pudo iniciar el proceso de tareas.")
        else:
            sp.run(cmd, cwd=folder, check=True, timeout=150, **HIDDEN)
    wait_for(ready, 60, f"La aplicación no está lista en el puerto {port}.")
    return url

