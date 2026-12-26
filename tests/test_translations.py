"""Política de gasto, contenido de las peticiones y presentación del catálogo."""
import json

from app import translations as tr
from app.catalog_es import SpanishCatalog


def test_tope_antes_de_enviar_incluso_con_unicode_y_salida_maxima():
    texts = [(f"tt{i:07}", "漢" * 2000) for i in range(2000)]
    ids, payload, cost = tr.plan(texts)
    assert 0 < len(ids) < len(texts)
    assert cost <= tr.LIMIT <= 500_000_000
    assert (tr.LIMIT - cost) < cost / len(ids)
    assert ids[-1].encode() not in payload
    lines = [json.loads(line) for line in payload.splitlines()]
    assert all(x["body"]["store"] is False and x["body"]["model"] == "gpt-6-luna" for x in lines)
    assert sum((len(x["body"]["input"].encode()) + 512) * 50 +
               x["body"]["max_output_tokens"] * 250 for x in lines) == cost


def test_prioridad_sinopsis_y_sin_inventar_textos():
    keys, _, _ = tr.plan([("tt12345", "A plot"), ("tt34567", None), ("tt67890:1:1", "An episode")])
    assert keys == ["tt12345", "tt67890:1:1"]


def test_resultados_desordenados_y_respuestas_incompletas():
    def result(index, status):
        return json.dumps({"custom_id": str(index), "response": {"status_code": 200, "body": {
            "usage": {"input_tokens": 11, "output_tokens": 20},
            "status": status, "output": [{"type": "message", "content": [
                {"type": "output_text", "text": "Texto " + str(index)}]}]}}})
    data = [result(2, "completed"), result(0, "completed"), result(1, "incomplete"),
            result(3, "completed"), '{"custom_id":"1","response":null}']
    assert tr.parse_results(data, ["A", "B", "C"]) == ({"C": "Texto 2", "A": "Texto 0"}, 44, 80)


def test_traduce_catalogo_y_episodios_sin_cambiar_identidad_ni_cache():
    es = SpanishCatalog()
    es.texts = {"tt01": "Descripción", "tt01:1:1": "Resumen"}
    data = {"id": "tt01", "name": "The Show", "genres": ["Sci-Fi"], "description": "Plot",
            "episodes": [{"id": "tt01:1:1", "overview": "Summary"}, {"id": "tt01:1:2"}]}
    result = es.items([data])[0]
    assert result["description"] == "Descripción" and result["genres"] == ["Ciencia ficción"]
    assert result["name"] == data["name"] and data["description"] == "Plot"
    assert result["episodes"][0]["description"] == result["episodes"][0]["overview"] == "Resumen"
    assert data["episodes"][0]["overview"] == "Summary"
    assert result["episodes"][1] == data["episodes"][1]


def test_indices_publicos_solo_muestran_sus_propios_titulos():
    es = SpanishCatalog()
    es.texts = {**es.local, "secreto": "privado"}
    for section in ("series", "animacion"):
        result = es.section(section)
        assert "secreto" not in result["titles"]
        assert any(x.get("description") for x in result["titles"].values())
    assert es.item({"id": "tt0108778", "description": "Friends"})["description"] == es.local["tt0108778"]


def test_fecha_de_inicio_y_bloqueo_del_mes_ya_reservado(monkeypatch):
    import asyncio
    from datetime import date
    from types import SimpleNamespace
    from pydantic import SecretStr
    calls = []

    class Day(date):
        day_number = 14

        @classmethod
        def today(cls):
            return cls(2027, 1, cls.day_number)

    class Local:
        texts = {}

        def reload(self, store):
            pass

    async def source(store, known):
        return []

    async def submit(client, store, month, texts):
        calls.append(month)

    rows = []
    monkeypatch.setattr(tr, "date", Day)
    monkeypatch.setattr(tr, "sources", source)
    monkeypatch.setattr(tr, "submit", submit)
    monkeypatch.setattr(tr, "months", lambda store: rows)
    config = SimpleNamespace(openai_api_key=SecretStr("test"))
    asyncio.run(tr.cycle(None, config, Local()))
    assert not calls
    Day.day_number = 1
    asyncio.run(tr.cycle(None, config, Local()))
    assert calls == [date(2027, 1, 1)]
    rows.append((calls[0], "reserved", None, []))
    asyncio.run(tr.cycle(None, config, Local(), initial=True))
    assert len(calls) == 1
