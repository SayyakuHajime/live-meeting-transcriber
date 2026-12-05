"""Recording pipeline: sources -> ASR streams -> transcript -> broadcast."""
from __future__ import annotations

import asyncio
import time
from collections.abc import AsyncIterator, Awaitable, Callable
from dataclasses import dataclass
from pathlib import Path

from . import audio
from .asr import AsrStream
from .engine import Engine
from .ambient import Ambient
from .refine import Refiner
from .transcript import MIC, SYS, Transcript
from .whisper_asr import WhisperStream

MIX = "mix"     # UI language value: Indonesian + Japanese + English, all through Whisper

Broadcast = Callable[[dict], Awaitable[None]]


@dataclass
class Demo:
    path: str
    speed: float = 1.0
    start: float = 0.0
    seconds: float | None = None


class Pipeline:
    refiner: Refiner | None = None        # set by the app; used when language == MIX

    def __init__(self, engine: Engine, data_dir: Path, broadcast: Broadcast, demo: Demo | None = None):
        self.engine, self.data_dir, self.broadcast, self.demo = engine, data_dir, broadcast, demo
        self.transcript: Transcript | None = None
        self.recording = False
        self.started_at = 0.0
        self.levels = {MIC: 0.0, SYS: 0.0}
        self._streams: dict[str, AsrStream] = {}
        self._tasks: list[asyncio.Task] = []
        self._pending: set[asyncio.Task] = set()   # mic finals held back for the echo check
        self._flush = asyncio.Event()
        self._warned: dict[str, str] = {}
        self._lifecycle = asyncio.Lock()
        self._pumps: list[asyncio.Task] = []
        self.ambient = Ambient()
        self._last_final: dict | None = None      # newest finished sentence, for the ambient stream
        self._started_wall: float | None = None   # unix time recording started
        self._sys_voice = -1e9               # monotonic time the system channel last carried speech

    # ---- lifecycle ------------------------------------------------------
    async def start(self, *, mic: str | None, sys_src: str | None, language: str, title: str = "") -> None:
        async with self._lifecycle:                 # two Start presses (overlay + web page) must not run side by side
            if self.recording:
                return
            if language != MIX and self.engine.status != "ready":
                raise RuntimeError("Engine is not ready yet")
            # Everything that can fail comes first, before any shared state or file is touched.
            sources: dict[str, AsyncIterator] = {}
            if self.demo:                      # demo: the file plays as the "other side"; mic stays silent
                sources[SYS] = audio.file_feed(self.demo.path, self.demo.speed, self.demo.start, self.demo.seconds)
            else:
                if mic:
                    sources[MIC] = audio.capture(mic)
                if sys_src:
                    sources[SYS] = audio.capture(sys_src)
            if not sources:
                raise RuntimeError("Pick at least one audio source")
            mix = language == MIX               # Whisper replaces the Nemotron engine for this session
            if mix and not (self.refiner and await self.refiner.ensure()):
                raise RuntimeError("Indonesian + Japanese needs Whisper: "
                                   + ((self.refiner.error if self.refiner else "") or "not available"))
            stamp = time.time()
            while (self.data_dir / "sessions" / time.strftime("%Y-%m-%d_%H%M%S", time.localtime(stamp))).exists():
                stamp += 1                      # stop + start inside one second must not share a folder
            sid = time.strftime("%Y-%m-%d_%H%M%S", time.localtime(stamp))
            t = Transcript(sid, persist_path=self.data_dir / "sessions" / sid / "transcript.jsonl")
            if title.strip():
                t.set_title(title)
            self.transcript = t
            self.levels = {MIC: 0.0, SYS: 0.0}
            self._flush = asyncio.Event()
            self.recording, self.started_at = True, time.monotonic()
            self._started_wall, self._last_final = time.time(), None
            self.ambient = Ambient()
            try:
                for ch, src in sources.items():
                    if mix:
                        assert self.refiner
                        stream = WhisperStream(self.refiner, on_partial=self._partial(ch), on_final=self._final(ch))
                    else:
                        stream = AsrStream(self.engine.ws_url, language=language, diarize=(ch == SYS),
                                           on_partial=self._partial(ch), on_final=self._final(ch))
                    stream.start()
                    self._streams[ch] = stream
                    self._pumps.append(asyncio.create_task(self._pump(ch, src, stream)))
                self._tasks.extend(self._pumps)
                self._tasks.append(asyncio.create_task(self._ticker()))
                await self.broadcast({"type": "recording", "recording": True, "session": t.snapshot()})
            except BaseException:
                await self._teardown()          # no half-started recording: close what was opened, say "not recording"
                raise

    async def stop(self) -> None:
        async with self._lifecycle:
            if not self.recording:
                return
            await self._teardown()
            snap = self.transcript.snapshot() if self.transcript else None
            await self.broadcast({"type": "recording", "recording": False, "session": snap})
            amb = self.ambient.update(now=time.monotonic(), recording=False, started_at=self._started_wall, lag=0.0,
                                      last_final=self._last_final)
            if amb:
                await self.broadcast(amb)

    @staticmethod
    async def _within(coro, seconds: float) -> None:
        """Run one cleanup stage; a stage that hangs must not stop the stages after it."""
        try:
            await asyncio.wait_for(coro, seconds)
        except (asyncio.TimeoutError, Exception):
            pass

    async def _teardown(self) -> None:
        self.recording = False
        self._flush.set()                         # release held mic finals now (echo check still runs)
        try:
            if self._pending:
                await self._within(asyncio.gather(*self._pending, return_exceptions=True), 5)
            for t in self._tasks:
                t.cancel()
            if self._tasks:
                await self._within(asyncio.gather(*self._tasks, return_exceptions=True), 5)
            if self._streams:
                await self._within(asyncio.gather(*(s.close() for s in self._streams.values()), return_exceptions=True), 30)
            if self._pending:                      # closing the streams can emit one last mic final
                await self._within(asyncio.gather(*self._pending, return_exceptions=True), 5)
        finally:
            for t in list(self._pending):          # anything still held is dropped, never committed into the next session
                t.cancel()
            self._streams.clear()
            self._tasks.clear()
            self._pumps.clear()
            self.levels = {MIC: 0.0, SYS: 0.0}

    # ---- internals ------------------------------------------------------
    async def _pump(self, ch: str, src, stream: AsrStream) -> None:
        try:
            async for chunk in src:
                stream.feed(chunk)
                self.levels[ch] = audio.rms_level(chunk)
                if ch == SYS and self.levels[ch] > 0.05:
                    self._sys_voice = time.monotonic()
        except asyncio.CancelledError:
            raise
        except Exception as e:  # capture died (device unplugged, parec missing)
            await self.broadcast({"type": "error", "message": f"{ch} capture stopped: {e}"})
        finally:
            self.levels[ch] = 0.0
        # The source ended on its own (demo file finished, parec died, device unplugged): once every capture
        # is gone there is nothing left to record, so wrap up like a Stop press instead of showing "Live" forever.
        if self.recording and all(t.done() for t in self._pumps if t is not asyncio.current_task()):
            if not self.demo:
                await self.broadcast({"type": "warn", "message": f"{ch} capture ended; recording stopped"})
            asyncio.create_task(self.stop())

    def _partial(self, ch: str):
        async def cb(text: str) -> None:
            await self.broadcast({"type": "partial", "channel": ch, "text": text})
        return cb

    # Mic finals wait this long so the system channel's matching text can arrive first;
    # otherwise speaker bleed is committed as "You" before the echo check can see it.
    echo_delay = 2.5
    echo_window = 4.0     # only hold a mic final if the system channel spoke within this many seconds

    def _final(self, ch: str):
        owner = self.transcript                    # a late mic commit must never land in the next session

        async def commit(text: str, words: list[dict]) -> None:
            if not self.transcript or self.transcript is not owner:
                return
            added = self.transcript.add_final(ch, text, words)
            if added:
                last = added[-1]
                self._last_final = {"id": last.id, "speaker": last.speaker, "text": last.text, "lang": last.lang,
                                    "name": self.transcript.display_name(last.speaker)}
                await self.broadcast({"type": "final", "segments": [s.to_dict() for s in added],
                                      "speakers": self.transcript.speaker_summary()})

        async def cb(text: str, words: list[dict]) -> None:
            # Speaker bleed only exists while the meeting is talking: with a quiet system channel, commit at once.
            if ch == MIC and SYS in self._streams and self.echo_delay > 0 \
                    and time.monotonic() - self._sys_voice < self.echo_window:
                task = asyncio.create_task(self._later(self.echo_delay, commit(text, words)))
                self._pending.add(task)
                task.add_done_callback(self._pending.discard)
            else:
                await commit(text, words)
        return cb

    async def _later(self, delay: float, coro) -> None:
        try:
            await asyncio.wait_for(self._flush.wait(), delay)   # Stop sets _flush: commit right away
        except asyncio.TimeoutError:
            pass
        await coro

    async def _ticker(self) -> None:
        while True:
            lag = max((s.lag for s in self._streams.values()), default=0.0)
            await self.broadcast({"type": "levels", "mic": round(self.levels[MIC], 3),
                                  "sys": round(self.levels[SYS], 3), "lag": round(lag, 2),
                                  "elapsed": round(time.monotonic() - self.started_at, 1)})
            amb = self.ambient.update(now=time.monotonic(), recording=True, started_at=self._started_wall, lag=lag,
                                      last_final=self._last_final)
            if amb:
                await self.broadcast(amb)
            for ch, s in self._streams.items():
                msg = f"{ch}: {s.error}" if s.error else ""
                if msg and msg != self._warned.get(ch):          # once per distinct error, not 10x a second
                    await self.broadcast({"type": "warn", "message": msg})
                self._warned[ch] = msg
            await asyncio.sleep(0.2)
