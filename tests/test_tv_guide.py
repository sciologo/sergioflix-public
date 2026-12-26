"""La guía nunca debe bloquear una sintonización ni inventar programas."""
import asyncio
from datetime import date
import gzip
import time

import pytest

from app.tv_guide import TVGuide, combine, official_schedule, xml_schedule


def test_xml_chile_offset_exact_channel_and_ignored_fields():
    xml = """<tv>
    <programme start="20261222000000 +0000" stop="20261222013000 +0000" channel="Canal.TVN.(Chile).cl">
    <title>24   Horas</title><icon src="ignore.jpg"/></programme>
    <programme start="invalid" channel="Canal.TVN.(Chile).cl"><title>Descartar</title></programme>
    <programme start="20261222000000 +0000" stop="20261222013000 +0000" channel="CNNChile.cl">
    <title>Otra señal</title></programme></tv>"""
    data = xml_schedule(gzip.compress(xml.encode()))
    assert list(data) == ["TVN.cl"]
    p, = data["TVN.cl"]
    assert (p["title"], p["from"], p["until"]) == ("24 Horas", "21:00", "22:30")
    assert "icon" not in p
    with pytest.raises(ValueError):
        xml_schedule(gzip.compress(b'<!DOCTYPE tv [<!ENTITY a "text">]><tv/>'))


def test_mega_excludes_other_networks_and_crosses_midnight():
    page = b"""<section id="day-mega-7">
    <div class="title">Noticias</div><div class="date">23:30</div>
    <div class="title">Tarde</div><div class="date">00:30</div>
    <section id="day-mega2-7">
    <div class="title">Otro</div><div class="date">23:30</div></section>"""
    p, = official_schedule("Mega.cl", page, date(2026, 12, 21))["Mega.cl"]
    assert p["title"] == "Noticias" and p["end"] - p["start"] == 3600


def test_canal13_year_change_and_priority():
    page = """<h2 class="dia">Jueves 31 de diciembre</h2>
    <div class="hora">23:00</div><div class="programa">A &amp; B</div>
    <h2 class="dia">Viernes 1 de enero</h2>
    <div class="hora">00:15</div><div class="programa">Enero</div>"""
    data = official_schedule("Canal13.cl", page.encode(), date(2026, 12, 31))
    p, = data["Canal13.cl"]
    assert p["title"] == "A & B" and p["end"] - p["start"] == 4500
    previous = {"Canal13.cl": [dict(p, title="Antiguo")], "TVN.cl": [p]}
    assert combine(previous, [data], p["start"]) == {**data, "TVN.cl": [p]}
    assert combine(previous, [data], p["end"]) == {}


def test_cached_guide_single_background_refresh_and_offline_backoff():
    async def check():
        guide = TVGuide(None, None)
        now = int(time.time())
        data = {"TVN.cl": [{"title": "Noticias", "start": now - 1, "end": now + 3600}]}
        release = asyncio.Event()
        calls = []

        async def offline(key, url):
            calls.append(key)
            await release.wait()
            return {}

        guide.fetch = offline
        guide.read = lambda: (data, True)
        assert not (await guide.snapshot())["updating"]
        guide.read = lambda: (data, False)
        first, second = await asyncio.gather(guide.snapshot(), guide.snapshot())
        assert first["channels"] == second["channels"] == data
        assert first["updating"] and second["updating"]
        release.set()
        await guide.task
        assert calls.count("xmltv") == 1
        retry = await guide.snapshot()
        assert retry["channels"] == data and not retry["updating"]
        await guide.close()

    asyncio.run(check())
