"""El envío requiere confirmación de la TV y nunca cae en otra pantalla."""
import asyncio

import httpx
from fastapi import FastAPI, Header, HTTPException

from app import luna


def test_luna_delivery(tmp_path, monkeypatch):
    app = FastAPI()
    target = tmp_path / "tv.ip"
    target.write_text("192.168.0.100")
    body = {"target": target.read_text(), "prompt": "Cine chileno"}
    monkeypatch.setattr(luna, "audit", lambda *args: None)

    async def authorized(x_api_key: str = Header("")):
        if x_api_key != "valid":
            raise HTTPException(401)
        return "device:test"

    luna.register(app, authorized, target)

    def client(ip):
        transport = httpx.ASGITransport(app=app, client=(ip, 1234))
        return httpx.AsyncClient(transport=transport, base_url="https://local/api/luna/",
                                 headers={"X-API-Key": "valid"})

    async def exercise():
        async with client("192.168.0.9") as mobile, client(body["target"]) as tv:
            assert (await mobile.post("recibir")).status_code == 403
            assert (await mobile.post("buscar", json=body, headers={"X-API-Key": ""})).status_code == 401
            assert (await mobile.post("buscar", json=dict(body, target="192.168.0.2"))).status_code == 422
            assert (await mobile.post("buscar", json=dict(body, prompt="   "))).status_code == 422
            # Una espera anterior en segundo plano no puede robar la consulta.
            stale = asyncio.create_task(tv.post("recibir"))
            await asyncio.sleep(.01)
            visible = asyncio.create_task(tv.post("recibir"))
            await asyncio.sleep(.01)
            task = asyncio.create_task(mobile.post("buscar", json=body))
            delivery = (await asyncio.wait_for(visible, 2)).json()
            assert (await stale).status_code == 204
            assert delivery["prompt"] == body["prompt"] and not task.done()
            assert (await mobile.post("buscar", json=body)).status_code == 409
            confirm = "confirmar/" + delivery["id"]
            assert (await mobile.post(confirm)).status_code == 403
            assert (await tv.post("confirmar/otro")).status_code == 409
            assert (await tv.post(confirm)).status_code == 204
            assert (await task).status_code == 204
            assert (await tv.post(confirm)).status_code == 409

            # Si se interrumpe el envío no queda texto pendiente para otra sesión.
            task = asyncio.create_task(mobile.post("buscar", json=body))
            await asyncio.sleep(.01)
            task.cancel()
            await asyncio.gather(task, return_exceptions=True)
            try:
                await asyncio.wait_for(tv.post("recibir"), .05)
            except asyncio.TimeoutError:
                return
            raise AssertionError("Se volvió a entregar la consulta")

    asyncio.run(exercise())


def test_two_tvs_are_independent(tmp_path, monkeypatch):
    app = FastAPI()
    target = tmp_path / "tv.ip"
    first, second = "192.168.0.100", "192.168.0.101"
    target.write_text(first + "\n\n" + second + "\n")
    monkeypatch.setattr(luna, "audit", lambda *args: None)

    async def authorized():
        return "device:test"

    luna.register(app, authorized, target)

    def client(ip):
        transport = httpx.ASGITransport(app=app, client=(ip, 1234))
        return httpx.AsyncClient(transport=transport, base_url="https://local/api/luna/")

    async def exercise():
        async with client("192.168.0.9") as mobile, client(first) as tv1, client(second) as tv2:
            task1 = asyncio.create_task(mobile.post("buscar", json={"target": first, "prompt": "Cine"}))
            task2 = asyncio.create_task(mobile.post("buscar", json={"target": second, "prompt": "Series"}))
            b = (await tv2.post("recibir")).json()
            a = (await tv1.post("recibir")).json()
            assert (a["prompt"], b["prompt"]) == ("Cine", "Series")
            assert (await tv2.post("confirmar/" + a["id"])).status_code == 409
            assert (await tv1.post("confirmar/" + a["id"])).status_code == 204
            assert (await task1).status_code == 204 and not task2.done()
            assert (await tv2.post("confirmar/" + b["id"])).status_code == 204
            assert (await task2).status_code == 204

    asyncio.run(asyncio.wait_for(exercise(), timeout=4))
