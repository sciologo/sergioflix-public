"""Servicio HTTPS independiente, un PIN de un uso por arranque."""
import hashlib
import logging
import secrets
import time
from pathlib import Path
from threading import Event, Lock
from typing import Literal

import httpx
from fastapi import Depends, FastAPI, Header, HTTPException
from fastapi.exceptions import RequestValidationError
from fastapi.responses import FileResponse, JSONResponse
from pydantic import BaseModel, ConfigDict, Field, SecretStr

from .tv import PRIVATE, TVError, query

WEB = Path(__file__).parent / "web"
LOG = logging.getLogger("luna")


class Command(BaseModel):
    model_config = ConfigDict(extra="forbid")
    tv: str = Field(max_length=50)
    action: Literal["estado", "vincular", "abrir", "buscar", "izquierda", "derecha",
                    "arriba", "abajo", "aceptar", "volver", "interpretar", "detener"]
    text: str = Field(default="", max_length=160)
    mode: Literal["normal", "campo", "enlace", "borrar", "resultados"] = "normal"


class Pair(BaseModel):
    pin: SecretStr


def interpret(text, key, model):
    # El modelo solo propone texto. Nunca decide qué comandos ejecutar.
    try:
        with httpx.Client(timeout=25, trust_env=False) as client:
            response = client.post("https://api.openai.com/v1/responses",
                headers={"Authorization": "Bearer " + key}, json={
                    "model": model, "store": False, "input": query(text),
                    "instructions": "Convierte la petición en una búsqueda breve de YouTube. "
                                    "Devuelve solo la consulta en una línea, máximo 160 caracteres.",
                    "max_output_tokens": 400,
                })
            response.raise_for_status()
            value = next(c["text"] for item in response.json()["output"] if item["type"] == "message"
                         for c in item["content"] if c["type"] == "output_text")
            return query(value)
    except (httpx.HTTPError, ValueError, KeyError, TypeError, StopIteration):
        raise TVError("Luna no pudo interpretar. Puedes buscar el texto literal.") from None


def create_app(tvs, pin, directory=PRIVATE, ai_key="", model=""):
    app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
    expires = time.monotonic() + 600
    attempts = 5
    lock = Lock()
    busy = {name: Lock() for name in tvs}
    cancel = {name: Event() for name in tvs}
    keys = directory / "devices.txt"
    devices = set(keys.read_text().splitlines()) if keys.exists() else set()

    @app.middleware("http")
    async def protect(request, call_next):
        response = await call_next(request)
        response.headers["Cache-Control"] = "no-store"
        response.headers["Content-Security-Policy"] = (
            "default-src 'self'; object-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
        response.headers["X-Content-Type-Options"] = "nosniff"
        return response

    @app.exception_handler(RequestValidationError)
    async def invalid(request, exc):
        return JSONResponse({"detail": "Petición no válida."}, status_code=422)

    @app.get("/")
    def index():
        return FileResponse(WEB / "index.html")

    @app.get("/ui/{file}")
    def asset(file: Literal["app.js", "style.css"]):
        return FileResponse(WEB / file, media_type="text/javascript" if file.endswith(".js") else "text/css")

    @app.post("/pair")
    def pair(body: Pair):
        nonlocal attempts
        with lock:
            if not attempts or time.monotonic() >= expires:
                raise HTTPException(403, "Código agotado. Reinicia Luna en el PC.")
            attempts -= 1
            if not secrets.compare_digest(body.pin.get_secret_value().encode(), pin.encode()):
                LOG.warning("PIN rechazado")
                raise HTTPException(403, "Código incorrecto.")
            attempts = 0
            token = secrets.token_urlsafe(32)
            digest = hashlib.sha256(token.encode()).hexdigest()
            with keys.open("a", encoding="ascii") as output:
                output.write(digest + "\n")
            devices.add(digest)
            LOG.info("Alta dispositivo=%s", digest[:10])
            return {"key": token}

    def authorized(x_api_key: str = Header(default="")):
        digest = hashlib.sha256(x_api_key.encode()).hexdigest()
        if digest not in devices:
            LOG.warning("Acceso rechazado")
            raise HTTPException(401, "Vuelve a conectar el celular.")
        return digest[:10]

    @app.get("/devices")
    def list_tvs(actor=Depends(authorized)):
        LOG.info("Listado dispositivo=%s", actor)
        return {"tvs": list(tvs), "ai": bool(ai_key and model)}

    @app.post("/command")
    def command(body: Command, actor=Depends(authorized)):
        if body.tv not in tvs:
            raise HTTPException(404, "Televisor desconocido.")
        LOG.info("dispositivo=%s tv=%s acción=%s modo=%s", actor, body.tv, body.action, body.mode)
        if body.action == "detener":
            cancel[body.tv].set()
            return {"message": "Detención solicitada."}
        if not busy[body.tv].acquire(blocking=False):
            raise HTTPException(409, "Hay otra operación en curso.")
        try:
            cancel[body.tv].clear()
            if body.action == "interpretar":
                if not ai_key or not model:
                    raise HTTPException(409, "Asistente sin configurar.")
                return {"suggestion": interpret(body.text, ai_key, model)}
            unit = tvs[body.tv]
            message = unit.execute(body.action, body.text, body.mode, cancel[body.tv])
            LOG.info("Enviado dispositivo=%s acción=%s", actor, body.action)
            if body.action == "buscar" and unit.keyboard is True and body.mode != "enlace":
                return {"message": message, "next": "resultados"}
            return {"message": message}
        except TVError as exc:
            LOG.warning("Operación fallida dispositivo=%s acción=%s", actor, body.action)
            raise HTTPException(502, str(exc)) from None
        finally:
            busy[body.tv].release()

    return app
