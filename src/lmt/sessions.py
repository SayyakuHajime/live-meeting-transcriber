"""Read-only access to saved sessions (`<data>/sessions/<id>/transcript.jsonl` + `meta.json`).

Used by the HTTP API (`/api/sessions`) so clients (phone widgets, a "recent meeting" card) can list past
meetings without touching the files. A session that is still recording is served from memory instead.
"""
from __future__ import annotations

import json
import re
import time
from dataclasses import fields
from pathlib import Path

from .transcript import Segment, Transcript

SESSION_ID = re.compile(r"^\d{4}-\d{2}-\d{2}_\d{6}$")      # %Y-%m-%d_%H%M%S, the name Pipeline.start gives a folder
_SEGMENT_KEYS = {f.name for f in fields(Segment)}


def is_session_id(value: str) -> bool:
    return bool(SESSION_ID.fullmatch(value))        # `$` would also accept a trailing newline


def _read_segments(path: Path) -> list[Segment]:
    """Tolerant reader: a crash can leave a half-written last line, and old sessions lack newer fields."""
    out: list[Segment] = []
    try:
        lines = path.read_text(encoding="utf-8").splitlines()
    except OSError:
        return out
    for line in lines:
        try:
            d = json.loads(line)
            out.append(Segment(**{k: v for k, v in d.items() if k in _SEGMENT_KEYS}))
        except (ValueError, TypeError):
            continue
    return out


def load(data_dir: Path, session_id: str) -> Transcript | None:
    """The saved session as a (read-only) Transcript, or None if it does not exist. Rejects ids that are not
    session folder names, so `../` and friends never reach the filesystem."""
    if not is_session_id(session_id):
        return None
    folder = data_dir / "sessions" / session_id
    if not (folder / "transcript.jsonl").is_file():
        return None
    meta: dict = {}
    try:
        meta = json.loads((folder / "meta.json").read_text(encoding="utf-8"))
    except (OSError, ValueError):
        pass
    t = Transcript(session_id, title=meta.get("title") or "Untitled meeting", names=dict(meta.get("names") or {}))
    t.segments = sorted(_read_segments(folder / "transcript.jsonl"), key=lambda s: (s.start, s.id))
    return t


def summary(t: Transcript, live: bool = False) -> dict:
    words = sum(len(s.text.split()) for s in t.segments)
    started = time.mktime(time.strptime(t.session_id, "%Y-%m-%d_%H%M%S"))     # folder name is local time
    return {"id": t.session_id, "title": t.title, "started_at": started,
            "duration": round(max((s.end for s in t.segments), default=0.0), 1),
            "segments": len(t.segments), "words": words,
            "speakers": len({s.speaker for s in t.segments}),
            "languages": sorted({s.lang for s in t.segments if s.lang}), "live": live}


def list_sessions(data_dir: Path, limit: int = 50, live: Transcript | None = None) -> list[dict]:
    """Newest first. `live` replaces the on-disk copy of the session being recorded right now."""
    root = data_dir / "sessions"
    ids = sorted((p.name for p in root.iterdir() if p.is_dir() and is_session_id(p.name)), reverse=True) if root.is_dir() else []
    if live and live.session_id not in ids:
        ids.insert(0, live.session_id)
    out: list[dict] = []
    for sid in ids[:max(limit, 0)]:
        t = live if (live and sid == live.session_id) else load(data_dir, sid)
        if t:
            out.append(summary(t, live=bool(live and sid == live.session_id)))
    return out
