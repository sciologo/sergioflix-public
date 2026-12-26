"""Descubrimiento y control de señales chilenas durante la renovación del catálogo."""
import asyncio
import json
import re
import subprocess
from urllib.parse import urljoin, urlsplit

from app.media_tools import executable
from app.observability import audit
from app.providers.stremio import public_dns

DIRECTORIES = (
    'https://www.m3u.cl/lista/CL.m3u',
    'https://raw.githubusercontent.com/Free-TV/IPTV/master/lists/chile.md',
    'https://raw.githubusercontent.com/Alplox/json-teles/refs/heads/main/countries/cl.json',
)

# Nombre y destino revisados juntos. Una edición internacional, un canal de
# archivo o una lista que pase a emitir otra cosa no sustituyen a TVN nacional.
SIGNALS = {
    'Mega.cl': ('Mega', 'general', [
        f'unlimited{i}-cl-isp.dps.live/mega/mega.smil/playlist.m3u8' for i in (1, 2)]),
    'ChileVision.cl': ('Chilevisión', 'general', [
        'redirector.rudo.video/hls-video/10b92cafdf3646cbc1e727f3dc76863621a327fd/chv/chv.smil/playlist.m3u8']),
    'Canal13.cl': ('Canal 13', 'general', ['redirector.dps.live/hls/13cl/playlist.m3u8']),
    'NTV.cl': ('NTV', 'kids', ['mdstrm.com/live-stream-playlist/5aaabe9e2c56420918184c6d.m3u8']),
    '24Horas.cl': ('24 Horas', 'news', ['mdstrm.com/live-stream-playlist/689ba606ecfe7915e1f8f741.m3u8']),
    'TVChile.cl': ('TV Chile', 'general', ['mdstrm.com/live-stream-playlist/533adcc949386ce765657d7c.m3u8']),
    'TVU.cl': ('TVU', 'general', [
        f'{host}.dps.live/tvu/tvu.smil/playlist.m3u8' for host in ('unlimited6-cl', 'pantera1-100gb-cl-movistar')]),
    'Qultura.cl': ('Qultura', 'culture', ['scl.edge.grupoz.cl/transmision/live/playlist.m3u8']),
    'TVValdivia.cl': ('TV Valdivia', 'general', ['5eaccbab48461.streamlock.net:1936/8206/8206/playlist.m3u8']),
    'PirqueTV.cl': ('Pirque TV', 'general', ['eu1.servers10.com:8081/laureltv/index.m3u8']),
    'CanalDelSur.cl': ('Canal del Sur', 'general', ['oracle.streaminghd.cl/canal-del-sur/canal-del-sur/playlist.m3u8']),
    'ZonaSurTV.cl': ('Zona Sur TV', 'general', ['zonasurtv.camdvr.org/memfs/13151f31-e7bc-4c6f-ad9a-627831620867.m3u8']),
    'Mediabanco.cl': ('Mediabanco Chile', 'news', ['scl.edge.grupoz.cl/mediabanco_prueba/live/playlist.m3u8']),
    'NubleRVT.cl': ('Ñuble RVT', 'general', ['tv.arkeo.cl:1936/canalrtv/canalrtv/playlist.m3u8']),
}


def entries(index, text):
    if index == 0:
        name = ''
        for line in text.splitlines():
            if line.startswith('#EXTINF'):
                name = re.split(r'✪|\|| \(', line.rsplit(',', 1)[-1].strip())[0].strip()
            elif line.startswith('https://') and name:
                yield name, line.strip()
                name = ''
    elif index == 1:
        for line in text.splitlines():
            fields = line.split('|')
            match = re.search(r'\[>\]\((https://[^)]+)\)', line)
            if match and len(fields) >= 4:
                yield fields[2].split('Ⓖ')[0].strip(), match[1]
    else:
        for channel in json.loads(text)['channels']:
            for signal in channel['signals']:
                if signal['type'] == 'm3u8':
                    yield channel['name'], signal['url']


def candidates(feeds):
    allowed = {('https://' + path): (key, name.casefold())
               for key, (name, _, paths) in SIGNALS.items() for path in paths}
    aliases = {'chv': 'chilevisión', 'tvn 24 horas': '24 horas'}
    result = {}
    for i, text in enumerate(feeds):
        try:
            for name, url in entries(i, text):
                # La única etiqueta aceptada del directorio es estática.
                url = url.removesuffix('?PlaylistM3UCL')
                if url in allowed:
                    key, expected = allowed[url]
                    if aliases.get(name.casefold(), name.casefold()) == expected:
                        result[url] = key
        except (ValueError, KeyError, AttributeError, TypeError, RecursionError):
            continue
    return result


async def fetch(client, url, limit=1_000_000, *, prefix=False):
    """Los enlaces relativos parten de la URL final. Validar cada redirección."""
    for _ in range(5):
        parts = urlsplit(url)
        if parts.scheme != 'https' or not parts.hostname or parts.username or parts.password:
            break
        await public_dns(parts.hostname)
        headers = {'User-Agent': 'Mozilla/5.0'}
        if prefix:
            headers['Range'] = f'bytes=0-{limit-1}'
        async with client.stream('GET', url, follow_redirects=False, headers=headers) as response:
            if response.is_redirect:
                url = urljoin(url, response.headers['location'])
                continue
            if response.status_code != 200 and not (prefix and response.status_code == 206):
                break
            data = bytearray()
            async for chunk in response.aiter_bytes():
                if prefix and chunk:
                    return url, chunk[:limit]
                if len(data) + len(chunk) > limit:
                    raise ValueError('Muestra demasiado grande')
                data.extend(chunk)
            return url, bytes(data)
    raise ValueError('Señal no disponible')


async def sample(data):
    """Sólo métricas en memoria. FFmpeg recibe bytes y no puede abrir otras rutas."""
    process = await asyncio.create_subprocess_exec(
        executable('ffmpeg'), '-hide_banner', '-v', 'error', '-threads', '1', '-filter_threads', '1',
        '-protocol_whitelist', 'pipe', '-f', 'mpegts', '-i', 'pipe:0', '-t', '3',
        '-map', '0:v:0', '-map', '0:a:0',
        '-vf', 'fps=3,scale=64:36,signalstats,metadata=mode=print:key=lavfi.signalstats.YDIF:file=-',
        '-af', 'astats=metadata=1:reset=0,ametadata=mode=print:key=lavfi.astats.Overall.Peak_level:file=-',
        '-f', 'null', '-', stdin=asyncio.subprocess.PIPE, stdout=asyncio.subprocess.PIPE,
        stderr=asyncio.subprocess.DEVNULL, creationflags=getattr(subprocess, 'CREATE_NO_WINDOW', 0))
    try:
        output, _ = await asyncio.wait_for(process.communicate(data), 6)
    finally:
        if process.returncode is None:
            process.kill()
            await process.wait()
    def maximum(metric):
        return max((float(v) for v in re.findall(metric + rb'=([-\d.e+]+)', output)), default=-100)
    return maximum(b'YDIF') > .3, maximum(b'Peak_level') > -65


def identity(url):
    path = url.partition('?')[0].partition('#')[0]
    # Google genera una sesión distinta por petición para el mismo evento.
    if path.startswith('https://dai.google.com/linear/hls/'):
        path = re.sub('/stream/[^/]+/', '/stream/', path)
    return path


async def inspect_signal(client, url):
    final, raw = await fetch(client, url)
    master = raw.decode('utf-8-sig')
    if not master.startswith('#EXTM3U'):
        raise ValueError('Lista inválida')
    variants = re.findall(r'#EXT-X-STREAM-INF:([^\n]+)\n([^#\s]+)', master)
    media, base, height = master, final, 0
    if variants:
        sizes = [(int(m[1]), path) for tags, path in variants
                 if (m := re.search(r'RESOLUTION=\d+x(\d+)', tags))]
        height = max((h for h, _ in sizes), default=0)
        path = min(sizes)[1] if sizes else variants[0][1]
        base, raw = await fetch(client, urljoin(final, path))
        media = raw.decode('utf-8-sig')
    if not media.startswith('#EXTM3U') or any(tag in media for tag in
            ('#EXT-X-ENDLIST', '#EXT-X-KEY:', 'takedownslate')):
        raise ValueError('No es un directo abierto')
    duration = int(re.search(r'#EXT-X-TARGETDURATION:(\d{1,3})', media)[1])
    sequence = int(re.search(r'#EXT-X-MEDIA-SEQUENCE:(\d+)', media)[1])
    paths = [line.strip() for line in media.splitlines() if line and not line.startswith('#')]
    if len(paths) < 2 or not 1 <= duration <= 15:
        raise ValueError('Ventana insuficiente')
    # Un silencio breve o una imagen fija aislada ameritan otra muestra.
    motion = sound = False
    for part in paths[-2:]:
        _, data = await fetch(client, urljoin(base, part), 8_000_000)
        video, audio = await sample(data)
        motion, sound = motion or video, sound or audio
        if motion and sound:
            break
    if not (motion and sound):
        return None
    for _ in range(2):
        await asyncio.sleep(duration * .65)
        _, updated = await fetch(client, base)
        after = re.search(rb'#EXT-X-MEDIA-SEQUENCE:(\d+)', updated)
        if after and int(after[1]) > sequence:
            return identity(final), height, duration
    return None


async def enrich(tv, rows):
    """Renovación de fondo. Un fallo externo nunca retira la ruta principal."""
    async def directory(url):
        try:
            return await asyncio.wait_for(tv._read_text(url, 3_000_000), 7)
        except TimeoutError:
            return ''

    feeds = await asyncio.gather(*(directory(url) for url in DIRECTORIES))
    extra = candidates(feeds)
    channels = {row['id']: row for row in rows}
    known = {identity(u) for row in rows for u in row['urls']}
    known.update(tv.destination(u) for row in rows for u in row['urls'])
    gate = asyncio.Semaphore(3)

    async def check(url):
        async with gate:
            try:
                return await asyncio.wait_for(inspect_signal(tv.client, url), 32)
            except Exception:
                # Un directorio o segmento defectuoso no invalida los demás.
                return None

    pending = [u for u in extra if identity(u) not in known]
    results = await asyncio.gather(*(check(url) for url in pending))
    for url, result in zip(pending, results):
        if not result:
            continue
        if result[0] in known:
            row = channels.get(extra[url])
            if row and any(tv.destination(u) == result[0] for u in row['urls']):
                row.setdefault('aliases', []).append(url)
            continue
        final, height, duration = result
        known.update((final, url))
        key = extra[url]
        name, category, _ = SIGNALS[key]
        row = channels.setdefault(key, dict(id=key, name=name, country='CL', logo='',
                                            categories=[category], url=url, urls=[]))
        row['urls'].append(url)
        row.setdefault('quality', {})[url] = [height, duration]
    audit('tv_chile_refresh', samples=len(pending), count=sum(bool(result) for result in results))
    return list(channels.values())
