import asyncio
import sys
import time

from lmt import audio


async def test_reap_kills_unread_blocked_child_that_ignores_sigterm():
    proc = await asyncio.create_subprocess_exec(
        sys.executable, "-c",
        "import signal,sys; signal.signal(signal.SIGTERM, signal.SIG_IGN); print('up', flush=True); sys.stdout.buffer.write(b'x' * 50_000_000)",
        stdout=asyncio.subprocess.PIPE)
    assert proc.stdout and (await proc.stdout.readline()).strip() == b"up"   # handler installed
    t0 = time.monotonic()
    await audio.reap(proc, grace=0.3)
    assert proc.returncode is not None and time.monotonic() - t0 < 3


async def test_file_feed_is_paced_and_chunked(tmp_path):
    wav = tmp_path / "t.wav"
    import subprocess
    subprocess.run(["ffmpeg", "-v", "error", "-f", "lavfi", "-i", "sine=frequency=440:duration=1", "-ar", "16000", "-ac", "1", str(wav)], check=True)
    t0, chunks = time.monotonic(), []
    async for c in audio.file_feed(str(wav), speed=10):
        chunks.append(c)
    assert 9 <= len(chunks) <= 11 and all(len(c) <= audio.CHUNK_BYTES for c in chunks)
    assert 0.05 < time.monotonic() - t0 < 1.0     # ~0.1 s at 10x, not instant, not real time
    assert audio.rms_level(chunks[3]) > 0.1 and audio.rms_level(b"\x00" * 3200) == 0.0
    assert audio.rms_level(b"") == 0.0 and audio.rms_level(b"\x01") == 0.0
    assert audio.rms_level(chunks[3] + b"\xff") == audio.rms_level(chunks[3])
