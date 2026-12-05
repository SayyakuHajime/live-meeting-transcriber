"""One live ASR stream: audio in -> partial/final events out, over the engine's realtime WebSocket."""
from __future__ import annotations

import asyncio
import json
import time
from collections.abc import Awaitable, Callable

import aiohttp

Partial = Callable[[str], Awaitable[None]]
Final = Callable[[str, list[dict]], Awaitable[None]]


class AsrStream:
    """Feeds PCM16 to the engine and reports events.

    - `partial(text)`: text of the in-progress utterance (deltas are appended for you).
    - `final(text, words)`: finished utterance; word times are shifted by the audio already
      streamed in earlier connections, so reconnecting keeps one continuous timeline.
    - `lag`: smoothed seconds between audio captured and recognized text arriving.
    """

    def __init__(self, url: str, *, language: str, diarize: bool, on_partial: Partial, on_final: Final,
                 endpointing_ms: int = 700):
        self.url, self.language, self.diarize = url, language, diarize
        self.on_partial, self.on_final = on_partial, on_final
        self.endpointing_ms = endpointing_ms
        self.lag = 0.0
        self.error: str | None = None
        self._q: asyncio.Queue[bytes | None] = asyncio.Queue(maxsize=600)  # ~60 s backlog
        self._offset = 0.0           # seconds streamed in earlier connections
        self._sent = 0               # bytes sent on the current connection
        self._partial = ""
        self._task: asyncio.Task | None = None

    def start(self) -> None:
        self._task = asyncio.create_task(self._run())

    def feed(self, chunk: bytes) -> None:
        try:
            self._q.put_nowait(chunk)
        except asyncio.QueueFull:           # engine stalled: drop oldest, keep going live
            self._q.get_nowait()
            self._q.put_nowait(chunk)

    async def close(self) -> None:
        try:
            self._q.put_nowait(None)
        except asyncio.QueueFull:                   # engine stalled: make room for the end marker
            self._q.get_nowait()
            self._q.put_nowait(None)
        if self._task:
            try:
                await asyncio.wait_for(self._task, 15)
            except asyncio.TimeoutError:
                self._task.cancel()

    async def _run(self) -> None:
        backoff = 0.5
        async with aiohttp.ClientSession() as session:
            while True:
                try:
                    finished = await self._connection(session)
                    if finished:
                        return
                except (aiohttp.ClientError, asyncio.TimeoutError, ConnectionError) as e:
                    self.error = f"{type(e).__name__}: {e}"
                await asyncio.sleep(backoff)
                backoff = min(backoff * 2, 5)

    async def _connection(self, session: aiohttp.ClientSession) -> bool:
        """Run one WebSocket connection. Returns True when the stream ended cleanly."""
        async with session.ws_connect(self.url, max_msg_size=0, heartbeat=20) as ws:
            await ws.receive_json()  # session.created
            await ws.send_json({"type": "session.update", "session": {
                "sample_rate": 16000, "language": self.language, "speaker_diarization": self.diarize,
                "word_timestamps": True, "endpointing_ms": self.endpointing_ms}})
            self.error = None
            self._sent = 0
            t0 = time.monotonic()
            committed = asyncio.Event()
            recv = asyncio.create_task(self._recv(ws, t0, committed))
            try:
                while True:
                    chunk = await self._q.get()
                    if chunk is None:
                        await ws.send_json({"type": "input_audio_buffer.commit"})
                        try:
                            await asyncio.wait_for(committed.wait(), 10)
                        except asyncio.TimeoutError:
                            pass
                        return True
                    await ws.send_bytes(chunk)
                    self._sent += len(chunk)
            finally:
                self._offset += self._sent / 32000
                recv.cancel()

    async def _recv(self, ws: aiohttp.ClientWebSocketResponse, t0: float, committed: asyncio.Event) -> None:
        async for m in ws:
            if m.type != aiohttp.WSMsgType.TEXT:
                break
            d = json.loads(m.data)
            kind = d.get("type", "")
            if "audio_processed" in d:
                lag = (time.monotonic() - t0) - d["audio_processed"]
                self.lag = lag if self.lag == 0 else 0.9 * self.lag + 0.1 * max(lag, 0)
            if kind.endswith("transcription.delta"):
                if d.get("delta"):
                    self._partial += d["delta"]
                    await self.on_partial(self._partial.strip())
            elif kind.endswith("transcription.completed"):
                words = [dict(w, start=w["start"] + self._offset, end=w["end"] + self._offset)
                         for w in d.get("words", [])]
                self._partial = ""
                await self.on_partial("")
                if d.get("transcript", "").strip():
                    await self.on_final(d["transcript"], words)
            elif kind == "input_audio_buffer.committed":
                committed.set()
            elif kind == "error":
                self.error = d.get("error", {}).get("message") or d.get("message") or "engine error"
