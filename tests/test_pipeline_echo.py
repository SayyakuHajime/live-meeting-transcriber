import asyncio
import time

from lmt.pipeline import Pipeline
from lmt.transcript import MIC, SYS, Transcript


def W(text, spk, t0):
    return [{"word": w, "speaker": spk, "start": t0 + i * .4, "end": t0 + i * .4 + .3} for i, w in enumerate(text.split())]


async def test_mic_final_arriving_before_system_final_is_still_dropped_as_echo():
    sent = []

    async def broadcast(m): sent.append(m)
    p = Pipeline.__new__(Pipeline)
    p.broadcast, p.echo_delay, p._tasks, p._pending, p._flush = broadcast, 0.15, [], set(), asyncio.Event()
    p._streams = {MIC: object(), SYS: object()}
    p._sys_voice = time.monotonic()                  # the meeting is talking
    p.transcript = Transcript("s")
    text = "the committee approved the new budget yesterday afternoon"
    await p._final(MIC)(text, W(text, 0, 5))        # mic final comes FIRST (the race)
    await p._final(SYS)(text, W(text, 1, 5.1))
    await asyncio.gather(*p._pending)
    assert [s.channel for s in p.transcript.segments] == [SYS]


async def test_real_mic_speech_is_committed_after_the_delay():
    async def broadcast(m): pass
    p = Pipeline.__new__(Pipeline)
    p.broadcast, p.echo_delay, p._tasks, p._pending, p._flush = broadcast, 0.05, [], set(), asyncio.Event()
    p._streams = {MIC: object(), SYS: object()}
    p._sys_voice = time.monotonic()                  # the meeting is talking
    p.transcript = Transcript("s")
    text = "sorry could you repeat the last question please"
    await p._final(MIC)(text, W(text, 0, 5))
    assert p.transcript.segments == []              # held back during the echo window
    await asyncio.gather(*p._pending)
    assert [s.speaker for s in p.transcript.segments] == ["you"]


async def test_stop_flushes_held_mic_finals_immediately():
    async def broadcast(m): pass
    p = Pipeline.__new__(Pipeline)
    p.broadcast, p.echo_delay, p._tasks, p._pending, p._flush = broadcast, 30, [], set(), asyncio.Event()
    p._streams = {MIC: object(), SYS: object()}
    p._sys_voice = time.monotonic()                  # the meeting is talking
    p.transcript = Transcript("s")
    text = "last words before I hit stop"
    await p._final(MIC)(text, W(text, 0, 5))
    assert p.transcript.segments == []
    p._flush.set()                                  # what stop() does
    await asyncio.wait_for(asyncio.gather(*p._pending), 1)
    assert [s.speaker for s in p.transcript.segments] == ["you"]


async def test_mic_final_is_committed_at_once_when_the_meeting_is_silent():
    async def broadcast(m): pass
    p = Pipeline.__new__(Pipeline)
    p.broadcast, p.echo_delay, p._tasks, p._pending, p._flush = broadcast, 30, [], set(), asyncio.Event()
    p._streams = {MIC: object(), SYS: object()}
    p._sys_voice = time.monotonic() - 60             # nobody spoke on the system channel for a minute
    p.transcript = Transcript("s")
    text = "just talking to myself here no echo possible"
    await p._final(MIC)(text, W(text, 0, 5))
    assert [s.speaker for s in p.transcript.segments] == ["you"]
