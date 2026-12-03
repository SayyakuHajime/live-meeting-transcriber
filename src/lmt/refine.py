"""Client for the Whisper worker process (large-v3-turbo; one language per utterance among id/ja/en)."""
from __future__ import annotations

import asyncio
import glob
import json
import os
import struct
import sys
from pathlib import Path

LANG_CODES = {None: 0, "id": 1, "ja": 2, "en": 3}


def _cuda12_libs() -> str:
    """pip's nvidia-cublas-cu12 / nvidia-cudnn-cu12 lib dirs (CTranslate2 wants CUDA 12)."""
    dirs: list[str] = []
    for base in sys.path:
        for lib in ("cublas", "cudnn"):
            dirs += glob.glob(os.path.join(base, "nvidia", lib, "lib"))
    return os.pathsep.join(dict.fromkeys(dirs))


class Refiner:
    def __init__(self):
        self.proc: asyncio.subprocess.Process | None = None
        self.error = ""
        self._lock = asyncio.Lock()
        self._ready: asyncio.Task | None = None
        self._next = 1

    @staticmethod
    def available() -> bool:
        try:
            import faster_whisper  # noqa: F401
            return True
        except ImportError:
            return False

    async def ensure(self) -> bool:
        """Start the worker (once) and wait until the model is loaded."""
        if self._ready is None:
            self._ready = asyncio.create_task(self._start())
        return await asyncio.shield(self._ready)

    async def _start(self) -> bool:
        if not self.available():
            self.error = "Whisper is not installed (uv sync --group mixed)"
            return False
        env = dict(os.environ)
        libs = _cuda12_libs()
        if libs:
            env["LD_LIBRARY_PATH"] = libs + (os.pathsep + env["LD_LIBRARY_PATH"] if env.get("LD_LIBRARY_PATH") else "")
        self.proc = await asyncio.create_subprocess_exec(
            sys.executable, "-m", "lmt.whisper_worker", env=env, stdin=asyncio.subprocess.PIPE,
            stdout=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.DEVNULL)
        assert self.proc.stdout
        try:
            line = await asyncio.wait_for(self.proc.stdout.readline(), 180)
            ok = bool(json.loads(line or b"{}").get("ready"))
        except (asyncio.TimeoutError, json.JSONDecodeError):
            ok = False
        if not ok:
            self.error = "Whisper worker failed to start"
            await self.stop()
        return ok

    async def transcribe(self, pcm: bytes, hint: str | None = None) -> list[dict] | None:
        """Pieces [{"text", "lang", "start", "end"}] (one per same-language stretch; [] = no speech). None = worker failed."""
        if not await self.ensure() or not self.proc or not self.proc.stdin or not self.proc.stdout:
            return None
        async with self._lock:
            rid, self._next = self._next, self._next + 1
            try:
                self.proc.stdin.write(struct.pack("<II", (rid << 8) | LANG_CODES.get(hint, 0), len(pcm)) + pcm)
                await self.proc.stdin.drain()
                line = await asyncio.wait_for(self.proc.stdout.readline(), 30)
                msg = json.loads(line)
            except (asyncio.TimeoutError, json.JSONDecodeError, ConnectionError, OSError) as e:
                self.error = f"Whisper worker: {type(e).__name__}"
                return None
        if "error" in msg:
            self.error = msg["error"]
            return None
        return msg.get("pieces", [])

    async def stop(self) -> None:
        proc, self.proc = self.proc, None
        if proc and proc.returncode is None:
            proc.kill()
            await proc.wait()
