"""Transcript model: segments, speaker registry, echo filter, persistence and exports."""
from __future__ import annotations

import bisect
import json
import re
from dataclasses import dataclass, field
from pathlib import Path

from . import security
from .romaji import ruby, to_romaji

_CJK = re.compile(r"[\u3040-\u30ff\u3400-\u9fff\u3000-\u303f\uff00-\uffef]")


def join_text(a: str, b: str) -> str:
    """Join two lines of speech: no space between Japanese/Chinese text, a space otherwise."""
    return a + b if (a and _CJK.match(a[-1])) or (b and _CJK.match(b[0])) else a + " " + b

MIC, SYS = "mic", "sys"

# A pause longer than this (seconds) between two lines from the same speaker starts a new line/paragraph.
PAUSE_GAP = 2.0


@dataclass
class Segment:
    id: int
    channel: str          # "mic" | "sys"
    speaker: str          # stable key: "you", "sys:1", "sys:2", ...
    text: str
    start: float          # seconds since session start
    end: float
    romaji: str = ""      # Hepburn reading, only for Japanese text
    ruby: list = field(default_factory=list)   # [[surface, furigana], ...] when the text has kanji
    lang: str = ""        # 'id' | 'ja' | 'en' when known (Whisper mode), else ''

    def to_dict(self) -> dict:
        return {
            "id": self.id,
            "channel": self.channel,
            "speaker": self.speaker,
            "text": self.text,
            "start": self.start,
            "end": self.end,
            "romaji": self.romaji,
            "ruby": [list(pair) for pair in self.ruby] if self.ruby else [],
            "lang": self.lang,
        }


_NORM_RE = re.compile(r"[^a-z0-9' ]+")


def _norm(s: str) -> str:
    return _NORM_RE.sub("", s.lower()).strip()


_ECHO_TOKEN = re.compile(r"[a-z0-9']+|[\u3040-\u30ff\u3400-\u9fff]+")


def echo_tokens(s: str) -> list[str]:
    """Words for the echo check: Latin words as they are, Japanese as character pairs (it has no spaces)."""
    out: list[str] = []
    for tok in _ECHO_TOKEN.findall(s.lower()):
        if _CJK.match(tok[0]):
            out += [tok[i:i + 2] for i in range(max(len(tok) - 1, 1))]
        else:
            out.append(tok)
    return out


def split_by_speaker(text: str, words: list[dict]) -> list[tuple[int | None, str, float, float]]:
    """Split one final into runs of consecutive same-speaker words.

    Returns (raw_speaker, text, start, end). Uses the punctuated `text` when the
    token count matches the word list, otherwise falls back to joining words.
    """
    if not words:
        return [(None, text.strip(), 0.0, 0.0)] if text.strip() else []
    runs: list[list[dict]] = []
    for w in words:
        if runs and runs[-1][0].get("speaker") == w.get("speaker"):
            runs[-1].append(w)
        else:
            runs.append([w])
    tokens = text.split()
    aligned = len(tokens) == len(words)
    out, i = [], 0
    for run in runs:
        n = len(run)
        chunk = " ".join(tokens[i:i + n]) if aligned else " ".join(w["word"] for w in run)
        i += n
        out.append((run[0].get("speaker"), chunk.strip(), float(run[0]["start"]), float(run[-1]["end"])))
    return out


@dataclass
class Transcript:
    session_id: str
    title: str = "Untitled meeting"
    segments: list[Segment] = field(default_factory=list)
    names: dict[str, str] = field(default_factory=dict)       # speaker key -> display name
    _ordinals: dict[str, int] = field(default_factory=dict)   # raw "sys:<id>" -> 1..n by first appearance
    _next_id: int = 0
    persist_path: Path | None = None

    # ---- speakers -------------------------------------------------------
    def speaker_key(self, channel: str, raw: int | None) -> str:
        if channel == MIC:
            return "you"
        if raw is None:
            return "others"
        k = f"sys:{raw}"
        if k not in self._ordinals:
            self._ordinals[k] = len(self._ordinals) + 1
        return f"sys:{self._ordinals[k]}"

    def display_name(self, key: str) -> str:
        if key in self.names:
            return self.names[key]
        if key == "you":
            return "You"
        if key == "others":
            return "Others"
        return f"Speaker {key.split(':')[1]}"

    def rename(self, key: str, name: str) -> None:
        name = name.strip()
        if name:
            self.names[key] = name
        else:
            self.names.pop(key, None)
        self._save_meta()

    def speaker_summary(self) -> list[dict]:
        words: dict[str, int] = {}
        for s in self.segments:
            words[s.speaker] = words.get(s.speaker, 0) + len(s.text.split())
        total = sum(words.values()) or 1

        def order(k: str) -> tuple[int, int]:
            return (0, 0) if k == "you" else (1, int(k.split(":")[1])) if k.startswith("sys:") else (2, 0)

        return [{"key": k, "name": self.display_name(k), "words": words[k], "share": words[k] / total}
                for k in sorted(words, key=order)]

    # ---- adding ---------------------------------------------------------
    def is_echo(self, seg: Segment, window: float = 4.0, coverage: float = 0.7) -> bool:
        """A mic segment whose words are (mostly) what the system channel said around the same time.

        Word coverage instead of whole-string similarity: the two channels split sentences at
        different points, so the same speech rarely yields identical segment texts.
        """
        if seg.channel != MIC:
            return False
        mine = echo_tokens(seg.text)
        if len(mine) < 3:
            return False
        pool: dict[str, int] = {}
        lo = seg.start - window
        hi = seg.end + window
        for o in self.segments:
            if o.start > hi:
                break
            if o.channel == SYS and o.end >= lo:
                for w in echo_tokens(o.text):
                    pool[w] = pool.get(w, 0) + 1
        hit = 0
        for w in mine:
            if pool.get(w, 0) > 0:
                pool[w] -= 1
                hit += 1
        return hit / len(mine) >= coverage

    def add_final(self, channel: str, text: str, words: list[dict]) -> list[Segment]:
        added: list[Segment] = []
        for raw, chunk, start, end in split_by_speaker(text, words):
            if not chunk:
                continue
            lang = next((w["lang"] for w in words if w.get("lang") and float(w["start"]) == start), "")
            seg = Segment(self._next_id, channel, self.speaker_key(channel, raw), chunk, start, end, to_romaji(chunk), lang=lang, ruby=ruby(chunk))
            if self.is_echo(seg):
                continue
            self._next_id += 1
            if not self.segments or (seg.start, seg.id) >= (self.segments[-1].start, self.segments[-1].id):
                self.segments.append(seg)
            else:
                idx = bisect.bisect_right(self.segments, (seg.start, seg.id), key=lambda s: (s.start, s.id))
                self.segments.insert(idx, seg)
            added.append(seg)
            self._append(seg)
        return added

    # ---- persistence ----------------------------------------------------
    def _append(self, seg: Segment) -> None:
        if self.persist_path:
            security.private_mkdir(self.persist_path.parent)
            with security.open_private_append(self.persist_path) as f:
                f.write(json.dumps(seg.to_dict()) + "\n")

    def _save_meta(self) -> None:
        if self.persist_path:
            meta = self.persist_path.with_name("meta.json")
            security.private_mkdir(meta.parent)
            meta.write_text(json.dumps({"title": self.title, "names": self.names}, indent=2))
            meta.chmod(0o600)

    def set_title(self, title: str) -> None:
        self.title = title.strip() or "Untitled meeting"
        self._save_meta()

    def snapshot(self) -> dict:
        speakers = self.speaker_summary()
        return {
            "session_id": self.session_id, "title": self.title,
            "segments": [s.to_dict() for s in self.segments],
            "names": {s["key"]: s["name"] for s in speakers},
            "speakers": speakers,
        }

    # ---- exports --------------------------------------------------------
    def _turns(self, gap: float = PAUSE_GAP) -> list[dict]:
        turns: list[dict] = []
        for s in self.segments:
            if turns and turns[-1]["speaker"] == s.speaker and s.start - turns[-1]["end"] <= gap:
                turns[-1]["text"] = join_text(turns[-1]["text"], s.text)
                turns[-1]["romaji"] = (turns[-1]["romaji"] + " " + s.romaji).strip()
                turns[-1]["end"] = s.end
            else:
                turns.append({"speaker": s.speaker, "text": s.text, "romaji": s.romaji, "start": s.start, "end": s.end})
        return turns

    def export(self, fmt: str) -> tuple[str, str]:
        """Return (content, mime)."""
        if fmt == "json":
            return json.dumps(self.snapshot(), indent=2), "application/json"
        turns = self._turns()
        if fmt == "md":
            lines = [f"# {self.title}", ""]
            for t in turns:
                lines += [f"**{self.display_name(t['speaker'])}** · {_clock(t['start'])}", "", t["text"], ""]
                if t["romaji"]:
                    lines += [f"*{t['romaji']}*", ""]
            return "\n".join(lines), "text/markdown"
        if fmt == "srt":
            out = []
            for i, t in enumerate(turns, 1):
                out += [str(i), f"{_srt(t['start'])} --> {_srt(max(t['end'], t['start'] + 0.5))}",
                        f"{self.display_name(t['speaker'])}: {t['text']}" + (f"\n{t['romaji']}" if t["romaji"] else ""), ""]
            return "\n".join(out), "application/x-subrip"
        if fmt == "txt":
            return "\n".join(f"[{_clock(t['start'])}] {self.display_name(t['speaker'])}: {t['text']}"
                             + (f"\n    {t['romaji']}" if t["romaji"] else "") for t in turns) + "\n", "text/plain"
        raise ValueError(f"unknown format {fmt!r}")


def _clock(sec: float) -> str:
    sec = int(sec)
    h, m, s = sec // 3600, sec % 3600 // 60, sec % 60
    return f"{h}:{m:02d}:{s:02d}" if h else f"{m:02d}:{s:02d}"


def _srt(sec: float) -> str:
    ms = int(round(sec * 1000))
    h, ms = divmod(ms, 3600_000)
    m, ms = divmod(ms, 60_000)
    s, ms = divmod(ms, 1000)
    return f"{h:02d}:{m:02d}:{s:02d},{ms:03d}"
