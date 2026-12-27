"""Solo se aceptan televisores configurados por el dueño del PC."""
import logging
import time
from ipaddress import IPv4Address, ip_network
from pathlib import Path
from urllib.parse import quote

import httpx
from samsungtvws import SamsungTVWS

from . import TVError
from .keyboard import sequence

PRIVATE = Path(__file__).resolve().parents[1] / "private" / "luna"
YOUTUBE = "111299001912"
# La biblioteca puede registrar el token y el contenido de los comandos.
logging.getLogger("samsungtvws").setLevel(logging.CRITICAL)
logging.getLogger("websocket").setLevel(logging.CRITICAL)
KEYS = {"izquierda": "KEY_LEFT", "arriba": "KEY_UP", "abajo": "KEY_DOWN",
        "derecha": "KEY_RIGHT", "aceptar": "KEY_ENTER", "volver": "KEY_RETURN"}


def lan(value):
    address = IPv4Address(value)
    if not any(address in ip_network(net) for net in ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")):
        raise ValueError("Se requiere una IPv4 de la red local")
    return str(address)


def query(text):
    text = " ".join(text.split())
    if not 1 <= len(text) <= 160 or not text.isprintable():
        raise TVError("Usa entre 1 y 160 caracteres visibles.")
    return text


class TV:
    def __init__(self, ip, model, steps=None, delay=2.5, keyboard=False, interval=0.28):
        self.ip = lan(ip)
        self.model = model
        self.keyboard = keyboard
        self.interval = float(interval)
        if not 0.12 <= self.interval <= 0.8:
            raise ValueError("Intervalo de teclado no válido.")
        self.steps = steps or ["izquierda", "arriba", "arriba", "arriba", "abajo", "aceptar"]
        self.delay = float(delay)
        if not model or not 0 <= self.delay <= 12 or len(self.steps) > 18 or any(k not in KEYS for k in self.steps):
            raise ValueError("Revisa modelo, pasos y demora en la configuración.")

    def read(self, path=""):
        try:
            with httpx.Client(timeout=2, trust_env=False) as client:
                response = client.get(f"http://{self.ip}:8001/api/v2/{path}")
                response.raise_for_status()
                data = response.json()
                if isinstance(data, dict):
                    return data
        except (httpx.HTTPError, ValueError):
            pass
        raise TVError("La TV o YouTube no responde. Revisa encendido y red.")

    def status(self):
        device = self.read().get("device", {})
        if device.get("modelName") != self.model:
            raise TVError("El modelo no coincide. Revisa la dirección configurada.")
        app = self.read("applications/" + YOUTUBE)
        if app.get("name") != "YouTube":
            raise TVError("No se identificó YouTube en esta TV.")
        return app

    def wait_visible(self):
        for _ in range(12):
            time.sleep(0.5)
            if self.read("applications/" + YOUTUBE).get("visible") is True:
                return
        raise TVError("YouTube no quedó en primer plano. Se canceló el envío.")

    def execute(self, action, text="", mode="normal", cancel=None):
        def check_cancelled():
            if cancel is not None and cancel.is_set():
                raise TVError("Envío detenido. Revisa el foco antes de repetir.")

        keys = []
        if action == "buscar":
            text = query(text)
            if self.keyboard and mode in ("normal", "campo", "borrar", "resultados"):
                repeat = mode in ("borrar", "resultados")
                keys = sequence(text, from_bottom=repeat)
                if repeat:
                    start = ["volver", "aceptar"] if mode == "resultados" else []
                    keys = start + ["izquierda", "arriba"] + keys
        visible = self.status().get("visible") is True
        if action == "estado":
            return "YouTube en pantalla." if visible else "TV disponible. YouTube en segundo plano o cerrado."
        if action in KEYS or (action == "buscar" and mode in ("campo", "borrar", "resultados")):
            if not visible:
                raise TVError("Primero abre YouTube.")
        try:
            with SamsungTVWS(host=self.ip, port=8002, name="Luna Remote",
                             token_file=str(PRIVATE / (self.ip + ".token")),
                             timeout=25, key_press_delay=0.32) as remote:
                remote.open()
                if action == "vincular":
                    return "Conexión Samsung autorizada."
                if action in KEYS:
                    remote.send_key(KEYS[action])
                    return "Pulsación enviada."
                if action == "buscar" and mode == "enlace":
                    # Prueba de metaTag. El firmware puede ignorar la ruta.
                    remote.run_app(YOUTUBE, meta_tag="https://www.youtube.com/tv#/search?query=" + quote(text, safe=""))
                    self.wait_visible()
                    return "Enlace enviado. Comprueba los resultados en la TV."
                if not visible:
                    remote.run_app(YOUTUBE)
                    self.wait_visible()
                    time.sleep(self.delay)
                if action == "abrir":
                    return "YouTube está en pantalla."
                if action != "buscar":
                    raise TVError("Acción desconocida.")
                # La API Samsung informa la app visible, pero no el foco interno.
                if mode == "normal":
                    for key in self.steps:
                        check_cancelled()
                        remote.send_key(KEYS[key])
                    time.sleep(0.6)
                if self.status().get("visible") is not True:
                    raise TVError("YouTube perdió el foco. Búsqueda cancelada.")
                if keys:
                    for index, key in enumerate(keys):
                        check_cancelled()
                        # Verificar con más frecuencia al confirmar. Un anuncio interno
                        # no cambia "visible", por eso también existe Detener envío.
                        if index and (index % 6 == 0 or key == "aceptar"):
                            if self.read("applications/" + YOUTUBE).get("visible") is not True:
                                raise TVError("Se cerró YouTube. Envío interrumpido.")
                            check_cancelled()
                        # Volver y borrar implican transiciones de pantalla.
                        delay = 0.72 if key in ("aceptar", "volver") else self.interval
                        remote.send_key(KEYS[key], key_press_delay=delay)
                else:
                    check_cancelled()
                    remote.send_text(text)
                    remote.end_text()
                    remote.send_key("KEY_ENTER")
                return "Consulta enviada. Comprueba los resultados en la TV."
        except TVError:
            raise
        except Exception as exc:
            logging.warning("Samsung: %s", type(exc).__name__)
            raise TVError("Sin conexión de mando. Acepta Luna Remote en el televisor y vuelve a vincular.") from None
