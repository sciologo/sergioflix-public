"""El lanzador solo envía un destino efímero desde la misma TV."""
import secrets
from time import monotonic

from fastapi import FastAPI, HTTPException, Request
from fastapi.security import APIKeyHeader
from fastapi.testclient import TestClient

from app import orbita
from tizen.preparar_orbita import prepare


def test_orbita(tmp_path, monkeypatch):
    folder = tmp_path / "private/tizen-app/orbita"
    prepare(tmp_path, "192.168.1.10", folder)
    path = tmp_path / "private/orbita.key"
    key = path.read_text()
    assert key in (folder / "inicio.js").read_text(encoding="utf8")
    assert "192.168.1.10:8765" in (folder / "config.xml").read_text(encoding="utf8")
    app = FastAPI()
    now = monotonic()
    monkeypatch.setattr(orbita, "audit", lambda *a, **kw: None)
    tv_key = secrets.token_hex()

    async def auth(request: Request):
        if request.headers.get("X-API-Key") != tv_key:
            raise HTTPException(401)
        return "test-tv"

    orbita.register(app, auth, APIKeyHeader(name="X-API-Key", auto_error=False), path)
    client = TestClient(app, client=("192.168.1.20", 3333))
    other = TestClient(app, client=("192.168.1.21", 3334))
    write = {"X-API-Key": key}
    read = {"X-API-Key": tv_key}
    url = "/api/orbita/abrir/"
    get = "/api/orbita/recibir"
    assert client.options(url + "movie").headers["access-control-allow-headers"] == "X-API-Key"
    assert client.post(url + "movie", headers=read).status_code == 401
    assert client.post(url + "exit", headers=write).status_code == 422
    for name in ("home", "movie", "animation", "series", "ia"):
        assert client.post(url + name, headers=write).status_code == 204
        assert client.post(get, headers=write).status_code == 401
        assert other.post(get, headers=read).status_code == 204
        assert client.post(get, headers=read).json() == {"destination": name}
        assert client.post(get, headers=read).status_code == 204
        assert client.post("/api/orbita/visible/" + name, headers=read).status_code == 204
    client.post(url + "ia", headers=write)
    from types import SimpleNamespace
    monkeypatch.setattr(orbita, "time", SimpleNamespace(monotonic=lambda: now + 90))
    assert client.post(get, headers=read).status_code == 204
