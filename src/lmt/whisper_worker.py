"""Whisper worker process: re-transcribes short utterances in Indonesian / Japanese / English.

Runs as its own process (`python -m lmt.whisper_worker`) because CTranslate2 needs the CUDA 12
libraries on LD_LIBRARY_PATH, which would break the nemo-speech engine if shared.

Protocol (binary, over stdin/stdout):
  request : struct "<II" (id << 8 | hint code, byte count) + that many bytes of 16 kHz mono
            s16le PCM. Hint code: 0 = none, 1 = id, 2 = ja, 3 = en (see HINTS).
  response: one JSON line {"id", "pieces": [{"text", "lang", "start", "end"}]} (or {"id", "error"}); the first line is
            {"ready": true}.
"""
from __future__ import annotations

import json
import os
import struct
import sys

ALLOWED = ("id", "ja", "en")
HINTS = {0: None, 1: "id", 2: "ja", 3: "en"}
MODEL = os.environ.get("LMT_WHISPER_MODEL", "large-v3-turbo")
JA_BIAS = 0.4                # pick Japanese from this probability up
MIN_DETECT_SECONDS = 0.6     # shorter clips: language detection is unreliable, reuse the hint


def pick_language(all_probs: list[tuple[str, float]], hint: str | None) -> str:
    """Most likely language among the allowed ones (Whisper knows ~99; we only expect three)."""
    probs = {code: p for code, p in all_probs if code in ALLOWED}
    if not probs:
        return hint or "id"
    # Whisper writes Japanese in romaji when it is told "Indonesian", so lean towards Japanese
    # when it is a real contender (Indonesian speech scores ~0 for ja).
    if probs.get("ja", 0.0) >= JA_BIAS:
        return "ja"
    return max(probs, key=lambda c: probs[c])


def split_units(audio, rate: int = 16000) -> list[tuple[int, int]]:
    """Sample ranges of speech separated by pauses of >= 0.2 s (the finest language-switch points)."""
    from faster_whisper.vad import VadOptions, get_speech_timestamps
    spans = get_speech_timestamps(audio, VadOptions(min_silence_duration_ms=200, speech_pad_ms=80,
                                                    min_speech_duration_ms=150))
    return [(int(sp["start"]), int(sp["end"])) for sp in spans] or [(0, len(audio))]


def group_by_language(units: list[tuple[int, int]], langs: list[str | None]) -> list[tuple[int, int, str | None]]:
    """Merge neighbouring units of the same language; units with unknown language join the previous group."""
    groups: list[list] = []
    for (a, b), lang in zip(units, langs):
        if groups and (lang is None or lang == groups[-1][2]):
            groups[-1][1] = b
        elif groups and groups[-1][2] is None:
            groups[-1][1], groups[-1][2] = b, lang
        else:
            groups.append([a, b, lang])
    return [(a, b, lang) for a, b, lang in groups]


def transcribe_pieces(model, audio, hint: str | None) -> list[dict]:
    """One piece per same-language stretch: [{"text", "lang", "start", "end"}] (seconds in the clip).

    Whisper writes Japanese as romaji when it is told "Indonesian" and the reverse, and it only
    takes one language per call, so a sentence that switches language is cut at its pauses and
    each part is decoded in its own language.
    """
    rate = 16000
    if len(audio) / rate < 0.2:
        return []
    units = split_units(audio)
    langs: list[str | None] = []
    for a, b in units:
        if (b - a) / rate >= MIN_DETECT_SECONDS:
            _, _, probs = model.detect_language(audio[a:b])
            langs.append(pick_language(probs, hint))
        else:
            langs.append(None)
    groups = group_by_language(units, langs)
    if groups and groups[0][2] is None:             # nothing long enough to detect: use the hint / whole-clip detection
        _, _, probs = model.detect_language(audio)
        groups = [(groups[0][0], groups[-1][1], pick_language(probs, hint))]
    pieces = []
    for a, b, lang in groups:
        lang = lang or hint or "id"
        segments, _ = model.transcribe(
            audio[max(a - 1600, 0): b + 1600], language=lang, beam_size=1, temperature=0.0, vad_filter=False,
            condition_on_previous_text=False, without_timestamps=True)
        parts = [t.text.strip() for t in segments if not (t.no_speech_prob > 0.6 and t.avg_logprob < -1.0)]
        text = ("" if lang == "ja" else " ").join(p for p in parts if p).strip()
        if text:
            pieces.append({"text": text, "lang": lang, "start": a / rate, "end": b / rate})
    return pieces


def main() -> None:
    import numpy as np
    from faster_whisper import WhisperModel

    model = WhisperModel(MODEL, device=os.environ.get("LMT_WHISPER_DEVICE", "cuda"),
                         compute_type=os.environ.get("LMT_WHISPER_COMPUTE", "int8"))
    out = sys.stdout
    inp = sys.stdin.buffer
    out.write(json.dumps({"ready": True}) + "\n")
    out.flush()
    while True:
        head = inp.read(8)
        if len(head) < 8:
            return
        rid, n = struct.unpack("<II", head)
        pcm = inp.read(n)
        if len(pcm) < n:
            return
        hint = HINTS.get(rid & 0xFF)
        rid >>= 8
        try:
            audio = np.frombuffer(pcm, dtype=np.int16).astype(np.float32) / 32768.0
            result = {"id": rid, "pieces": transcribe_pieces(model, audio, hint)}
        except Exception as e:  # keep serving; the parent falls back to the first-pass text
            result = {"id": rid, "error": f"{type(e).__name__}: {e}"}
        out.write(json.dumps(result, ensure_ascii=False) + "\n")
        out.flush()


if __name__ == "__main__":
    main()
