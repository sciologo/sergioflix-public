"""Pruebas aisladas. Ninguna necesita LAN, claves privadas o un televisor."""
from unittest.mock import ANY, MagicMock, call

import pytest
from fastapi.testclient import TestClient

pytest.importorskip("samsungtvws", reason="Instala luna_remote/requirements.txt para probar el mando")
from luna_remote import tv, server


@pytest.fixture
def device(monkeypatch):
    unit = tv.TV("192.168.1.23", "demo")
    remote = MagicMock()
    monkeypatch.setattr(tv, "SamsungTVWS", lambda **kwargs: remote)
    remote.__enter__.return_value = remote
    monkeypatch.setattr(tv.time, "sleep", lambda seconds: None)
    return unit, remote


def test_open_then_type_unicode(device):
    unit, remote = device
    unit.status = MagicMock(side_effect=[{"visible": False}, {"visible": True}])
    unit.read = MagicMock(side_effect=[{"visible": False}, {"visible": True}])
    unit.execute("buscar", "  música  para niños 2026 ")
    assert remote.method_calls == [
        call.open(), call.run_app(tv.YOUTUBE), call.send_key("KEY_LEFT"),
        call.send_key("KEY_UP"), call.send_key("KEY_UP"), call.send_key("KEY_UP"),
        call.send_key("KEY_DOWN"), call.send_key("KEY_ENTER"),
        call.send_text("música para niños 2026"), call.end_text(), call.send_key("KEY_ENTER")
    ]


@pytest.mark.parametrize("text", ["queen", "pink floyd", "música chilena", "niños y educación",
                                  "historia de chile 1973", "documentales sobre el universo en español"])
def test_focused(device, text):
    unit, remote = device
    unit.status = lambda: {"visible": True}
    unit.execute("buscar", text, "campo")
    remote.run_app.assert_not_called()
    remote.send_text.assert_called_once_with(text)
    remote.send_key.assert_called_once_with("KEY_ENTER")


def test_link(device):
    unit, remote = device
    unit.status = lambda: {"visible": True}
    unit.read = lambda path: {"visible": True}
    unit.execute("buscar", "té & café", "enlace")
    assert remote.run_app.call_args.kwargs["meta_tag"].endswith("t%C3%A9%20%26%20caf%C3%A9")
    remote.send_text.assert_not_called()


def test_no_focus_no_commands(device):
    unit, remote = device
    unit.status = lambda: {"visible": False}
    unit.read = lambda path: {"visible": False}
    for action in ["buscar", "aceptar"]:
        with pytest.raises(tv.TVError):
            unit.execute(action, "queen")
    remote.send_text.assert_not_called()
    remote.send_key.assert_not_called()


def test_lost_focus(device):
    unit, remote = device
    unit.status = MagicMock(side_effect=[{"visible": True}, {"visible": False}])
    with pytest.raises(tv.TVError):
        unit.execute("buscar", "queen", "campo")
    remote.send_text.assert_not_called()


def test_wrong_model_and_public_ip(device):
    unit, remote = device
    unit.read = lambda path="": {"device": {"modelName": "otro"}}
    with pytest.raises(tv.TVError):
        unit.execute("vincular")
    remote.open.assert_not_called()
    with pytest.raises(ValueError):
        tv.lan("8.8.8.8")


@pytest.mark.parametrize("text", [" ", "a" * 161, "abc\x00"])
def test_invalid(device, text):
    unit, remote = device
    with pytest.raises(tv.TVError):
        unit.execute("buscar", text)
    remote.open.assert_not_called()


def test_pair_search_and_restart(tmp_path, caplog):
    unit = MagicMock()
    unit.execute.return_value = "Enviado"
    tvs = {"TV": unit}
    client = TestClient(server.create_app(tvs, "123456", tmp_path))
    body = {"tv": "TV", "action": "buscar", "text": "privado123"}
    assert client.post("/command", json=body).status_code == 401
    assert client.post("/pair", json={"pin": "000000"}).status_code == 403
    key = client.post("/pair", json={"pin": "123456"}).json()["key"]
    assert client.post("/pair", json={"pin": "123456"}).status_code == 403
    assert key not in (tmp_path / "devices.txt").read_text()
    client = TestClient(server.create_app(tvs, "654321", tmp_path))
    client.headers["X-API-Key"] = key
    assert client.get("/devices").json() == {"tvs": ["TV"], "ai": False}
    assert client.post("/command", json=body).json()["message"] == "Enviado"
    unit.execute.assert_called_once_with("buscar", "privado123", "normal", ANY)
    assert client.post("/command", json={**body, "action": "KEY_POWER"}).status_code == 422
    assert client.post("/command", json={**body, "tv": "otra"}).status_code == 404
    assert client.post("/command", json={**body, "action": "interpretar"}).status_code == 409
    assert key not in caplog.text and "privado123" not in caplog.text


def test_expiry(tmp_path, monkeypatch):
    client = TestClient(server.create_app({}, "123456", tmp_path))
    monkeypatch.setattr(server, "time", MagicMock(monotonic=lambda: float("inf")))
    assert client.post("/pair", json={"pin": "123456"}).status_code == 403


def test_suggestion_is_not_a_command(tmp_path, monkeypatch):
    unit = MagicMock()
    client = TestClient(server.create_app({"TV": unit}, "123456", tmp_path, "demo", "demo"))
    client.headers["X-API-Key"] = client.post("/pair", json={"pin": "123456"}).json()["key"]
    monkeypatch.setattr(server, "interpret", lambda *args: "Queen Live Aid")
    result = client.post("/command", json={"tv": "TV", "action": "interpretar", "text": "Freddie"})
    assert result.json() == {"suggestion": "Queen Live Aid"}
    unit.execute.assert_not_called()
