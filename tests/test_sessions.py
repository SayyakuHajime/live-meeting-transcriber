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


def test_list_sessions_cache_hits_and_invalidates_on_file_changes(data, monkeypatch):
    import os

    sessions.clear_cache()
    opens = 0
    real_open = Path.open

    def counting_open(self, *args, **kwargs):
        nonlocal opens
        if self.name == "transcript.jsonl":
            opens += 1
        return real_open(self, *args, **kwargs)

    monkeypatch.setattr(Path, "open", counting_open)

    # First call parses both finished sessions from disk.
    first = sessions.list_sessions(data)
    assert opens == 2

    # Repeated poll does zero JSONL disk parsing.
    second = sessions.list_sessions(data)
    assert opens == 2 and second == first

    # Mutating a returned summary must not corrupt the cached entry.
    second[0]["title"] = "Mutated"
    second[0]["languages"].append("zz")
    third = sessions.list_sessions(data)
    assert opens == 2 and third[0]["title"] == "Untitled meeting" and third[0]["languages"] == ["ja"]

    # Modifying transcript.jsonl (append a new segment) invalidates only that session.
    sid_old = "2026-12-03_200449"
    tpath = data / "sessions" / sid_old / "transcript.jsonl"
    with real_open(tpath, "a", encoding="utf-8") as f:
        f.write(json.dumps(seg(2, "sys:2", "one more line", 6, 8, lang="id")) + "\n")
    updated = sessions.list_sessions(data)
    assert opens == 3
    old_item = next(s for s in updated if s["id"] == sid_old)
    assert old_item["segments"] == 3 and old_item["words"] == 8 and old_item["languages"] == ["en", "id"]

    # Modifying meta.json (or adding it when previously missing) invalidates only that session.
    sid_new = "2026-12-05_101500"
    mpath = data / "sessions" / sid_new / "meta.json"
    mpath.write_text(json.dumps({"title": "Renamed class"}))
    updated2 = sessions.list_sessions(data)
    assert opens == 4
    assert next(s for s in updated2 if s["id"] == sid_new)["title"] == "Renamed class"

    # Touching meta.json mtime with same-length title still invalidates.
    st = mpath.stat()
    mpath.write_text(json.dumps({"title": "Changed class"}))
    os.utime(mpath, ns=(st.st_atime_ns, st.st_mtime_ns + 1_000_000))
    updated3 = sessions.list_sessions(data)
    assert opens == 5
    assert next(s for s in updated3 if s["id"] == sid_new)["title"] == "Changed class"

    # Live session is always served from memory and never hits or pollutes the disk cache.
    live = Transcript(sid_old, title="Live override")
    live.segments.append(sessions.Segment(0, "sys", "sys:1", "fresh live words", 0.0, 2.5))
    with_live = sessions.list_sessions(data, live=live)
    assert opens == 5
    live_item = next(s for s in with_live if s["id"] == sid_old)
    assert live_item["live"] is True and live_item["title"] == "Live override" and live_item["words"] == 3

    # After live ends, the cached on-disk summary is still intact.
    after_live = sessions.list_sessions(data)
    assert opens == 5
    assert next(s for s in after_live if s["id"] == sid_old)["live"] is False
