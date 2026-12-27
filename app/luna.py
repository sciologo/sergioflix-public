"""Una búsqueda de Luna para la TV vinculada. Sin historial ni reenvíos."""
import asyncio
import ipaddress
import secrets

from fastapi import Depends, HTTPException, Request, Response
from pydantic import BaseModel, Field

from app.lan import lan_client
from app.observability import audit


class Search(BaseModel):
    prompt: str = Field(min_length=2, max_length=200)
    target: str = Field(max_length=15)


def register(app, authorized, target_file):
    # El servidor doméstico comparte un bucle para HTTPS (móvil) y HTTP (Tizen).
    if not target_file.is_file():
        return
    target = str(ipaddress.IPv4Address(target_file.read_text(encoding="ascii").strip()))
    if not lan_client(target):
        return
    ready = asyncio.Event()
    received = asyncio.Event()
    pending = None
    listener = 0

    def check_tv(request: Request):
        if not request.client or request.client.host != target:
            raise HTTPException(403)

    @app.post("/api/luna/buscar", name="luna_search")
    async def send(data: Search, request: Request, actor=Depends(authorized)):
        nonlocal pending
        if request.url.scheme != "https" or not request.client or not lan_client(request.client.host):
            raise HTTPException(403)
        if data.target != target or len(data.prompt.strip()) < 2:
            raise HTTPException(422)
        if pending:
            raise HTTPException(409)
        received.clear()
        pending = {"id": secrets.token_hex(16), "prompt": data.prompt.strip()}
        ready.set()
        audit("luna_search", actor)
        try:
            await asyncio.wait_for(received.wait(), timeout=20)
            return Response(status_code=204)
        except asyncio.TimeoutError:
            raise HTTPException(504) from None
        finally:
            ready.clear()
            pending = None

    @app.post("/api/luna/recibir", name="luna_receive")
    async def receive(request: Request, actor=Depends(authorized)):
        nonlocal listener
        check_tv(request)
        # Al volver de YouTube, Tizen abre una nueva espera. La petición
        # abortada puede seguir viva en ASGI hasta agotar su tiempo.
        listener += 1
        current = listener
        try:
            await asyncio.wait_for(ready.wait(), timeout=24)
        except asyncio.TimeoutError:
            return Response(status_code=204)
        disconnected = await request.is_disconnected()
        if disconnected or current != listener or not ready.is_set() or not pending:
            return Response(status_code=204)
        ready.clear()
        return pending

    @app.post("/api/luna/confirmar/{ticket}", name="luna_confirm")
    async def confirm(ticket: str, request: Request, actor=Depends(authorized)):
        check_tv(request)
        if not pending or ready.is_set() or ticket != pending["id"] or received.is_set():
            raise HTTPException(409)
        received.set()
        audit("luna_received", actor)
        return Response(status_code=204)
