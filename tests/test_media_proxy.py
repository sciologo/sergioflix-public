"""El proxy debe sobrevivir a un CDN que cierra antes de entregar su propio Content-Length."""
import asyncio
from types import SimpleNamespace

import httpx
import pytest

from app.playback import Playback
from app.providers.stremio import ProviderError

BODY=b'v'*4000


class Chunks(httpx.AsyncByteStream):
    """MockTransport marca `content=` como ya consumido; el proxy necesita un flujo real."""
    def __init__(self,data):self.data=data
    async def __aiter__(self):
        for start in range(0,len(self.data),512):yield self.data[start:start+512]
SETTINGS=SimpleNamespace(lan_ip='192.168.50.10',media_port=8765)


def request(headers=None):
    return SimpleNamespace(method='GET',headers=headers or {},client=SimpleNamespace(host='192.168.8.21'))


async def collect(response):
    chunks=[]
    async for chunk in response.body_iterator:chunks.append(chunk)
    return b''.join(chunks)


def serve(cut_after,attempts):
    """Primera respuesta truncada; las reanudaciones entregan el resto desde el byte pedido."""
    def slice_from(header):
        return int(header.split('=')[1].split('-')[0]) if header else 0
    def handler(incoming):
        header=incoming.headers.get('range','')
        attempts.append(header)
        start=slice_from(header)
        rest=BODY[start:]
        payload=rest[:cut_after-start] if len(attempts)==1 else rest
        headers={'Content-Length':str(len(rest)),'Content-Type':'video/mp4'}
        if header:headers['Content-Range']=f'bytes {start}-{len(BODY)-1}/{len(BODY)}'
        return httpx.Response(206 if header else 200,stream=Chunks(payload),headers=headers)
    return httpx.MockTransport(handler)


async def no_dns(host):pass


def play(transport,monkeypatch,headers=None):
    monkeypatch.setattr('app.playback.public_dns',no_dns)
    playback=Playback(None,SETTINGS,None,transport=transport)
    stream={'url':'https://cdn.example/video.mp4'}
    source={'content_id':'tt1','video_id':'tt1','stream':stream,'provider':'penguplay'}
    return playback,stream,source


def test_a_cdn_that_closes_early_is_resumed_without_truncating_the_player(monkeypatch):
    attempts=[]
    playback,stream,source=play(serve(1500,attempts),monkeypatch)
    async def run():
        response=await playback.http_media(stream,request(),'a'*32,source)
        return await collect(response)
    data=asyncio.run(run())
    assert data==BODY, 'el reproductor debe recibir el archivo completo'
    assert attempts[0]=='' and attempts[1]=='bytes=1500-'
    assert len(attempts)==2


def test_a_resumed_range_request_continues_from_the_right_byte(monkeypatch):
    attempts=[]
    playback,stream,source=play(serve(2500,attempts),monkeypatch)
    async def run():
        response=await playback.http_media(stream,request({'range':'bytes=1000-'}),'a'*32,source)
        return await collect(response)
    data=asyncio.run(run())
    assert data==BODY[1000:], 'el rango pedido debe llegar completo'
    # El CDN entregó 1000..2499; se reanuda en el byte absoluto donde cortó, no en 0.
    assert attempts[0]=='bytes=1000-' and attempts[1]=='bytes=2500-'


def test_a_cdn_that_never_completes_fails_instead_of_sending_a_short_body(monkeypatch):
    attempts=[]
    def handler(incoming):
        attempts.append(incoming.headers.get('range',''))
        return httpx.Response(200,stream=Chunks(BODY[:10]),headers={'Content-Length':str(len(BODY))})
    playback,stream,source=play(httpx.MockTransport(handler),monkeypatch)
    async def run():
        response=await playback.http_media(stream,request(),'a'*32,source)
        return await collect(response)
    with pytest.raises(ProviderError) as caught:asyncio.run(run())
    # Cortar con error es correcto: una respuesta corta con Content-Length rompe el protocolo.
    assert caught.value.code=='video_truncated'
    assert len(attempts)==5


def test_media_connections_are_reused_only_inside_one_playback(monkeypatch):
    """Dos televisores, una pista HLS hija y un único origen HTTP con keep-alive."""
    from app.playback_control import PlaybackControl
    from unittest.mock import AsyncMock
    seen=[]
    closed=set()
    async def origin(reader,writer):
        port=writer.get_extra_info('peername')[1]
        try:
            while True:
                headers=await reader.readuntil(b'\r\n\r\n')
                seen.append((port,headers.lower()))
                writer.write(b'HTTP/1.1 206 Partial Content\r\nContent-Length: 10\r\n'
                             b'Content-Range: bytes 0-9/100\r\nSet-Cookie: private=1; Path=/\r\n\r\n'
                             b'0123456789')
                await writer.drain()
        except asyncio.IncompleteReadError:
            closed.add(port)
        finally:
            writer.close()

    async def run():
        server=await asyncio.start_server(origin,'127.0.0.1',0)
        async with server:
            port=server.sockets[0].getsockname()[1]
            playback,stream,source=play(None,monkeypatch)
            stream['url']=f'http://127.0.0.1:{port}/video'
            control=playback.control=PlaybackControl(None,AsyncMock())
            await control.activate('one','a',source)
            await control.activate('two','b',source)
            control.children['child']='a'
            async def read(key):
                result=await playback.http_media(stream,request({'range':'bytes=0-9'}),key,source)
                assert await collect(result)==b'0123456789'
            try:
                await read('a')
                await read('child')
                await read('b')
                await control.stop('one')
                await read('b')
                ports=[p for p,_ in seen]
                assert ports[0]==ports[1] and ports[2]==ports[3] and ports[0]!=ports[2]
                assert all(b'cookie:' not in h and b'range: bytes=0-9' in h for _,h in seen)
            finally:
                await control.close()
            async with asyncio.timeout(2):
                while closed!=set(ports):await asyncio.sleep(.01)
    asyncio.run(run())


def test_oversized_playlist_closes_the_reader_even_before_streaming(monkeypatch):
    class Large(httpx.AsyncByteStream):
        closed=False
        async def __aiter__(self):
            yield b'x'*2_000_001
        async def aclose(self):
            self.closed=True
    body=Large()
    playback,stream,source=play(httpx.MockTransport(lambda req:httpx.Response(
        200,stream=body,headers={'Content-Type':'application/vnd.apple.mpegurl'})),monkeypatch)
    with pytest.raises(ProviderError) as caught:
        asyncio.run(playback.http_media(stream,request(),'a'*32,source))
    assert caught.value.code=='playlist_too_large' and body.closed


@pytest.mark.parametrize('provider,live,suffix', [('tv',True,'.ts'),('tv',False,''),('movie',True,'')])
def test_only_tv_segments_keep_a_safe_extension(monkeypatch,provider,live,suffix):
    playlist=(b'#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI="key.ts"\n'
              b'#EXTINF:5,\nclip.ts?sig=private\n#EXTINF:4,\nclip.m4s\n')
    def handler(req):
        if req.url.path=='/video.mp4':
            return httpx.Response(302,headers={'Location':'https://cdn.example/live/list.m3u8'})
        return httpx.Response(200,stream=Chunks(playlist))
    player,stream,source=play(httpx.MockTransport(handler),monkeypatch)
    player.control=SimpleNamespace(require=lambda key:{'live':live})
    source['provider']=provider
    def children(parent,source,targets):
        assert targets[1]=='https://cdn.example/live/clip.ts?sig=private'
        return {t:'http://test/media/'+str(i) for i,t in enumerate(targets)}
    player.child_sources=children
    response=asyncio.run(player.http_media(stream,request(),'source',source))
    text=response.body.decode()
    assert 'private' not in text and 'cdn.example' not in text
    assert 'URI="http://test/media/0"' in text
    assert text.splitlines()[3]=='http://test/media/1'+suffix
    assert text.splitlines()[5]=='http://test/media/2'


@pytest.mark.parametrize('transient', [502,503,504,'connection'])
def test_live_playlist_survives_one_transient_failure_before_headers(monkeypatch,transient):
    calls=[]
    def handler(req):
        calls.append(req.url.path)
        if len(calls)==1:
            if transient=='connection':
                raise httpx.RemoteProtocolError('disconnected')
            return httpx.Response(transient)
        return httpx.Response(200,headers={'Content-Type':'application/vnd.apple.mpegurl'},
                              stream=Chunks(b'#EXTM3U\n#EXTINF:5,\nclip.ts\n'))
    player,stream,source=play(httpx.MockTransport(handler),monkeypatch)
    player.control=SimpleNamespace(require=lambda key:{'live':True})
    source['provider']='tv'
    player.child_sources=lambda parent,source,targets:{targets[0]:'http://test/media/opaque'}
    response=asyncio.run(player.http_media(stream,request(),'source',source))
    assert len(calls)==2 and response.body.endswith(b'opaque.ts\n')
