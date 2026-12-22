"""Pruebas sin televisor para el inicio opcional de SergioFlix."""
from hashlib import sha256
from unittest.mock import Mock, patch

from windows import tv_start as tv


def test_requiere_ausencia_continua_y_descarta_suspension_pc():
    state = tv.Wake()
    assert not state.update(True, 10)
    assert not state.update(False, 15)
    assert not state.update(True, 19)
    assert not state.update(False, 22)
    assert not state.update(True, 80)
    for t in (85, 90, 95):
        assert not state.update(False, t)
    assert state.update(True, 100)
    assert not state.update(True, 116)


def simulate(visible, duid="propio", local_status=200):
    network = Mock()
    # Desconexión, arranque, cambio manual a otra fuente y TV aún encendida.
    device = {"device": {"duid": duid}}
    app = {"id": tv.APP_ID, "visible": visible}
    def respond(ip, path, method="GET"):
        if path == tv.BASE:
            if clock.return_value < 16:
                raise TimeoutError
            return device
        if method == "GET":
            return app
    network.side_effect = respond
    with patch.object(tv, "request", network), patch.object(tv.time, "monotonic") as clock, \
            patch.object(tv, "HTTPConnection") as local:
        local.return_value.getresponse.return_value.status = local_status
        state = tv.Wake()
        for t in range(0, 41, 4):
            clock.return_value = t
            tv.tick(state, "192.168.1.10", sha256(b"propio").hexdigest())
            if t >= 16:
                app["visible"] = False
    return [call for call in network.call_args_list if "POST" in call.args]


def test_abre_una_sola_vez():
    assert len(simulate(False)) == 1


def test_no_interrumpe_si_ya_estaba_abierta():
    assert not simulate(True)


def test_no_actua_sobre_otro_dispositivo_o_si_falta_servidor():
    assert not simulate(False, duid="ajeno")
    assert not simulate(False, local_status=503)
