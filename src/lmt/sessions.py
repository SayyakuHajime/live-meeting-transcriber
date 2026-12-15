"""Read-only access to saved sessions (`<data>/sessions/<id>/transcript.jsonl` + `meta.json`).

Used by the HTTP API (`/api/sessions`) so clients (phone widgets, a "recent meeting" card) can list past
meetings without touching the files. A session that is still recording is served from memory instead.
"""
from __future__ import annotations

import json
import os
import re
import stat
import threading
import time
from dataclasses import fields
from pathlib import Path

from .transcript import Segment, Transcript

SESSION_ID = re.compile(r"^\d{4}-\d{2}-\d{2}_\d{6}$")      # %Y-%m-%d_%H%M%S, the name Pipeline.start gives a folder
_SEGMENT_KEYS = {f.name for f in fields(Segment)}
_REQUIRED_SEGMENT_KEYS = frozenset({"id", "channel", "speaker", "text", "start", "end"})

# Finished-session summary cache:
#   (root_path, session_id) -> ((session_id, meta_mtime_ns, meta_size, transcript_mtime_ns, transcript_size), summary)
_SUMMARY_CACHE_MAX = 1024
_SUMMARY_CACHE: dict[tuple[str, str], tuple[tuple[str, int | None, int, int, int], dict]] = {}
_SUMMARY_CACHE_LOCK = threading.Lock()


def clear_cache() -> None:
    """Clear the finished-session summary cache (mainly for tests and benchmarks)."""
    with _SUMMARY_CACHE_LOCK:
        _SUMMARY_CACHE.clear()


def is_session_id(value: str) -> bool:
    return bool(SESSION_ID.fullmatch(value))        # `$` would also accept a trailing newline


def _read_segments(path: Path) -> list[Segment]:
    """Tolerant reader: a crash can leave a half-written last line, and old sessions lack newer fields."""
    out: list[Segment] = []
    try:
        with path.open(encoding="utf-8") as f:
            for line in f:
                try:
                    d = json.loads(line)
                    out.append(Segment(**{k: v for k, v in d.items() if k in _SEGMENT_KEYS}))
                except (ValueError, TypeError):
                    continue
    except OSError:
        return out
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


def _summarize_disk(root: Path, root_key: str, sid: str) -> dict | None:
    """Return a finished-session summary from cache when file stats match, else parse once and cache."""
    folder = root / sid
    transcript_path = folder / "transcript.jsonl"
    cache_slot = (root_key, sid)
    try:
        t_st = os.stat(transcript_path)
    except OSError:
        with _SUMMARY_CACHE_LOCK:
            _SUMMARY_CACHE.pop(cache_slot, None)
        return None
    if not stat.S_ISREG(t_st.st_mode):
        with _SUMMARY_CACHE_LOCK:
            _SUMMARY_CACHE.pop(cache_slot, None)
        return None

    meta_path = folder / "meta.json"
    try:
        m_st = os.stat(meta_path)
        meta_mtime_ns: int | None = m_st.st_mtime_ns
        meta_size = m_st.st_size
    except OSError:
        meta_mtime_ns = None
        meta_size = 0

    sig = (sid, meta_mtime_ns, meta_size, t_st.st_mtime_ns, t_st.st_size)
    with _SUMMARY_CACHE_LOCK:
        hit = _SUMMARY_CACHE.get(cache_slot)
        if hit is not None and hit[0] == sig:
            cached = hit[1]
            return {**cached, "languages": list(cached["languages"])}

    title = "Untitled meeting"
    if meta_mtime_ns is not None:
        try:
            meta = json.loads(meta_path.read_text(encoding="utf-8"))
            if isinstance(meta, dict):
                title = meta.get("title") or "Untitled meeting"
        except (OSError, ValueError):
            pass

    seg_count = 0
    words = 0
    max_end: float | None = None
    speakers: set[str] = set()
    languages: set[str] = set()
    try:
        with transcript_path.open(encoding="utf-8") as f:
            for line in f:
                try:
                    d = json.loads(line)
                except ValueError:
                    continue
                if not isinstance(d, dict) or not _REQUIRED_SEGMENT_KEYS.issubset(d):
                    continue
                text = d["text"]
                end = d["end"]
                if not isinstance(text, str) or not isinstance(end, (int, float)):
                    continue
                seg_count += 1
                words += len(text.split())
                if max_end is None or end > max_end:
                    max_end = end
                speakers.add(d["speaker"])
                lang = d.get("lang")
                if lang:
                    languages.add(lang)
    except OSError:
        return None

    started = time.mktime(time.strptime(sid, "%Y-%m-%d_%H%M%S"))
    result = {
        "id": sid,
        "title": title,
        "started_at": started,
        "duration": round(max_end if max_end is not None else 0.0, 1),
        "segments": seg_count,
        "words": words,
        "speakers": len(speakers),
        "languages": sorted(languages),
        "live": False,
    }
    with _SUMMARY_CACHE_LOCK:
        if len(_SUMMARY_CACHE) >= _SUMMARY_CACHE_MAX and cache_slot not in _SUMMARY_CACHE:
            _SUMMARY_CACHE.clear()
        _SUMMARY_CACHE[cache_slot] = (sig, result)
    return {**result, "languages": list(result["languages"])}


def list_sessions(data_dir: Path, limit: int = 50, live: Transcript | None = None) -> list[dict]:
    """Newest first. `live` replaces the on-disk copy of the session being recorded right now."""
    root = data_dir / "sessions"
    ids: list[str] = []
    try:
        with os.scandir(root) as it:
            for entry in it:
                if is_session_id(entry.name) and entry.is_dir():
                    ids.append(entry.name)
    except OSError:
        pass
    ids.sort(reverse=True)
    if live and live.session_id not in ids:
        ids.insert(0, live.session_id)
    root_key = str(root)
    out: list[dict] = []
    for sid in ids[:max(limit, 0)]:
        if live and sid == live.session_id:
            out.append(summary(live, live=True))
        else:
            item = _summarize_disk(root, root_key, sid)
            if item is not None:
                out.append(item)
    return out
