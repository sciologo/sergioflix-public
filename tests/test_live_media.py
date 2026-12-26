"""Emisión local sin red externa. Se inspecciona video real, no solo una URL 200."""
import asyncio
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import subprocess
from threading import Thread
from types import SimpleNamespace

import pytest

from app.media_tools import MediaTools, executable
from app.providers.stremio import ProviderError


def test_live_compatibility_and_cleanup(tmp_path):
    try:
        ffmpeg, probe = executable('ffmpeg'), executable('ffprobe')
    except ProviderError:
        pytest.skip('requiere FFmpeg y FFprobe')
    # Segmento sintético reproducible con audio MP2. El origen sigue en directo.
    clip = subprocess.run([ffmpeg, '-v','error','-f','lavfi','-i','testsrc2=size=320x180:rate=25',
        '-f','lavfi','-i','sine=frequency=440','-t','4','-c:v','libx264','-g','50',
        '-c:a','mp2','-f','mpegts','pipe:1'],check=True,capture_output=True,timeout=15).stdout

    class Server(BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass

        def do_GET(self):
            data = clip
            if not self.path.endswith('.ts'):
                data = ('#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:5\n' +
                        ''.join(f'#EXTINF:4,\n{i}.ts\n' for i in range(5,9))).encode()
            self.send_response(200)
            self.send_header('Content-Length', str(len(data)))
            self.send_header('Content-Type','video/mp2t' if data is clip else 'application/vnd.apple.mpegurl')
            self.end_headers()
            self.wfile.write(data)

    async def run(port):
        tools=MediaTools(SimpleNamespace(lan_ip='127.0.0.1', media_port=port))
        tools.root=tmp_path
        source='a'*32
        try:
            for mode in ('audio','video','video720'):
                result=await tools.live_path(source, mode)
                assert result['adapted']
                text=tools.live_segment(source,'index.m3u8').body.decode()
                assert '#EXT-X-ENDLIST' not in text
                parts=[name for name in text.splitlines() if name.endswith('.ts')]
                assert 3<=len(parts)<=6
                folder=Path(tools.jobs[source]['live'].name)
                output=subprocess.run([probe,'-v','error','-show_entries','stream=codec_name,width',
                    '-of','json',str(folder/parts[0])],capture_output=True,timeout=5,check=True)
                streams=json.loads(output.stdout)['streams']
                assert {s.get('codec_name') for s in streams}=={'h264','aac'}
                assert any(s.get('width')==320 for s in streams)
                with pytest.raises(ProviderError):
                    tools.live_segment(source,'../part000001.ts')
                with pytest.raises(ProviderError,match='cast_busy'):
                    await tools.live_path('b'*32,'video')
                await tools.stop(source)
                assert not tools.jobs and not folder.exists()
        finally:
            await tools.close()

    with ThreadingHTTPServer(('127.0.0.1',0),Server) as server:
        worker=Thread(target=server.serve_forever,daemon=True)
        worker.start()
        try:
            asyncio.run(run(server.server_port))
        finally:
            server.shutdown()
            worker.join()


def test_live_playlist_survives_a_windows_file_lock(tmp_path, monkeypatch):
    from app.media_tools import live_ready
    tools = MediaTools(SimpleNamespace())
    job = dict(live=SimpleNamespace(name=str(tmp_path)), process=SimpleNamespace(returncode=None))
    tools.jobs['test'] = job
    names = ['part%06d.ts' % i for i in range(3)]
    for name in names:
        (tmp_path / name).write_bytes(bytes(188))
    index = ('#EXTM3U\n' + '\n'.join(names) + '\n').encode()
    (tmp_path / 'index.m3u8').write_bytes(index)
    assert live_ready(tmp_path, job)

    def locked(path):
        raise PermissionError(path)

    monkeypatch.setattr(Path, 'read_bytes', locked)
    assert tools.live_segment('test', 'index.m3u8').body == index
    job['last_playlist'] = (job['access'] - 3, index)
    with pytest.raises(ProviderError, match='cast_busy'):
        tools.live_segment('test', 'index.m3u8')
