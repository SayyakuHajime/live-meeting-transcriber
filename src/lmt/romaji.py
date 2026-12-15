"""Romaji for Japanese text (Hepburn, via cutlet + unidic-lite). Empty string when the text has no Japanese."""
from __future__ import annotations

import re

_JA = re.compile(r"[\u3040-\u30ff\u3400-\u9fff]")
_WO = re.compile(r"\bwo\b")
_cutlet = None
_broken = False


def has_japanese(text: str) -> bool:
    return bool(_JA.search(text))


def to_romaji(text: str) -> str:
    """'おれは笑顔で死ぬからよ！' -> 'ore wa egao de shinu kara yo!'"""
    global _cutlet, _broken
    if _broken or not has_japanese(text):
        return ""
    try:
        if _cutlet is None:
            import cutlet
            # use_foreign_spelling=False: コンピューター -> "konpyuutaa" (the sound), not "computer"
            _cutlet = cutlet.Cutlet(use_foreign_spelling=False)
        out = _cutlet.romaji(text)
    except Exception:  # missing dictionary, odd input: captions must never fail because of romaji
        _broken = True
        return ""
    out = _WO.sub("o", out)                    # standard Hepburn writes を as "o"
    return out.lower()


_KANJI = re.compile(r"[\u3400-\u9fff々]")
_tagger = None


def _hira(s: str) -> str:
    return "".join(chr(ord(c) - 0x60) if "\u30a1" <= c <= "\u30f6" else c for c in s)


def ruby(text: str) -> list[list[str]]:
    """Furigana pieces: 'もう聞きましょう' -> [['もう',''],['聞','き'],['き',''],['ましょう','']].

    Each piece is [surface, reading]; reading is '' unless the piece is kanji. Okurigana stays
    outside the ruby. Empty list when the text has no kanji.
    """
    global _tagger
    if not _KANJI.search(text):
        return []
    try:
        if _tagger is None:
            import fugashi
            _tagger = fugashi.Tagger()
        out: list[list[str]] = []
        for w in _tagger(text):
            surf = w.surface
            if w.white_space:                       # fugashi drops spaces; keep them between Latin words
                out.append([w.white_space, ""])
            kana = _hira(getattr(w.feature, "kana", "") or "")
            if not _KANJI.search(surf) or not kana or kana == "*":
                out.append([surf, ""])
                continue
            tail = ""
            while len(surf) > 1 and "\u3041" <= surf[-1] <= "\u309f" and kana.endswith(surf[-1]) and len(kana) > 1:
                tail, surf, kana = surf[-1] + tail, surf[:-1], kana[:-1]
            out.append([surf, kana])
            if tail:
                out.append([tail, ""])
        return out
    except Exception:  # captions must never fail because of furigana
        return []
