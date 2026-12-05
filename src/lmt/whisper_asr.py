"""Whisper-based live stream for mixed Indonesian / Japanese / English speech.

Same surface as `AsrStream` (start / feed / close / lag / error), but utterances are cut by a
Silero VAD (language independent) and each one is read by Whisper, which picks its language per
utterance. There is no speaker diarization here: the mic is "You", the system channel "Others".
"""
from __future__ import annotations

import asyncio
import time
from collections.abc import Awaitable, Callable

from .refine import Refiner

RATE = 16000
BYTES_PER_SEC = RATE * 2

Partial = Callable[[str], Awaitable[None]]
Final = Callable[[str, list[dict]], Awaitable[None]]


class UtteranceCutter:
    """Cuts a PCM stream into finished utterances (pause >= `silence` s) plus one open tail."""

    def __init__(self, *, silence: float = 0.45, max_utterance: float = 10.0, min_speech: float = 0.25):
        self.silence, self.max_utterance, self.min_speech = silence, max_utterance, min_speech
        self.buf = bytearray()
        self.base = 0.0                      # seconds (stream time) of buf[0]

    MAX_SECONDS = 30.0      # if the GPU stalls, drop the oldest audio instead of growing without bound

    def add(self, chunk: bytes) -> None:
        self.buf += chunk
        extra = len(self.buf) - int(self.MAX_SECONDS * BYTES_PER_SEC)
        if extra > 0:
            del self.buf[: extra - extra % 2]
            self.base += (extra - extra % 2) / BYTES_PER_SEC

    @property
    def seconds(self) -> float:
        return len(self.buf) / BYTES_PER_SEC

    def poll(self) -> tuple[list[tuple[float, float, bytes]], tuple[float, bytes] | None]:
        """-> (finished [(start, end, pcm)], open (start, pcm) | None). Finished ones are consumed."""
        import numpy as np
        from faster_whisper.vad import VadOptions, get_speech_timestamps

        if len(self.buf) < BYTES_PER_SEC // 4:
            return [], None
        audio = np.frombuffer(bytes(self.buf), dtype=np.int16).astype(np.float32) / 32768.0
        pad = int(0.1 * RATE)               # the VAD pads span ends by this much; real silence is shorter by it
        spans = get_speech_timestamps(audio, VadOptions(
            min_silence_duration_ms=int(self.silence * 1000), speech_pad_ms=100,
            min_speech_duration_ms=int(self.min_speech * 1000), max_speech_duration_s=self.max_utterance))
        total = len(audio)
        done, tail = [], None
        consumed = 0
        for i, sp in enumerate(spans):
            a, b = int(sp["start"]), int(sp["end"])
            closed = total - (b - pad) >= self.silence * RATE or i < len(spans) - 1
            if closed:
                done.append((self.base + a / RATE, self.base + b / RATE, bytes(self.buf[a * 2: b * 2])))
                consumed = b
            else:
                tail = (self.base + a / RATE, bytes(self.buf[a * 2:]))
        if tail is None:                      # nothing in progress: keep only a short lead-in
            consumed = max(consumed, total - RATE // 2)
        else:
            consumed = min(consumed, int((tail[0] - self.base) * RATE))
        if consumed > 0:
            del self.buf[: consumed * 2]
            self.base += consumed / RATE
        return done, tail

    def flush(self) -> list[tuple[float, float, bytes]]:
        """End of stream: whatever speech is still open becomes a finished utterance."""
        done, tail = self.poll()
        if tail and len(tail[1]) >= self.min_speech * BYTES_PER_SEC:
            done.append((tail[0], tail[0] + len(tail[1]) / BYTES_PER_SEC, tail[1]))
        self.buf.clear()
        return done


class WhisperStream:
    def __init__(self, refiner: Refiner, *, on_partial: Partial, on_final: Final, partial_every: float = 1.5):
        self.refiner, self.on_partial, self.on_final = refiner, on_partial, on_final
        self.partial_every = partial_every
        self.cutter = UtteranceCutter()
        self.lag = 0.0
        self.error: str | None = None
        self._lang: str | None = None
        self._partial_cost = 0.0
        self._closing = False
        self._task: asyncio.Task | None = None

    def start(self) -> None:
        self._task = asyncio.create_task(self._run())

    def feed(self, chunk: bytes) -> None:
        self.cutter.add(chunk)

    async def close(self) -> None:
        self._closing = True
        if self._task:
            try:
                await asyncio.wait_for(self._task, 20)
            except asyncio.TimeoutError:
                self._task.cancel()

    async def _read(self, pcm: bytes, partial: bool = False) -> list[dict] | None:
        """Pieces for `pcm`; None when a partial was skipped because the GPU was busy."""
        t0 = time.monotonic()
        pieces = await (self.refiner.partial(pcm, self._lang) if partial else self.refiner.transcribe(pcm, self._lang))
        if pieces is None:
            if partial:
                return None
            self.error = self.refiner.error or "whisper failed"
            return []
        self.error = None
        if pieces:
            self._lang = pieces[-1]["lang"]
        self.lag = 0.8 * self.lag + 0.2 * (time.monotonic() - t0 + self.cutter.silence)
        return pieces

    async def _emit(self, start: float, end: float, pcm: bytes) -> None:
        pieces = await self._read(pcm)
        await self.on_partial("")
        for p in pieces:        # one final per language stretch, so each can be coloured and labelled on its own
            a, b = start + p["start"], min(start + p["end"], end)
            await self.on_final(p["text"], [{"word": p["text"], "speaker": None, "start": a, "end": max(b, a),
                                             "lang": p["lang"]}])

    def _interval(self) -> float:
        """Seconds between live partials: at least `partial_every`, and long enough that partials use at most
        about a third of the GPU (they cost as much as finals but only matter while someone is mid-sentence)."""
        return min(max(self.partial_every, 3.0 * self._partial_cost), 4.0)

    async def _run(self) -> None:
        last_partial, shown = 0.0, False
        while True:
            closing = self._closing
            if closing:
                finished, tail = self.cutter.flush(), None
            else:
                finished, tail = self.cutter.poll()      # ~4 ms for 10 s of audio; inline, so add() never races it
            for start, end, pcm in finished:
                await self._emit(start, end, pcm)
                shown = False
            if closing:
                return
            now = time.monotonic()
            if tail and len(tail[1]) >= BYTES_PER_SEC and now - last_partial >= self._interval():
                t0 = time.monotonic()
                pieces = await self._read(tail[1], partial=True)
                if pieces is not None:          # None = GPU busy: try again on the next tick
                    last_partial = time.monotonic()
                    cost = last_partial - t0
                    self._partial_cost = cost if not self._partial_cost else 0.7 * self._partial_cost + 0.3 * cost
                    if text := " ".join(p["text"] for p in pieces):
                        await self.on_partial(text)
                        shown = True
            elif tail is None and shown:
                await self.on_partial("")
                shown = False
            await asyncio.sleep(0.25)
