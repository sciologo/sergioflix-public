"""Abre SergioFlix una vez al volver la TV a la red. Ejecutar en el PC del servidor."""
from contextlib import closing
from hashlib import sha256
from http.client import HTTPConnection, HTTPException
from ipaddress import IPv4Address
import json
import logging
from logging.handlers import RotatingFileHandler
from pathlib import Path
import time

APP_ID = "SergioFlx1.SergioFlix"
BASE = "/api/v2/"
APP = BASE + "applications/" + APP_ID
ROOT = Path(__file__).resolve().parent


def request(ip, path, method="GET"):
    # Conexión directa, sin proxy ni redirecciones a otros dispositivos.
    conn = HTTPConnection(ip, 8001, timeout=2)
    try:
        conn.request(method, path, body=b"" if method == "POST" else None,
                     headers={"Content-Type": "text/plain"})
        response = conn.getresponse()
        if response.status != 200:
            raise OSError("Respuesta HTTP inesperada")
        if method == "GET":
            data = json.loads(response.read(65536))
            if not isinstance(data, dict):
                raise ValueError("Respuesta no válida")
            return data
    finally:
        conn.close()


class Wake:
    def __init__(self):
        self.reset()

    def reset(self):
        self.offline = None
        self.deadline = 0
        self.last = 0

    def update(self, online, now):
        # Una suspensión del PC no demuestra que se haya apagado la TV.
        if now - self.last > 10:
            self.offline = None
            self.deadline = 0
        self.last = now
        if not online:
            if self.offline is None:
                self.offline = now
            return False
        if self.offline is not None and now - self.offline >= 12:
            self.deadline = now + 15
            logging.info("Televisor de nuevo disponible")
        self.offline = None
        if now >= self.deadline:
            self.deadline = 0
        return bool(self.deadline)


def tick(state, ip, fingerprint):
    try:
        device = request(ip, BASE)["device"]
        identity = sha256(device["duid"].encode()).hexdigest()
    except (OSError, HTTPException, ValueError, KeyError, TypeError, AttributeError):
        state.update(False, time.monotonic())
        return
    if identity != fingerprint:
        state.reset()
        return
    if not state.update(True, time.monotonic()):
        return
    try:
        app = request(ip, APP)
        if app.get("id") != APP_ID or type(app.get("visible")) is not bool:
            return
        if app["visible"]:
            state.deadline = 0
            logging.info("SergioFlix ya estaba visible")
            return
        # No traer al frente una app que no pueda cargar la videoteca.
        with closing(HTTPConnection("127.0.0.1", 8765, timeout=2)) as server:
            server.request("GET", "/tv/ping.png")
            if server.getresponse().status != 200:
                return
        # Si la respuesta se pierde, evitar un segundo cambio de pantalla.
        state.deadline = 0
        request(ip, APP, "POST")
        logging.info("El televisor aceptó la apertura de SergioFlix")
    except (OSError, HTTPException, ValueError):
        logging.info("Inicio pendiente" if state.deadline else "Apertura sin confirmar")


if __name__ == "__main__":
    import msvcrt

    # Impedir que dos accesos al iniciador dupliquen las órdenes a la TV.
    lock = (ROOT / "inicio.lock").open("a+b")
    try:
        msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
    except OSError:
        raise SystemExit(0)
    config = json.loads((ROOT / "tv.json").read_text(encoding="utf-8-sig"))
    address = IPv4Address(config["ip"])
    if not address.is_private or address.is_loopback or address.is_unspecified:
        raise ValueError("Se necesita la IPv4 LAN de la TV")
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s",
                        handlers=[RotatingFileHandler(ROOT / "inicio.log", maxBytes=64000,
                                                      backupCount=1, encoding="utf8")])
    state = Wake()
    logging.info("Supervisión iniciada")
    while (ROOT / "tv.json").exists() and not (ROOT / "pausa").exists():
        tick(state, str(address), config["fingerprint"])
        time.sleep(2 if state.offline is not None or state.deadline else 5)
