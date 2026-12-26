"""Comparar las pistas de una edición con una sola lectura de cada ventana de voz."""
import asyncio
from itertools import combinations
import math
import re
import subprocess
import time

from app.observability import audit

RATE = 100
SECONDS = 16
MIN_CORRELATION = 0.30


def local_clip(folder, origin_ms, start, length):
    """Solo fragmentos finalizados de la lista propia. Nunca rutas recibidas de un proveedor."""
    try:
        text = (folder / 'index.m3u8').read_text()
    except OSError:
        return None
    pos = origin_ms / 1000
    if start < pos:
        return None
    parts = []
    for duration, filename in re.findall(r'#EXTINF:([0-9.]+),[^\n]*\n(part\d{6}\.ts)\s*', text):
        end = pos + float(duration)
        if end > start:
            if not parts:
                first = pos
            if not (folder / filename).is_file():
                return None
            parts.append(filename)
            if end >= start + length:
                return 'concat:' + '|'.join(parts), start - first
        pos = end
    return None


def detect(pcm):
    """WebRTC consume 10 ms por trama. Descartar el audio al finalizar la lectura."""
    import numpy as np
    import webrtcvad
    vad = webrtcvad.Vad(3)
    return np.array([vad.is_speech(pcm[i:i+320], 16000)
                     for i in range(0, len(pcm)-319, 320)], dtype=float)


async def read_sample(ffmpeg, folder, origin_ms, start, length, url, stream, local_only=False):
    """Conservar los huecos de marcas de tiempo al pasar de MPEG-TS a PCM."""
    clip = local_clip(folder, origin_ms, start, length) if origin_ms is not None else None
    if not clip and local_only:
        return None
    command = [ffmpeg, '-nostdin', '-v', 'error']
    if clip:
        path, skip = clip
        command += ['-protocol_whitelist', 'file,concat', '-f', 'mpegts', '-i', path,
                    '-map', '0:a:0', '-af', f'aresample=async=1:first_pts=0,atrim=start={skip:.6f},asetpts=PTS-STARTPTS']
    else:
        command += ['-protocol_whitelist', 'http,tcp', '-rw_timeout', '2300000', '-ss', str(start),
                    '-i', url, '-map', stream]
    command += ['-t', str(length), '-vn', '-sn', '-ac', '1', '-ar', '16000', '-f', 's16le', 'pipe:1']
    process = await asyncio.create_subprocess_exec(*command, cwd=folder if clip else None,
        stdout=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.DEVNULL,
        creationflags=getattr(subprocess, 'CREATE_NO_WINDOW', 0))
    try:
        data, _ = await asyncio.wait_for(process.communicate(), 2.8 if not clip else 1.8)
    except TimeoutError:
        return None
    finally:
        if process.returncode is None:
            try:
                process.kill()
            except ProcessLookupError:
                pass
            await process.wait()
    if process.returncode or len(data) < (length - 1) * 32000:
        return None
    return await asyncio.to_thread(detect, data)


def window_match(signal, start, voice, radius=12, seconds=20):
    """Correlación normalizada: una ventana hablada no gana solo por tener más texto."""
    import numpy as np
    n, margin = len(voice), int(radius * RATE)
    if n < (seconds - 2) * RATE or not 0.08 < np.mean(voice) < 0.92:
        raise ValueError("insufficient_dialogue")
    low = start * RATE - margin
    candidate = signal[low: start * RATE + n + margin]
    if low < 0 or len(candidate) != n + 2 * margin:
        raise ValueError("incomplete_subtitle_sample")
    centered = voice - np.mean(voice)
    size = 1 << (len(candidate) + n - 2).bit_length()
    convolution = np.fft.irfft(
        np.fft.rfft(candidate, size) * np.fft.rfft(centered[::-1], size), size
    )[n - 1:len(candidate)]
    cumulative = np.r_[0, np.cumsum(candidate)]
    sums = cumulative[n:] - cumulative[:-n]
    variance = np.maximum(0, sums - sums * sums / n)
    denominator = np.sqrt(variance * np.sum(centered ** 2))
    scores = np.divide(convolution, denominator, out=np.full_like(convolution, -1), where=denominator > 0)
    best = int(np.argmax(scores))
    # Exige un pico distinguible de otras frases, además de una puntuación positiva.
    other = scores.copy()
    other[max(0, best - RATE):best + RATE + 1] = -1
    confidence = float(scores[best])
    if confidence < MIN_CORRELATION or confidence - float(np.max(other)) < 0.04:
        raise ValueError("ambiguous_dialogue_match")
    return (best - margin) / RATE, confidence


def compare(candidates, samples, duration, near, quick=False):
    """El desfase observado es tiempo de texto menos tiempo de audio, en segundos."""
    import numpy as np
    ranked = []
    for key, timings in candidates.items():
        length = int((duration + 135) * RATE)
        signal = np.zeros(length, dtype=np.int8)
        for a, b in timings:
            left = max(0, round(a / 10))
            end = min(length, left + 1000, round(b / 10))
            if end > left:
                signal[left:end] = 1
        points = []
        for start, voice in samples.items():
            # Ampliar la búsqueda lejos del punto de entrada para detectar cambios de FPS.
            radius = min(start, 12 if quick else min(120, 12 + int(abs(start-near)*.045)))
            try:
                lag, quality = window_match(signal, start, voice, radius=radius, seconds=SECONDS)
            except ValueError:
                continue
            if quality >= .34:
                points.append((start + SECONDS/2, lag, quality))
        model = fit(points, duration, near, quick)
        if model:
            ranked.append((key, model))
    return sorted(ranked, key=lambda row: row[1]['score'], reverse=True)


def fit(points, duration, near, quick=False):
    """No estirar el texto por su duración. Exigir evidencia fuera de los dos anclajes."""
    import numpy as np
    if len(points) < (3 if quick else 4):
        return None
    points = sorted(points)
    # Un corte entre actos no admite una única corrección para todo el archivo.
    if not quick and points[-1][0] - points[0][0] < duration * .45:
        return None
    best = None
    for (x, y, _), (xx, yy, _) in combinations(points, 2):
        if xx - x < (SECONDS if quick else duration * .4):
            continue
        slope = 0 if quick else (yy - y) / (xx - x)
        if abs(slope) > .06:
            continue
        intercept = (y + yy) / 2 if quick else y - slope * x
        residuals = [(t, abs(lag - (intercept + slope*t)), q) for t, lag, q in points]
        matched = [(t, error, q) for t, error, q in residuals if error <= .45]
        if len(matched) < (3 if quick else 4) or len(matched) < len(points) * .75:
            continue
        if any(error > .75 and q >= .50 for _, error, q in residuals):
            continue
        if not any(abs(t - near) <= 75 for t, _, _ in matched):
            continue
        if not quick:
            # Exigir una validación interior y otra independiente de los extremos.
            if not any(x + .15*duration < t < xx - .15*duration for t, _, _ in matched):
                continue
            if len([t for t, _, _ in matched if t not in (x, xx)]) < 2:
                continue
        quality = float(np.median([q for _, _, q in matched]))
        if quality < (.43 if quick else .40):
            continue
        error = max(r for _, r, _ in matched)
        score = quality + min(8,len(matched))*.045 - error*.18
        if best is None or score > best['score']:
            best = dict(accepted=True, score=score, quality=round(quality,3), samples=len(matched),
                        max_residual_seconds=round(error,3), scale=round(1/(1+slope),8),
                        offset_seconds=round(-intercept/(1+slope),3))
    return best


async def measure(*, candidates, duration, near, folder, origin_ms, url, stream, ffmpeg, preview, valid, video_id):
    """Dos fases con un solo presupuesto. Como máximo dos lecturas concurrentes."""
    if not math.isfinite(duration) or not 100 <= duration <= 43200:
        return {'accepted': False, 'reason': 'reference_too_short'}
    near = max(0, min(int(near), int(duration)-68))
    start = min(near+12, int(duration)-3*SECONDS-2)
    samples = {}
    begin = time.monotonic()
    local = origin_ms is not None
    # Leer los tres fragmentos cercanos en una única operación de FFmpeg.
    # Si ya están en disco, incluir dos ventanas de reserva sin más tráfico.
    count = 3
    if local:
        # Aprovechar listas en construcción aunque solo haya una ventana disponible.
        count = next((n for n in (5, 4, 3, 2, 1) if local_clip(folder, origin_ms, start, SECONDS*n)), 3)
    first = await read_sample(ffmpeg, folder, origin_ms, start, SECONDS*count, url, stream)
    quick = []
    if first is not None:
        for i in range(count):
            samples[start+i*SECONDS] = first[i*SECONDS*RATE:(i+1)*SECONDS*RATE]
        quick = await asyncio.to_thread(compare, candidates, dict(list(samples.items())[:3]), duration, near, True)
        if quick and valid():
            preview(*quick[0])

    async def add(point, local_only):
        if point < 12 or point + SECONDS >= duration or any(abs(t-point)<SECONDS for t in samples):
            return
        voice = await read_sample(ffmpeg, folder, origin_ms, point, SECONDS, url, stream, local_only)
        if voice is not None:
            samples[point] = voice

    # Reemplazos para introducciones, risas o música. Si falta el principio,
    # probar otro fragmento local antes de pedir zonas alejadas al proveedor.
    if local and not quick:
        for i in range(5):
            await add(start+i*SECONDS, True)
            if len(samples) >= 3 and i >= 3:
                quick = await asyncio.to_thread(compare, candidates, dict(list(samples.items())[:i+1]), duration, near, True)
                if quick and valid():
                    preview(*quick[0])
                    break
    audit('subtitle_fast', video_id=video_id, elapsed_ms=round((time.monotonic()-begin)*1000),
          count=len(samples), status='matched' if quick else 'inconclusive')
    points = [int(duration*f) for f in (.20, .52, .78, .89)]
    if len(samples) < 3:
        points[:0] = [start+i*SECONDS for i in range(3) if start+i*SECONDS not in samples][:2]
    for i in range(0, len(points), 2):
        if not valid():
            return {'accepted': False, 'reason': 'reference_changed'}
        async with asyncio.TaskGroup() as group:
            for point in points[i:i+2]:
                group.create_task(add(point, False))
    ranking = await asyncio.to_thread(compare, candidates, samples, duration, near)
    # La lista parcial puede haber crecido durante el contraste remoto.
    if local and not quick and not ranking:
        for i in range(5):
            await add(start+i*SECONDS, True)
        if len(samples) >= 3:
            nearby = {t:v for t,v in samples.items() if abs(t-start) <= SECONDS*4}
            quick = await asyncio.to_thread(compare, candidates, nearby, duration, near, True)
            if quick and valid():
                preview(*quick[0])
    if not ranking and local:
        await add(int(duration*.36), True)
        await add(int(duration*.67), True)
        ranking = await asyncio.to_thread(compare, candidates, samples, duration, near)
    if not valid():
        return {'accepted': False, 'reason': 'reference_changed'}
    if not ranking:
        return {'accepted': False, 'reason': 'weak_alignment' if len(samples) >= 4 else 'audio_read_timeout'}
    key, result = ranking[0]
    return dict(result, key=key, mode='drift' if abs(result['scale']-1)*duration > .45 else 'fixed')
