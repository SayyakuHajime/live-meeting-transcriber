import asyncio
import json
from types import SimpleNamespace

import pytest

from lmt import pipeline as pl
from lmt import sessions
from lmt.ambient import Ambient
from lmt.asr import AsrStream
from lmt.pipeline import Pipeline
from lmt.refine import Refiner
from lmt.server import App
from lmt.whisper_asr import BYTES_PER_SEC, UtteranceCutter
from lmt.whisper_worker import MAX_PCM_BYTES, valid_length


class FakeStream:
    instances: list = []

    def __init__(self, *a, **kw):
        self.closed, self.lag, self.error = False, 0.0, None
        FakeStream.instances.append(self)

    def start(self): pass
    def feed(self, chunk): pass

    async def close(self):
        self.closed = True


async def quiet_source(_name=None):
    while True:
        await asyncio.sleep(0.05)
        yield b"\0" * 3200


@pytest.fixture
def make(tmp_path, monkeypatch):
    FakeStream.instances = []
    monkeypatch.setattr(pl, "AsrStream", FakeStream)
    monkeypatch.setattr(pl.audio, "capture", lambda name: quiet_source())
    sent = []

    async def broadcast(m): sent.append(m)

    def build():
        return Pipeline(SimpleNamespace(status="ready", ws_url="ws://x"), tmp_path, broadcast), sent
    return build


async def test_two_simultaneous_starts_make_one_recording(make):
    p, sent = make()
    await asyncio.gather(p.start(mic="m", sys_src=None, language="en-US"), p.start(mic="m", sys_src=None, language="en-US"))
    assert len(FakeStream.instances) == 1 and p.recording
    assert sum(1 for m in sent if m["type"] == "recording" and m["recording"]) == 1
    await p.stop()


async def test_failed_start_leaves_nothing_behind(make):
    p, sent = make()
    p.transcript = None
    with pytest.raises(RuntimeError):
        await p.start(mic=None, sys_src=None, language="en-US", title="should not be saved")
    assert p.transcript is None and not p.recording
    assert not (p.data_dir / "sessions").exists()                       # no empty session folder either
    p.engine.status = "starting"
    with pytest.raises(RuntimeError):
        await p.start(mic="m", sys_src=None, language="en-US")
    assert not p.recording


async def test_start_that_breaks_midway_closes_what_it_opened(make, monkeypatch):
    p, sent = make()
    real = p.broadcast

    async def boom(m):
        if m["type"] == "recording":
            raise ConnectionError("client vanished")
        await real(m)
    p.broadcast = boom
    with pytest.raises(ConnectionError):
        await p.start(mic="m", sys_src=None, language="en-US")
    assert not p.recording and FakeStream.instances[0].closed and not p._tasks and not p._streams


async def test_stop_and_restart_within_a_second_use_different_folders(make):
    p, _ = make()
    await p.start(mic="m", sys_src=None, language="en-US")
    first = p.transcript.session_id
    await p.stop()
    (p.data_dir / "sessions" / first).mkdir(parents=True, exist_ok=True)   # what a persisted session leaves behind
    await p.start(mic="m", sys_src=None, language="en-US")
    assert p.transcript.session_id != first and sessions.is_session_id(p.transcript.session_id)
    await p.stop()


async def test_hung_flush_stage_does_not_skip_cancelling_the_tasks(make, monkeypatch):
    p, _ = make()
    await p.start(mic="m", sys_src=None, language="en-US")
    never = asyncio.get_running_loop().create_future()
    p._pending.add(asyncio.ensure_future(never))                       # a held mic commit that never finishes
    real = Pipeline._within
    monkeypatch.setattr(Pipeline, "_within", staticmethod(lambda coro, secs: real(coro, 0.05)))   # do not wait 5 s per stage
    tasks = list(p._tasks)
    await asyncio.wait_for(p.stop(), 5)
    assert all(t.done() for t in tasks) and FakeStream.instances[0].closed
    await asyncio.sleep(0)
    assert all(t.done() for t in list(p._pending))


async def test_recording_ends_by_itself_when_every_capture_dies(make, monkeypatch):
    async def dies(name=None):
        yield b"\0" * 3200                                              # parec exits after one chunk
    monkeypatch.setattr(pl.audio, "capture", lambda name: dies())
    p, sent = make()
    await p.start(mic="m", sys_src=None, language="en-US")
    for _ in range(100):
        if not p.recording:
            break
        await asyncio.sleep(0.05)
    assert not p.recording
    assert any(m["type"] == "warn" and "capture ended" in m["message"] for m in sent)


async def test_late_mic_commit_never_lands_in_the_next_session(make):
    p, _ = make()
    await p.start(mic="m", sys_src=None, language="en-US")
    old_cb = p._final("mic")
    await p.stop()
    await p.start(mic="m", sys_src=None, language="en-US")
    await old_cb("hello from the previous meeting", [{"word": w, "speaker": 0, "start": i, "end": i + .5} for i, w in enumerate("hello from the previous meeting".split())])
    assert p.transcript.segments == []
    await p.stop()


# ---- server ---------------------------------------------------------------------------
class SlowClient:
    def __init__(self, delay): self.delay, self.got, self.closed = delay, [], False
    async def send_str(self, data):
        await asyncio.sleep(self.delay)
        self.got.append(data)
    def force_close(self): self.closed = True


async def test_one_stalled_client_does_not_hold_up_the_others(monkeypatch):
    app = App.__new__(App)
    fast, stalled = SlowClient(0), SlowClient(60)
    app.clients = {fast, stalled}
    t0 = asyncio.get_running_loop().time()
    await app.broadcast({"type": "x"})
    assert asyncio.get_running_loop().time() - t0 < 3 and fast.got and stalled not in app.clients and stalled.closed


async def test_broadcast_without_clients_does_no_work():
    app = App.__new__(App)
    app.clients = set()
    await app.broadcast({"type": "levels", "bad": object()})            # would raise if it serialised


async def test_broadcast_serializes_once_for_multiple_clients(monkeypatch):
    import json
    from lmt import server

    calls = 0
    real_dumps = json.dumps

    def counting_dumps(*args, **kwargs):
        nonlocal calls
        calls += 1
        return real_dumps(*args, **kwargs)

    monkeypatch.setattr(server.json, "dumps", counting_dumps)
    app = App.__new__(App)
    c1, c2, c3 = SlowClient(0), SlowClient(0), SlowClient(0)
    app.clients = {c1, c2, c3}
    await app.broadcast({"type": "levels", "mic": 0.5})
    assert calls == 1 and c1.got == c2.got == c3.got and len(c1.got) == 1

    # Single-client fast path also serializes once and delivers identically.
    calls = 0
    c4 = SlowClient(0)
    app.clients = {c4}
    await app.broadcast({"type": "levels", "mic": 0.25})
    assert calls == 1 and c4.got == ['{"type": "levels", "mic": 0.25}']


async def test_start_message_with_bad_values_is_refused_with_an_error():
    app = App.__new__(App)
    sent = []

    async def broadcast(m): sent.append(m)
    app.broadcast = broadcast
    app.devices = {"mics": [{"name": "mic0"}], "monitors": [{"name": "spk0.monitor"}]}
    app.pipeline = SimpleNamespace(recording=False, transcript=None)
    app.language = "en-US"
    for bad in ({"type": "start", "language": "klingon"}, {"type": "start", "mic": "not-a-device"},
                {"type": "start", "sys": "x" * 5000}, {"type": "title", "title": "t" * 500}, {"type": "title", "title": 5}):
        sent.clear()
        app.pipeline.transcript = SimpleNamespace(set_title=lambda t: None, title="")
        await app.handle(bad)
        assert sent and sent[0]["type"] == "error", bad


# ---- refiner, worker, buffers ---------------------------------------------------------
async def test_refiner_status_survives_a_crashed_start_and_retries():
    r = Refiner()

    async def boom(): raise RuntimeError("no gpu")
    r._ready = asyncio.ensure_future(boom())
    await asyncio.sleep(0)
    assert r.status == "error"                                           # used to raise on every /api/status
    r2 = Refiner()
    r2.available = staticmethod(lambda: False)
    assert await r2.ensure() is False


def test_worker_refuses_implausible_frames():
    assert valid_length(3200) and valid_length(MAX_PCM_BYTES)
    assert not valid_length(0) and not valid_length(3) and not valid_length(MAX_PCM_BYTES + 2) and not valid_length(4_000_000_000)


def test_cutter_buffer_is_capped_and_the_timeline_stays_right():
    c = UtteranceCutter()
    for _ in range(40 * 10):                                             # 40 s of audio in 100 ms chunks
        c.add(b"\0" * 3200)
    assert len(c.buf) <= int(c.MAX_SECONDS * BYTES_PER_SEC)
    assert abs(c.base - 10.0) < 0.2                                      # the dropped 10 s moved the clock forward


async def test_closing_a_stream_whose_queue_is_full_still_ends_it():
    s = AsrStream.__new__(AsrStream)
    s._q = asyncio.Queue(maxsize=2)
    s._q.put_nowait(b"a"), s._q.put_nowait(b"b")
    s._task = None
    await s.close()
    items = [s._q.get_nowait() for _ in range(2)]
    assert items[-1] is None


def test_session_id_with_trailing_newline_is_not_a_session():
    assert sessions.is_session_id("2026-12-03_200449") and not sessions.is_session_id("2026-12-03_200449\n")


def test_ambient_started_at_zero_is_kept():
    a = Ambient()
    assert a.update(now=0.0, recording=True, started_at=0.0, lag=0.0, last_final=None)["started_at"] == 0.0
