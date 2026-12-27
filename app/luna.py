"""Una búsqueda de Luna para cada TV vinculada. Sin historial ni reenvíos."""
import asyncio
import ipaddress
import secrets
from dataclasses import dataclass, field

from fastapi import Depends, HTTPException, Request, Response
from pydantic import BaseModel, Field

from app.lan import lan_client
from app.observability import audit


class Search(BaseModel):
    prompt: str = Field(min_length=2, max_length=200)
    target: str = Field(max_length=15)


@dataclass
class Inbox:
    # Solo se comparte entre el teléfono y una TV durante esta sesión.
    ready: asyncio.Event = field(default_factory=asyncio.Event)
    received: asyncio.Event = field(default_factory=asyncio.Event)
    pending: dict | None = None
    listener: int = 0


def register(app, authorized, target_file):
    # El servidor doméstico comparte un bucle para HTTPS (móvil) y HTTP (Tizen).
    if not target_file.is_file():
        return
    # Una IPv4 por línea. El archivo original de una sola TV sigue siendo válido.
    inboxes = {}
    for line in target_file.read_text(encoding="ascii").splitlines():
        if not line.strip():
            continue
        try:
            ip = str(ipaddress.IPv4Address(line.strip()))
        except ValueError:
            continue
        if lan_client(ip):
            inboxes[ip] = Inbox()
    if not inboxes:
        return

    def tv_inbox(request: Request):
        if not request.client or request.client.host not in inboxes:
            raise HTTPException(403)
        return inboxes[request.client.host]

    @app.post("/api/luna/buscar", name="luna_search")
    async def send(data: Search, request: Request, actor=Depends(authorized)):
        if request.url.scheme != "https" or not request.client or not lan_client(request.client.host):
            raise HTTPException(403)
        if data.target not in inboxes or len(data.prompt.strip()) < 2:
            raise HTTPException(422)
        box = inboxes[data.target]
        if box.pending:
            raise HTTPException(409)
        box.received.clear()
        box.pending = {"id": secrets.token_hex(16), "prompt": data.prompt.strip()}
        box.ready.set()
        audit("luna_search", actor)
        try:
            await asyncio.wait_for(box.received.wait(), timeout=20)
            return Response(status_code=204)
        except asyncio.TimeoutError:
            raise HTTPException(504) from None
        finally:
            box.ready.clear()
            box.pending = None

    @app.post("/api/luna/recibir", name="luna_receive")
    async def receive(request: Request, actor=Depends(authorized)):
        box = tv_inbox(request)
        # Al volver de YouTube, Tizen abre una nueva espera. La petición
        # abortada puede seguir viva en ASGI hasta agotar su tiempo.
        box.listener += 1
        current = box.listener
        try:
            await asyncio.wait_for(box.ready.wait(), timeout=24)
        except asyncio.TimeoutError:
            return Response(status_code=204)
        disconnected = await request.is_disconnected()
        if disconnected or current != box.listener or not box.ready.is_set() or not box.pending:
            return Response(status_code=204)
        box.ready.clear()
        return box.pending

    @app.post("/api/luna/confirmar/{ticket}", name="luna_confirm")
    async def confirm(ticket: str, request: Request, actor=Depends(authorized)):
        box = tv_inbox(request)
        if not box.pending or box.ready.is_set() or ticket != box.pending["id"] or box.received.is_set():
            raise HTTPException(409)
        box.received.set()
        audit("luna_received", actor)
        return Response(status_code=204)
