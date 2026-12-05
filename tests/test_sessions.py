import json
from pathlib import Path

import pytest
from aiohttp import web
from aiohttp.test_utils import TestClient, TestServer

from lmt import sessions
from lmt.server import App
from lmt.transcript import Transcript


def write(data: Path, sid: str, lines: list, meta: dict | None = None):
    d = data / "sessions" / sid
    d.mkdir(parents=True)
    (d / "transcript.jsonl").write_text("\n".join(l if isinstance(l, str) else json.dumps(l) for l in lines) + "\n")
    if meta is not None:
        (d / "meta.json").write_text(json.dumps(meta))


def seg(i, speaker, text, start, end, **extra):
    return {"id": i, "channel": "sys", "speaker": speaker, "text": text, "start": start, "end": end, "romaji": "", **extra}


@pytest.fixture
def data(tmp_path):
    write(tmp_path, "2026-12-03_200449",
          [seg(0, "sys:1", "hello world", 0, 2), seg(1, "you", "hi there friend", 3, 5, lang="en"),
           '{"id": 2, "channel": "sys", "speak'],                                  # half-written last line from a crash
          {"title": "Zoom class", "names": {"sys:1": "Sensei"}})
    write(tmp_path, "2026-12-05_101500", [seg(0, "sys:1", "電子処方箋", 0, 4, lang="ja", ruby=[["電子", "でんし"]])])   # no meta.json
    (tmp_path / "sessions" / "not-a-session").mkdir()
    return tmp_path


def test_load_is_tolerant_old_fields_missing_and_bad_lines(data):
    t = sessions.load(data, "2026-12-03_200449")
    assert t.title == "Zoom class" and [s.text for s in t.segments] == ["hello world", "hi there friend"]
    assert t.segments[0].lang == "" and t.speaker_summary()[0]["name"] in ("You", "Sensei")
    assert sessions.load(data, "2026-12-05_101500").title == "Untitled meeting"


@pytest.mark.parametrize("bad", ["../x", "..", "2026-12-03_200449/../..", "nope", "2026-12-03_2004499", ""])
def test_ids_that_are_not_session_folders_never_touch_the_filesystem(data, bad):
    assert sessions.load(data, bad) is None


def test_list_is_newest_first_and_summarises(data):
    out = sessions.list_sessions(data)
    assert [s["id"] for s in out] == ["2026-12-05_101500", "2026-12-03_200449"]
    old = out[1]
    assert (old["title"], old["segments"], old["words"], old["speakers"], old["duration"], old["languages"], old["live"]) == \
           ("Zoom class", 2, 5, 2, 5.0, ["en"], False)
    assert out[0]["languages"] == ["ja"] and sessions.list_sessions(data, limit=1)[0]["id"] == "2026-12-05_101500"


def test_live_session_is_served_from_memory_and_flagged(data):
    live = Transcript("2026-12-06_090000")
    live.segments.append(sessions.Segment(0, "sys", "sys:1", "just now", 0.0, 1.0))
    out = sessions.list_sessions(data, live=live)
    assert out[0]["id"] == "2026-12-06_090000" and out[0]["live"] is True and out[0]["words"] == 2


async def test_http_endpoints(data):
    app_state = App.__new__(App)
    app_state.pipeline = type("P", (), {"data_dir": data, "transcript": None, "recording": False})()
    app = web.Application()
    app.add_routes([web.get("/api/sessions", app_state.sessions_list), web.get("/api/sessions/{id}", app_state.session_get),
                    web.get("/api/sessions/{id}/export", app_state.session_export)])
    async with TestClient(TestServer(app)) as c:
        r = await c.get("/api/sessions")
        assert r.status == 200 and len((await r.json())["sessions"]) == 2
        r = await c.get("/api/sessions/2026-12-03_200449")
        body = await r.json()
        assert r.status == 200 and body["title"] == "Zoom class" and len(body["segments"]) == 2
        r = await c.get("/api/sessions/2026-12-03_200449/export?fmt=txt")
        assert r.status == 200 and "hello world" in await r.text() and "zoom-class-2026-12-03_200449.txt" in r.headers["Content-Disposition"]
        assert (await c.get("/api/sessions/2026-12-03_200449/export?fmt=exe")).status == 400
        assert (await c.get("/api/sessions/2020-01-01_000000")).status == 404
        assert (await c.get("/api/sessions/..%2F..%2Fetc")).status == 404
        assert (await c.get("/api/sessions?limit=abc")).status == 400
