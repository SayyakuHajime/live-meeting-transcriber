"""Romaji for Japanese text (Hepburn, via cutlet + unidic-lite). Empty string when the text has no Japanese."""
from __future__ import annotations

import re

_JA = re.compile(r"[\u3040-\u30ff\u3400-\u9fff]")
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
    out = re.sub(r"\bwo\b", "o", out)          # standard Hepburn writes を as "o"
    return out.lower()
