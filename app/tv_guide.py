"""Programación chilena independiente del catálogo, del reproductor y de la videoteca."""
import asyncio
from datetime import datetime, timedelta
import gzip
from html import unescape
import io
import json
import re
import time
from xml.etree import ElementTree
from zoneinfo import ZoneInfo

from starlette.concurrency import run_in_threadpool

from app.observability import audit

SANTIAGO = ZoneInfo("America/Santiago")
CACHE = "tv:guide:cl:v1"
SOURCES = {
    "xmltv": "https://epgshare01.online/epgshare01/epg_ripper_CL1.xml.gz",
    "Canal13.cl": "https://www.13.cl/programacion",
    "Mega.cl": "https://www.mega.cl/programacion/",
}
# Coincidencia exacta de edición. Evitar confundir TV Chile con TVN o CNN Chile con CNN en Español.
CHANNELS = {
    "Canal.TVN.(Chile).cl": "TVN.cl",
    "Canal.13.de.Chile.cl": "Canal13.cl",
    "Canal.Chilevisión.(CHV).cl": "ChileVision.cl",
    "Canal.Mega.(Chile).cl": "Mega.cl",
    "Canal.CNN.en.Español.cl": "CNNenEspanol.us",
    "Canal.La.Red.(Chile).cl": "LaRed.cl",
    "TV.Chile.cl": "TVChile.cl",
}
MONTHS = "enero febrero marzo abril mayo junio julio agosto septiembre octubre noviembre diciembre".split()


def program(title, start, stop):
    return {"title": " ".join(title.split())[:120], "start": int(start.timestamp()), "end": int(stop.timestamp()),
            "from": start.strftime("%H:%M"), "until": stop.strftime("%H:%M")}


def xml_schedule(raw):
    # Acotar también la descompresión. Ignorar imágenes, enlaces y cualquier otro campo.
    limit = 12_000_000
    with gzip.GzipFile(fileobj=io.BytesIO(raw)) as stream:
        data = stream.read(limit + 1)
    if len(data) > limit or b"<!ENTITY" in data or b"\0" in data:
        raise ValueError("Guía no válida")
    result = {}
    for item in ElementTree.fromstring(data).findall("programme"):
        channel = CHANNELS.get(item.get("channel"))
        title = (item.findtext("title") or "").strip()
        if not channel or not title:
            continue
        try:
            start, end = [datetime.strptime(item.get(k, ""), "%Y%m%d%H%M%S %z").astimezone(SANTIAGO)
                          for k in ("start", "stop")]
        except ValueError:
            continue
        if 0 < end.timestamp() - start.timestamp() <= 12 * 3600:
            result.setdefault(channel, []).append(program(title, start, end))
    return result


def official_schedule(channel, raw, today):
    """Canal 13 publica día y mes. Mega publica una parrilla semanal por día ISO."""
    html = raw.decode("utf-8", "replace")
    times = {}
    if channel == "Canal13.cl":
        blocks = re.split(r'<h2 class="dia">\s*\w+\s+(\d+) de (\w+)\s*</h2>', html, flags=re.I)
        days = {(d.day, MONTHS[d.month-1]): d for d in
                (today + timedelta(days=i) for i in range(-1, 4))}
        parts = [(days.get((int(n), m.lower())), body) for n, m, body in zip(blocks[1::3], blocks[2::3], blocks[3::3])]
        pattern = r'<div class="hora">\s*(\d\d:\d\d)\s*</div>\s*<div class="programa">([^<]+)</div>'
    else:
        # La página contiene otros canales (Mega 2, etc.) después del domingo.
        blocks = re.split(r'id="day-mega-([1-7])"', html)
        days = {d.isoweekday(): d for d in (today + timedelta(days=i) for i in (-1, 0, 1, 2))}
        parts = [(days.get(int(n)), body.split('id="day-', 1)[0])
                 for n, body in zip(blocks[1::2], blocks[2::2])]
        pattern = r'<div class="title">([^<]+)</div>\s*<div class="date">\s*(\d\d:\d\d)\s*</div>'
    for day, body in parts:
        if not day:
            continue
        prev = -1
        for a, b in re.findall(pattern, body):
            clock, name = (a, b) if channel == "Canal13.cl" else (b, a)
            hour, minute = map(int, clock.split(":"))
            if hour >= 24 or minute >= 60 or not name.strip():
                continue
            if prev >= 18 and hour < 6:
                day += timedelta(days=1)
            prev = hour
            at = datetime(day.year, day.month, day.day, hour, minute, tzinfo=SANTIAGO)
            times[at] = unescape(name)
    starts = sorted(times)
    # No inventar la hora final del último programa ni rellenar un día perdido.
    return {channel: [program(times[a], a, b) for a, b in zip(starts, starts[1:])
                      if 0 < b.timestamp() - a.timestamp() <= 6 * 3600]}


def combine(previous, sources, now):
    """Una parrilla más fiable sustituye únicamente los intervalos que cubre."""
    result = {}
    for source in [previous] + sources:
        for channel, items in source.items():
            new = [p for p in items if p["end"] > now and p["start"] < now + 30 * 3600]
            if not new:
                continue
            old = [p for p in result.get(channel, []) if not any(
                p["end"] > q["start"] and p["start"] < q["end"] for q in new)]
            result[channel] = sorted(old + new, key=lambda p: p["start"])[:120]
    return result


class TVGuide:
    def __init__(self, store, client):
        self.store, self.client = store, client
        self.task = None
        self.retry = 0

    def read(self):
        with self.store.connect() as conn:
            return conn.execute("""SELECT data, updated_at > now() - interval '6 hours'
                                FROM catalog_page WHERE cache_key=%s""", (CACHE,)).fetchone()

    def save(self, data):
        with self.store.connect() as conn:
            conn.execute("""INSERT INTO catalog_page(cache_key, data) VALUES (%s, %s::jsonb)
                         ON CONFLICT(cache_key) DO UPDATE SET data=EXCLUDED.data,updated_at=now()""",
                         (CACHE, json.dumps(data)))

    async def fetch(self, key, url):
        try:
            async with asyncio.timeout(12):
                async with self.client.stream("GET", url, follow_redirects=False) as response:
                    response.raise_for_status()
                    raw = bytearray()
                    async for chunk in response.aiter_bytes():
                        raw.extend(chunk)
                        if len(raw) > 2_000_000:
                            raise ValueError("Guía demasiado grande")
                if key == "xmltv":
                    return await run_in_threadpool(xml_schedule, raw)
                return await run_in_threadpool(official_schedule, key, raw, datetime.now(SANTIAGO).date())
        except Exception:
            audit("tv_guide_unavailable", provider=key)
            return {}

    async def refresh(self, previous):
        try:
            # gather conserva el orden de prioridad aunque una página responda antes.
            sources = await asyncio.gather(*(self.fetch(k, u) for k, u in SOURCES.items()))
            now = int(time.time())
            if not combine({}, sources, now):
                return
            data = combine(previous, sources, now)
            await run_in_threadpool(self.save, data)
            audit("tv_guide_refresh", count=len(data))
        except Exception:
            audit("tv_guide_unavailable", provider="cache")

    async def snapshot(self):
        cached = await run_in_threadpool(self.read)
        now = int(time.time())
        data = combine(cached[0] if cached else {}, [], now)
        if (not cached or not cached[1]) and time.monotonic() >= self.retry and not self.busy():
            self.retry = time.monotonic() + 300
            self.task = asyncio.create_task(self.refresh(data))
        return {"now": now, "channels": data, "updating": self.busy()}

    def busy(self):
        return self.task is not None and not self.task.done()

    async def close(self):
        if self.busy():
            self.task.cancel()
            await asyncio.gather(self.task, return_exceptions=True)
