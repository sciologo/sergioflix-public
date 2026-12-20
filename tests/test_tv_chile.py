"""Los directorios externos no pueden suplantar canales ni frenar la TV."""
import asyncio
import json

import httpx
import pytest

from app import tv_chile as cl
from app.media_tools import live_ready
from app.television import Television


def link(key):
    return 'https://' + cl.SIGNALS[key][2][0]


def test_directory_identity_and_deduplication():
    ntv, mega = link('NTV.cl'), link('Mega.cl')
    feeds = [
        f'#EXTINF:-1,NTV ✪\n{ntv}?PlaylistM3UCL\n#EXTINF:-1,TVN\n{ntv}\n',
        f'| 9 | NTV Ⓖ | [>]({ntv}) |\n| 10 | Mega | [>]({mega}?x=1) |',
        json.dumps({'channels': [{'name': 'Meganoticias', 'signals': [{'type': 'm3u8', 'url': mega}]}]})]
    assert cl.candidates(feeds) == {ntv: 'NTV.cl'}
    assert cl.candidates(['', '', '{invalid']) == {}
    assert cl.candidates([f'#EXTINF:-1,TVN\n{ntv}']) == {}
    assert cl.candidates([f'#EXTINF:-1,Mega\n{mega.replace("https:", "http:")}']) == {}


def test_expiring_sessions_identify_the_event():
    event = 'https://dai.google.com/linear/hls/pa/event/chv/stream/'
    assert cl.identity(event+'a/master.m3u8?token=x') == cl.identity(event+'b/master.m3u8')
    assert cl.identity(event+'a/master.m3u8') != cl.identity(event.replace('chv', '13')+'a/master.m3u8')


def test_redirect_cannot_send_probe_to_local_service(monkeypatch):
    calls = []
    async def dns(host):
        calls.append(host)
        if host != 'public.test':
            raise ValueError('No público')
    monkeypatch.setattr(cl, 'public_dns', dns)
    def endpoint(request):
        assert request.url.host == 'public.test'
        return httpx.Response(302, headers={'location': 'https://127.0.0.1/internal'})
    async def run():
        async with httpx.AsyncClient(transport=httpx.MockTransport(endpoint)) as client:
            with pytest.raises(ValueError):
                await cl.fetch(client, 'https://public.test/index.m3u8')
    asyncio.run(run())
    assert calls == ['public.test', '127.0.0.1']


@pytest.mark.parametrize('signals,advance,expected', [
    ([(False, False), (False, False)], True, False),
    ([(True, True)], False, False),
    ([(True, False), (False, True)], True, True)])
def test_check_requires_real_audio_motion_and_progress(monkeypatch, signals, advance, expected):
    master = 'https://cdn.test/sub/master.m3u8'
    samples = iter(signals)
    async def sample(data):
        return next(samples)
    async def fetch(client, url, *args):
        if url == 'https://test/entry':
            return master, b'#EXTM3U\n#EXT-X-STREAM-INF:RESOLUTION=1920x1080\nmedia.m3u8'
        if url.endswith('.ts'):
            return url, b'video'
        assert url == 'https://cdn.test/sub/media.m3u8'
        sequence = 5 if client and advance else 4
        client.append(url)
        return url, f'#EXTM3U\n#EXT-X-TARGETDURATION:5\n#EXT-X-MEDIA-SEQUENCE:{sequence}\na.ts\nb.ts'.encode()
    async def skip(delay):
        pass
    monkeypatch.setattr(cl.asyncio, 'sleep', skip)
    monkeypatch.setattr(cl, 'fetch', fetch)
    monkeypatch.setattr(cl, 'sample', sample)
    assert asyncio.run(cl.inspect_signal([], 'https://test/entry')) == ((master, 1080, 5) if expected else None)


def test_mirrors_survive_renewal_and_unavailable_directory(monkeypatch):
    mega = link('Mega.cl')
    original = 'https://a.test/original.m3u8'
    async def read(url, limit=500_000):
        if url == cl.DIRECTORIES[0]:
            return f'#EXTINF:-1,Mega\n{mega}'
        return ''
    async def check(client, url):
        return url, 1080, 5
    async def down(url):
        return False
    tv = Television(None, None)
    tv._read_text = read
    tv._playlist_works = down
    monkeypatch.setattr(cl, 'inspect_signal', check)
    row = dict(id='Mega.cl', url=original, urls=[original])
    result = asyncio.run(cl.enrich(tv, [row]))
    assert result[0]['urls'] == [original, mega]
    assert asyncio.run(tv._renew(result[0]))['urls'] == [mega, original]


def test_live_index_must_reference_three_complete_files(tmp_path):
    names = [f'part{i:06}.ts' for i in range(3)]
    (tmp_path/'index.m3u8').write_text('\n'.join(names))
    for name in names:
        assert not live_ready(tmp_path)
        (tmp_path/name).write_bytes(b'x'*188)
    assert live_ready(tmp_path)
