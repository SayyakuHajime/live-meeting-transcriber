"""Audio sources: PipeWire/Pulse capture via parec, or a paced file feed for demos/tests.

Every source yields 16 kHz mono s16le chunks of 100 ms (3200 bytes).
"""
from __future__ import annotations

import asyncio
import json
import math
import struct
import subprocess
import sys
from collections.abc import AsyncIterator

RATE = 16000
CHUNK_BYTES = RATE * 2 // 10  # 100 ms of s16le mono
_UNPACK_CHUNK = struct.Struct(f"<{CHUNK_BYTES // 2}h").unpack


def _run(*args: str) -> str:
    try:
        return subprocess.run(args, capture_output=True, text=True, timeout=5).stdout
    except (OSError, subprocess.TimeoutExpired):
        return ""


def list_sources() -> dict:
    """Return {"mics": [...], "monitors": [...], "default_mic": str, "default_monitor": str}."""
    if sys.platform == "win32":
        from . import audio_windows
        return audio_windows.list_sources()
    try:
        raw = json.loads(_run("pactl", "--format=json", "list", "sources") or "[]")
    except json.JSONDecodeError:
        raw = []
    mics, monitors = [], []
    for s in raw:
        item = {"name": s["name"], "description": s.get("description", s["name"])}
        (monitors if s["name"].endswith(".monitor") else mics).append(item)
    default_mic = _run("pactl", "get-default-source").strip()
    sink = _run("pactl", "get-default-sink").strip()
    default_monitor = f"{sink}.monitor" if sink else ""
    return {"mics": mics, "monitors": monitors,
            "default_mic": default_mic, "default_monitor": default_monitor}


def rms_level(chunk: bytes) -> float:
    """0..1 loudness of an s16le chunk (RMS, sqrt-scaled so quiet speech is visible)."""
    n_samples = len(chunk) // 2
    if n_samples < 1:
        return 0.0
    if len(chunk) == CHUNK_BYTES:
        samples = _UNPACK_CHUNK(chunk)
    else:
        samples = struct.unpack_from(f"<{n_samples}h", chunk)
    rms = (math.sumprod(samples, samples) / n_samples) ** 0.5 / 32768.0
    return min(1.0, rms ** 0.5 * 1.6)


async def reap(proc: asyncio.subprocess.Process, grace: float = 1.0) -> None:
    """Stop a child process for good: SIGTERM, then SIGKILL if it ignores us.

    Two traps this avoids: ffmpeg blocked on a full pipe never sees SIGTERM, and asyncio's
    `proc.wait()` only returns once the stdout pipe has closed, so an unread pipe hangs it
    even after SIGKILL. `communicate()` drains the pipe while waiting.
    """
    if proc.returncode is not None:
        return
    try:
        proc.terminate()
        await asyncio.wait_for(proc.communicate(), grace)
    except asyncio.TimeoutError:
        proc.kill()
        await asyncio.wait_for(proc.communicate(), 3)
    except ProcessLookupError:
        pass


async def _read_chunks(stream: asyncio.StreamReader) -> AsyncIterator[bytes]:
    while True:
        try:
            chunk = await stream.readexactly(CHUNK_BYTES)
        except asyncio.IncompleteReadError as e:
            if e.partial:
                yield e.partial
            return
        yield chunk


async def capture(source: str) -> AsyncIterator[bytes]:
    """Capture a Pulse/PipeWire source (a mic or a `.monitor`) as 16 kHz mono s16le."""
    if sys.platform == "win32":
        from . import audio_windows
        async for chunk in audio_windows.capture(source):
            yield chunk
        return
    proc = await asyncio.create_subprocess_exec(
        "parec", f"--device={source}", "--format=s16le", f"--rate={RATE}", "--channels=1",
        "--latency-msec=50", stdout=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.DEVNULL)
    assert proc.stdout
    try:
        async for chunk in _read_chunks(proc.stdout):
            yield chunk
    finally:
        await reap(proc)


async def file_feed(path: str, speed: float = 1.0, start: float = 0.0, seconds: float | None = None) -> AsyncIterator[bytes]:
    """Decode any media file with ffmpeg and yield it paced at `speed`x real time."""
    cmd = ["ffmpeg", "-v", "error", "-ss", str(start), "-i", path]
    if seconds:
        cmd += ["-t", str(seconds)]
    cmd += ["-f", "s16le", "-ar", str(RATE), "-ac", "1", "-"]
    proc = await asyncio.create_subprocess_exec(*cmd, stdout=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.DEVNULL)
    assert proc.stdout
    loop = asyncio.get_running_loop()
    t0, n = loop.time(), 0
    try:
        async for chunk in _read_chunks(proc.stdout):
            yield chunk
            n += 1
            delay = t0 + n * 0.1 / speed - loop.time()
            if delay > 0:
                await asyncio.sleep(delay)
    finally:
        await reap(proc)
