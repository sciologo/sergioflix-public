"""Entrega breve del destino entre dos aplicaciones de la misma TV en la LAN."""
import secrets
import time
from typing import Literal

from fastapi import Depends, HTTPException, Request, Response

from app.lan import lan_client
from app.observability import audit

Destination = Literal["home", "movie", "animation", "series", "ia"]
CORS = {"Access-Control-Allow-Origin": "*", "Access-Control-Allow-Methods": "POST",
        "Access-Control-Allow-Headers": "X-API-Key", "Access-Control-Max-Age": "3600"}


def register(app, authorized, key_header, key_file):
    # No se activa el módulo en instalaciones que no hayan preparado Órbita.
    if not key_file.is_file():
        return
    key = key_file.read_text(encoding="ascii").strip()
    if len(key) < 32:
        return
    pending = {}

    @app.options("/api/orbita/abrir/{destination}", name="orbita_preflight")
    async def preflight(destination: Destination):
        return Response(status_code=204, headers=CORS)

    @app.post("/api/orbita/abrir/{destination}", name="orbita_open")
    async def select(request: Request, destination: Destination, token=Depends(key_header)):
        # La clave del lanzador solo permite elegir una pantalla en la misma IP.
        if not request.client or not lan_client(request.client.host):
            raise HTTPException(403)
        if not token or not secrets.compare_digest(token.encode(), key.encode()):
            raise HTTPException(401)
        request.state.actor = "orbita"
        now = time.monotonic()
        for host, (expires, _) in list(pending.items()):
            if now >= expires:
                del pending[host]
        pending[request.client.host] = (now + 30, destination)
        audit("orbita_selected", "orbita", operation=destination)
        return Response(status_code=204, headers=CORS)

    @app.post("/api/orbita/recibir", name="orbita_receive")
    async def receive(request: Request, actor=Depends(authorized)):
        if not request.client or not lan_client(request.client.host):
            raise HTTPException(403)
        # Solo una lectura. Nunca se persisten selecciones tras reiniciar el servidor.
        item = pending.pop(request.client.host, None)
        if not item or time.monotonic() >= item[0]:
            return Response(status_code=204)
        audit("orbita_received", actor, operation=item[1])
        return {"destination": item[1]}

    @app.post("/api/orbita/visible/{destination}", name="orbita_visible")
    async def visible(destination: Destination, actor=Depends(authorized)):
        audit("orbita_visible", actor, operation=destination)
        return Response(status_code=204)
