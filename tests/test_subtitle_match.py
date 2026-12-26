"""Regresiones del reloj HLS, comparación de ediciones y publicación de la ganadora."""
import asyncio
import subprocess
from types import SimpleNamespace

import numpy as np
import pytest

from app import subtitle_match as match
from app.media_tools import MediaTools, executable
from app.providers.stremio import ProviderError
from app.subtitles import Subtitles


def test_copy_preroll_is_applied_once_and_changes_with_generation(tmp_path, monkeypatch):
    media = MediaTools(SimpleNamespace(), None)
    media.root = tmp_path
    folder = tmp_path / "video"
    folder.mkdir()
    (folder / "offset").write_text("114510")
    (folder / "generation").write_text("first")
    h264 = {"streams": [{"codec_type": "video", "codec_name": "h264", "level": 40}]}
    calls = []
    def probe(*args):
        calls.append(1)
        return 4441
    monkeypatch.setattr(media, "_preroll", probe)

    async def run():
        version = media.playlist_version(folder)
        for _ in range(2):
            assert await media.timeline_origin("video", version, 114510, h264) == 110069
        assert len(calls) == 1
        (folder / "generation").write_text("second")
        assert await media.timeline_origin("video", media.playlist_version(folder), 0, h264) == 0
        assert len(calls) == 1
    asyncio.run(run())


def test_real_transport_stream_and_partial_playlist(tmp_path):
    try:
        ffmpeg = executable("ffmpeg")
    except ProviderError:
        pytest.skip("FFmpeg no disponible")
    part = tmp_path / "part000000.ts"
    subprocess.run([ffmpeg, "-nostdin", "-v", "error", "-f", "lavfi", "-i",
                    "color=size=160x90:rate=24:duration=20", "-itsoffset", "1.7", "-f", "lavfi",
                    "-i", "anullsrc=r=48000:cl=stereo:d=18.3", "-c:v", "libx264", "-preset",
                    "ultrafast", "-c:a", "aac", "-f", "mpegts", str(part)], check=True)
    media = MediaTools(SimpleNamespace(), None)
    assert 1600 <= media._preroll(tmp_path, 60000) <= 1750
    assert media._preroll(tmp_path, 200) == 0
    playlist = tmp_path / "index.m3u8"
    playlist.write_text("#EXTM3U\n#EXTINF:20,\npart000000.ts\n")
    assert match.local_clip(tmp_path, 10000, 12, 16) == ("concat:part000000.ts", 2)
    assert match.local_clip(tmp_path, 10000, 16, 16) is None
    audio = asyncio.run(match.read_sample(ffmpeg, tmp_path, 10000, 12, 16, "", "", True))
    assert len(audio) == 1600 and not np.any(audio)


def timeline():
    rng = np.random.default_rng(91)
    voice = np.zeros(1200*100)
    intervals = []
    for start in range(50, len(voice)-350, 350):
        left = start + int(rng.integers(0, 100))
        right = left + int(rng.integers(65, 235))
        voice[left:right] = 1
        intervals.append((left*10, right*10))
    return voice, intervals


@pytest.mark.parametrize("lag", [1.5, -4, 0])
def test_comparison_prefers_correct_edition_and_recovers_signed_offset(lag):
    voice, ref = timeline()
    text = [(a+lag*1000, b+lag*1000) for a,b in ref]
    altered = [(a+8000, b+8000) if a > 450000 else (a,b) for a,b in ref]
    samples = {t:voice[t*100:(t+16)*100] for t in (12,28,44,240,624,936,1068)}
    candidates = {"different_cut":altered, "right":text}
    early = match.compare({"right":text}, dict(list(samples.items())[:3]), 1200, 0, True)
    assert abs(early[0][1]["offset_seconds"] + lag) < .03
    (winner, result), = match.compare(candidates, samples, 1200, 0)
    assert winner == "right" and abs(result["offset_seconds"] + lag) < .03
    assert result["max_residual_seconds"] <= .05


def test_drift_requires_independent_evidence_and_cuts_are_rejected():
    times = [20, 60, 210, 540, 820, 1050]
    model = match.fit([(t, 1.25+.041*t, .66) for t in times], 1200, 0)
    assert model["scale"] == pytest.approx(1/1.041)
    assert model["offset_seconds"] == pytest.approx(-1.25/1.041, abs=.001)
    assert match.fit([(t, 1 if t<500 else 4, .72) for t in times], 1200, 0) is None
    assert match.fit([(t, 1, .9) for t in (20,36)], 1200, 0, True) is None
    assert match.fit([(t, 1, .9) for t in (20,36,52,70)], 1200, 0) is None


def test_one_audio_pass_for_multiple_tracks_and_stale_reference(monkeypatch, tmp_path):
    voice, ref = timeline()
    reads, previews = [], []
    async def read(ffmpeg, folder, origin, start, seconds, *args):
        reads.append((start, seconds))
        return voice[start*100:(start+seconds)*100]
    monkeypatch.setattr(match, "read_sample", read)
    async def run(valid):
        return await match.measure(candidates={str(i):ref for i in range(6)}, duration=1200,
            near=0, folder=tmp_path, origin_ms=None, url="", stream="", ffmpeg="",
            preview=lambda *args:previews.append(args), valid=lambda:valid, video_id="test")
    result = asyncio.run(run(True))
    assert result["accepted"] and len(reads) == 5 and len(previews) == 1
    assert asyncio.run(run(False))["reason"] == "reference_changed"
    assert len(previews) == 1


def test_search_shared_when_audio_is_confirmed_during_download(tmp_path):
    subs = Subtitles(None, SimpleNamespace(), None)
    calls = []
    async def run():
        gate = asyncio.Event()
        async def once(source, key):
            calls.append(key)
            await gate.wait()
            return [1]
        subs._search_once = once
        source = {"video_id":"tt1234567", "stream":{}}
        first = asyncio.create_task(subs._search(source))
        await asyncio.sleep(0)
        first.cancel()
        second = asyncio.create_task(subs._search(source))
        await asyncio.sleep(0)
        gate.set()
        assert await second == [1] and len(calls) == 1
        await subs.close()
    asyncio.run(run())

def test_batch_publishes_only_best_and_reuses_exact_audio(tmp_path, monkeypatch):
    from app.subtitle_assets import REVISION
    from app.subtitles import _timings
    video = {"content_id":"tt1234567", "video_id":"tt1234567", "provider":"p",
             "stream":{"infoHash":"a"*40, "fileIdx":0}, "fingerprint":"f"}
    sources = {"v":video}
    rows = {}
    store = SimpleNamespace(save_subtitle_binding=lambda binding:rows.update({binding['token']:binding}),
        subtitle_binding=lambda v,a,k,r: next((b for b in rows.values() if
            (b['video_id'],b['asset_key'],b['audio_key'],b['revision']) == (v,a,k,r)),None))
    playback = SimpleNamespace(source=lambda k:sources[k],store=store,
                               settings=SimpleNamespace(lan_ip="127.0.0.1", media_port=8765))
    info = {"streams":[{"codec_type":"audio", "index":1}], "format":{"duration":"1200"}}
    async def inspect(k):
        return info
    media = SimpleNamespace(root=tmp_path, origins={}, targets={}, inspections={"v":info},
        audio_selections={"v":1}, inspect=inspect, playlist_version=lambda f:None, source_url=lambda k:"")
    svc = Subtitles(None, playback, media)
    svc.sync_root = tmp_path
    tracks = []
    for key in ("first","second"):
        stream = {"name":"example.1975."+key+".srt", "url":"https://test.invalid/"+key,
                  "subtitleVideo":"v", "subtitleProvider":"OpenSubtitles"}
        sources[key] = dict(video, provider="subtitulos", stream=stream)
        tracks.append({"key":svc._key(stream), "source_id":key, "url":"/"+key+".vtt"})
    async def download(k):
        return "WEBVTT\n\n00:00:06.000 --> 00:00:08.000\n"+k+"\n\n00:19:30.000 --> 00:19:32.000\nFin\n"
    async def candidates(_):
        return tracks
    svc._download_vtt = download
    svc.tracks = candidates
    async def measure(**job):
        assert len(job["candidates"]) == 2
        winner = tracks[1]['key']
        metrics = dict(accepted=True, samples=6, quality=.77, max_residual_seconds=.2, offset_seconds=-1.5, scale=1.)
        job["preview"](winner, metrics)
        interim = svc.preparation_states[("v",1)]
        assert interim['subtitles_pending'] and not interim['subtitles']
        row = interim['subtitle_alternatives'][0]
        assert row['key']==winner and row['suggested_offset_ms']==1500
        assert len(row['alignment_key'])==64 and '_timings' not in row
        return dict(metrics, key=winner)
    monkeypatch.setattr(match, "measure", measure)
    monkeypatch.setattr("app.subtitles.executable",lambda name:name)
    async def run():
        result = await svc.prepared("v",2)
        assert result["subtitle_state"] == "ready", result
        assert result["subtitles"][0]["key"] == tracks[1]["key"]
        binding, = rows.values()
        assert binding['revision'] == REVISION and _timings(binding['body'],'vtt')[0] == (4500,6500)
        assert (await svc.approved("v",video))["key"] == tracks[1]["key"]
        media.audio_selections['v'] = 2
        assert await svc.approved("v",video) is None
        await svc.close()
    asyncio.run(run())
