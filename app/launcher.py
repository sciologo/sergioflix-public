"""Lanzador para este PC. Reutiliza el servicio existente y abre el panel autenticado."""
import subprocess
import sys
import time
import webbrowser
from pathlib import Path

from app.settings import ROOT,Settings
from app.storage import Store
from app.admin_session import AdminSession
from app.supervisor import healthy, STARTUP_TIMEOUT

TASK_NAME = "SergioFlix"


def startup_message():
    """Mostrar la etapa pendiente incluso cuando la API todavía no puede responder."""
    import json
    try:
        with (ROOT/'logs'/'supervisor.jsonl').open('rb') as log:
            log.seek(max(0, log.seek(0, 2)-4096))
            record=json.loads(log.read().splitlines()[-1])
        messages={
            'docker_engine':'Docker Desktop no responde. Ábrelo y espera a que arranque el motor.',
            'postgres_start':'Docker responde, pero el contenedor de PostgreSQL no arrancó.',
            'postgres_ready':'PostgreSQL todavía no acepta conexiones.',
            'migrate':'La preparación de la base de datos no terminó. Revisa logs/server.log.',
        }
        if record.get('event')=='setup_failed':
            return messages[record['operation']]
    except (OSError, ValueError, KeyError, IndexError):
        pass
    return 'La API de SergioFlix no respondió. Revisa logs/supervisor.jsonl y logs/server.log.'


def main():
    flags=subprocess.CREATE_NO_WINDOW if sys.platform=='win32' else 0
    if not healthy():
        print('Iniciando el servicio vigilado de la videoteca…',flush=True)
        scheduled = False
        if sys.platform == 'win32':
            query = subprocess.run(['schtasks','/Query','/TN',TASK_NAME],creationflags=flags,capture_output=True)
            if query.returncode == 0:
                scheduled = subprocess.run(['schtasks','/Run','/TN',TASK_NAME],creationflags=flags,capture_output=True).returncode == 0
        if not scheduled:
            # Respaldo para una instalación que todavía no ejecutó el acceso de inicio
            # automático. El supervisor sigue siendo uno solo gracias a su mutex.
            subprocess.Popen([sys.executable,'-m','app.supervisor'],cwd=ROOT,
                stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,stdin=subprocess.DEVNULL,creationflags=flags)
        deadline=time.monotonic()+STARTUP_TIMEOUT
        while time.monotonic()<deadline:
            if healthy():break
            time.sleep(.5)
        if not healthy(): raise SystemExit(startup_message())
    if '--no-browser' not in sys.argv:
        token=AdminSession(Store(Settings())).issue()
        webbrowser.open('http://127.0.0.1:8765/#access='+token)
    print('Aplicación disponible. Mantén el PC y Docker Desktop encendidos.')


if __name__=='__main__': main()
