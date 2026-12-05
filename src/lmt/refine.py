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
PARTIAL_FLAG = 0x10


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
        self.stats = {"final_ms": 0, "finals": 0, "partial_ms": 0, "partials": 0, "audio_s": 0.0}
        self._finals = 0                      # finals waiting for the GPU: they go before any partial
        self._ready: asyncio.Task | None = None
        self._next = 1

    @property
    def status(self) -> str:
        """stopped | starting | ready | error"""
        if self._ready is None:
            return "stopped"
        if not self._ready.done():
            return "starting"
        if self._ready.cancelled() or self._ready.exception() is not None:
            return "error"
        return "ready" if self._ready.result() and self.proc else "error"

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
        # CTranslate2's OpenMP pool spins four cores for the CPU side of each GPU call (measured: 1.8 s of CPU
        # per 0.42 s call, 0.46 s with one thread, same speed); the GPU does the work.
        env.setdefault("OMP_NUM_THREADS", "1")
        libs = _cuda12_libs()
        if libs:
            env["LD_LIBRARY_PATH"] = libs + (os.pathsep + env["LD_LIBRARY_PATH"] if env.get("LD_LIBRARY_PATH") else "")
        try:
            self.proc = await asyncio.create_subprocess_exec(
                sys.executable, "-m", "lmt.whisper_worker", env=env, stdin=asyncio.subprocess.PIPE,
                stdout=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.DEVNULL)
        except OSError as e:
            self.error = f"Cannot start the Whisper worker: {e}"
            self._ready = None
            return False
        assert self.proc.stdout
        try:
            line = await asyncio.wait_for(self.proc.stdout.readline(), 180)
            ok = bool(json.loads(line or b"{}").get("ready"))
        except (asyncio.TimeoutError, json.JSONDecodeError):
            ok = False
        if not ok:
            self.error = "Whisper worker failed to start"
            await self.stop()
            self._ready = None                     # the next Start tries again instead of failing forever
        return ok

    async def transcribe(self, pcm: bytes, hint: str | None = None) -> list[dict] | None:
        """Pieces [{"text", "lang", "start", "end"}] (one per same-language stretch; [] = no speech). None = worker failed."""
        self._finals += 1
        try:
            return await self._call(pcm, hint, 0)
        finally:
            self._finals -= 1

    async def partial(self, pcm: bytes, hint: str | None = None) -> list[dict] | None:
        """Cheap live caption. None when the GPU is busy (a final is waiting or running) or the worker failed:
        the caller just tries again later, so partials never delay a final."""
        if self._finals or self._lock.locked():
            return None
        return await self._call(pcm, hint, PARTIAL_FLAG)

    async def _call(self, pcm: bytes, hint: str | None, flags: int) -> list[dict] | None:
        if not await self.ensure() or not self.proc or not self.proc.stdin or not self.proc.stdout:
            return None
        async with self._lock:
            rid, self._next = self._next, self._next + 1
            try:
                self.proc.stdin.write(struct.pack("<II", ((rid & 0xFFFFFF) << 8) | flags | LANG_CODES.get(hint, 0), len(pcm)) + pcm)
                await self.proc.stdin.drain()
                while True:           # answers are matched by id: a late answer to an earlier request is dropped
                    line = await asyncio.wait_for(self.proc.stdout.readline(), 30)
                    msg = json.loads(line)
                    if msg.get("id") == rid & 0xFFFFFF:
                        break
            except (asyncio.TimeoutError, asyncio.LimitOverrunError, ValueError, ConnectionError, OSError) as e:
                self.error = f"Whisper worker: {type(e).__name__}"
                await self._restart()
                return None
        if "error" in msg:
            self.error = msg["error"]
            return None
        k = "partial" if msg.get("partial") else "final"
        self.stats[k + "_ms"] += msg.get("ms", 0)
        self.stats[k + "s"] += 1
        if k == "final":
            self.stats["audio_s"] += msg.get("audio_s", 0.0)
        return msg.get("pieces", [])

    async def _restart(self) -> None:
        """The worker died or hung: drop it, the next request starts a fresh one (a wedged pipe never recovers)."""
        await self.stop()
        self._ready = None

    async def stop(self) -> None:
        proc, self.proc = self.proc, None
        if proc and proc.returncode is None:
            proc.kill()
            await proc.wait()
