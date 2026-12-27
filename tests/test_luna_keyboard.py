"""Pruebas del mando con el teclado español de YouTube."""
import threading
from unittest.mock import MagicMock

import pytest

pytest.importorskip("samsungtvws")
from luna_remote import tv
from luna_remote.keyboard import sequence


def test_queen():
    keys = sequence("Queen")
    symbols = dict(derecha="R", izquierda="L", arriba="U", abajo="D", aceptar="E")
    assert "".join(symbols[k] for k in keys).startswith("RRRRDDELLLDERRRRUUUEERRDE")
    assert keys[-4:] == ["abajo", "derecha", "derecha", "aceptar"]


def test_spanish():
    assert sequence("MÚSICA") == sequence("musica")
    assert sequence("niño") != sequence("nino")
    assert sequence("pink floyd").count("aceptar") == 11


def test_unsupported_before_sending():
    unit = tv.TV("192.168.1.10", "demo", keyboard=True)
    unit.status = MagicMock()
    with pytest.raises(tv.TVError):
        unit.execute("buscar", "🎵")
    unit.status.assert_not_called()


def test_cancel(monkeypatch):
    unit = tv.TV("192.168.1.10", "demo", keyboard=True)
    unit.status = lambda: {"visible": True}
    stop = threading.Event()
    remote = MagicMock()
    remote.__enter__.return_value = remote
    remote.send_key.side_effect = lambda *args, **kwargs: stop.set()
    monkeypatch.setattr(tv, "SamsungTVWS", lambda **kwargs: remote)
    with pytest.raises(tv.TVError, match="detenido"):
        unit.execute("buscar", "queen", "campo", stop)
    assert remote.send_key.call_count == 1


def test_repeat_starts_from_last_column():
    # En la TV, la última columna antes de bajar se conserva al volver.
    assert sequence("u", from_bottom=True) == ["aceptar", "abajo", "derecha", "derecha", "aceptar"]
    assert sequence("z")[-9:] == ["izquierda"] * 5 + ["abajo", "derecha", "derecha", "aceptar"]


def test_avoid_accent_popover():
    # La ruta P → O → I produjo «po». Desde P, subir a J antes de ir a I.
    assert sequence("pi", from_bottom=True)[:7] == [
        "derecha", "derecha", "arriba", "aceptar", "arriba", "izquierda", "aceptar"
    ]


def test_stop_before_accept_if_youtube_hidden(monkeypatch):
    unit = tv.TV("192.168.1.10", "demo", keyboard=True)
    unit.status = lambda: {"visible": True}
    unit.read = lambda path: {"visible": False}
    remote = MagicMock()
    remote.__enter__.return_value = remote
    monkeypatch.setattr(tv, "SamsungTVWS", lambda **kwargs: remote)
    with pytest.raises(tv.TVError, match="cerró"):
        unit.execute("buscar", "a", "campo")
    assert [c.args[0] for c in remote.send_key.call_args_list] == ["KEY_RIGHT"]
