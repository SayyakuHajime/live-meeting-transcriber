"""Whisper worker process: re-transcribes short utterances in Indonesian / Japanese / English.

Runs as its own process (`python -m lmt.whisper_worker`) because CTranslate2 needs the CUDA 12
libraries on LD_LIBRARY_PATH, which would break the nemo-speech engine if shared.

Protocol (binary, over stdin/stdout):
  request : struct "<II" (id << 8 | flags, byte count) + that many bytes of 16 kHz mono s16le PCM.
            flags: low 4 bits = language hint (0 = none, 1 = id, 2 = ja, 3 = en; see HINTS),
            0x10 = live partial (single cheap pass).
  response: one JSON line {"id", "pieces": [{"text", "lang", "start", "end"}]} (or {"id", "error"}); the first line is
            {"ready": true}.
"""
from __future__ import annotations

import json
import os
import struct
import sys
import time

ALLOWED = ("id", "ja", "en")
HINTS = {0: None, 1: "id", 2: "ja", 3: "en"}
MODEL = os.environ.get("LMT_WHISPER_MODEL", "large-v3-turbo")
JA_BIAS = 0.4                # pick Japanese from this probability up
EDGE = 1600                  # samples of context kept around a group (100 ms)
MAX_PCM_BYTES = 64 * 32000        # 64 s of 16 kHz s16le: far above any utterance (they are capped at 15 s)
PARTIAL_FLAG = 0x10          # request flag: live partial caption, one cheap pass
MIN_DETECT_SECONDS = 1.2     # shorter clips: language detection is unreliable, reuse the hint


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


def valid_length(n: int) -> bool:
    return 0 < n <= MAX_PCM_BYTES and n % 2 == 0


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


def make_model(name: str, device: str, compute_type: str):
    """A WhisperModel that remembers its last encoder pass.

    Language ID and decoding need the same 30 s encoder pass (the costly part, ~370 ms on a laptop GPU).
    `language_probs()` encodes the exact segment `transcribe()` will encode, so the decode that follows
    finds the pass in the cache and skips it.
    """
    import hashlib

    import numpy as np
    from faster_whisper import WhisperModel
    from faster_whisper.audio import pad_or_trim

    class CachedWhisper(WhisperModel):
        _cache: "dict[bytes, object]" = {}
        CACHE_SIZE = 8                  # ~8 MB of GPU memory each

        def encode(self, features):
            key = hashlib.blake2b(np.ascontiguousarray(features).tobytes(), digest_size=16).digest()
            hit = self._cache.pop(key, None)
            if hit is None:
                hit = super().encode(features)
            self._cache[key] = hit                      # most recent last
            while len(self._cache) > self.CACHE_SIZE:
                self._cache.pop(next(iter(self._cache)))
            return hit

        def language_probs(self, audio) -> list[tuple[str, float]]:
            f = self.feature_extractor(audio)
            enc = self.encode(pad_or_trim(f[:, : f.shape[-1] - 1]))      # transcribe() drops the last frame
            return [(tok[2:-2], p) for tok, p in self.model.detect_language(enc)[0]]

    return CachedWhisper(name, device=device, compute_type=compute_type)


def language_probs(model, audio) -> list[tuple[str, float]]:
    if hasattr(model, "language_probs"):
        return model.language_probs(audio)
    return model.detect_language(audio)[2]


class LanguageId:
    """Per-unit language ID. A small Whisper answers first (about 4x cheaper than turbo's 30 s encoder
    pass); when it is not sure, turbo decides, so accuracy stays with the big model."""

    def __init__(self, big, small=None, confident: float = 0.8, min_seconds: float = 1.2):
        self.big, self.small, self.confident = big, small, confident
        self.min_samples = int(min_seconds * 16000)      # shorter clips: language ID is unreliable, ask turbo

    def uniform(self, audio, hint: str | None) -> str | None:
        """One cheap look at the whole utterance: if it is overwhelmingly the language we were just in, with no
        trace of Japanese, skip the per-unit language ID (the dominant cost when the speaker does not switch)."""
        if self.small is None or hint is None or len(audio) < self.min_samples:
            return None
        _, _, probs = self.small.detect_language(audio)
        p = {c: v for c, v in probs if c in ALLOWED}
        if p.get(hint, 0.0) >= 0.97 and p.get("ja", 0.0) < 0.02 and sum(v for c, v in p.items() if c != hint) < 0.03:
            return hint
        return None

    def __call__(self, audio, hint: str | None) -> str:
        if self.small is not None and len(audio) >= self.min_samples:
            _, _, probs = self.small.detect_language(audio)
            allowed = {c: p for c, p in probs if c in ALLOWED}
            ja = allowed.get("ja", 0.0)
            # Only a sure Indonesian or Japanese is taken from the small model. English (also what it says for
            # Japanese loanwords like ニュース) and the code-switch band are turbo's call.
            top = max(allowed, key=lambda c: allowed[c]) if allowed else ""
            # "en" is only taken on trust while the conversation is already English (continuity); otherwise it may be
            # a Japanese loanword and turbo decides.
            if allowed and max(allowed.values()) >= self.confident and (ja <= 0.1 or ja >= 0.9) \
                    and (top in ("id", "ja") or (top == "en" and hint == "en")):
                return pick_language(probs, hint)
        return pick_language(language_probs(self.big, audio), hint)


def _decode(model, clip, lang: str, a: int, b: int, offset: int = 0) -> list[dict]:
    """One Whisper decode of `clip` in `lang` -> [] or one piece spanning samples a..b of the clip."""
    segments, _ = model.transcribe(clip, language=lang, beam_size=1, temperature=0.0, vad_filter=False,
                                   condition_on_previous_text=False, without_timestamps=True)
    parts = [t.text.strip() for t in segments if not (t.no_speech_prob > 0.6 and t.avg_logprob < -1.0)]
    text = ("" if lang == "ja" else " ").join(p for p in parts if p).strip()
    return [{"text": text, "lang": lang, "start": (offset + a) / 16000, "end": (offset + b) / 16000}] if text else []


def transcribe_pieces(model, audio, hint: str | None, lid: "LanguageId | None" = None) -> list[dict]:
    """One piece per same-language stretch: [{"text", "lang", "start", "end"}] (seconds in the clip).

    Whisper writes Japanese as romaji when it is told "Indonesian" and the reverse, and it only
    takes one language per call, so a sentence that switches language is cut at its pauses and
    each part is decoded in its own language.
    """
    rate = 16000
    if len(audio) / rate < 0.2:
        return []
    units = split_units(audio)
    # Each unit's decode window: its own audio plus a little context, never reaching into the neighbour's half
    # of the pause. A unit that stays alone in its group decodes this exact window, so its language ID is reused.
    wins = []
    for i, (a, b) in enumerate(units):
        lo = max(a - EDGE, (units[i - 1][1] + a) // 2 if i else 0)
        hi = min(b + EDGE, (b + units[i + 1][0]) // 2 if i + 1 < len(units) else len(audio))
        wins.append((lo, hi))
    if len(units) == 1:                  # the common case: one language ID + one decode share a single encoder pass
        short = len(audio) / rate < MIN_DETECT_SECONDS
        lang = hint if (short and hint) else pick_language(language_probs(model, audio), hint)
        return _decode(model, audio, lang, 0, len(audio))
    if lid is not None and (whole := lid.uniform(audio, hint)):
        return _decode(model, audio, whole, 0, len(audio))
    langs: list[str | None] = []
    for (a, b), (lo, hi) in zip(units, wins):
        if (b - a) / rate >= MIN_DETECT_SECONDS:
            langs.append((lid or LanguageId(model))(audio[lo:hi], hint))
        else:
            langs.append(None)
    groups = group_by_language(units, langs)
    if groups and groups[0][2] is None:             # nothing long enough to detect: use the hint / whole-clip detection
        groups = [(groups[0][0], groups[-1][1], pick_language(language_probs(model, audio), hint))]
    pieces = []
    for i, (a, b, lang) in enumerate(groups):
        lang = lang or hint or "id"
        # a little context each side, but never into the neighbouring group (it may be another language)
        lo = max(a - EDGE, (groups[i - 1][1] + a) // 2 if i else 0)
        hi = min(b + EDGE, (b + groups[i + 1][0]) // 2 if i + 1 < len(groups) else len(audio))
        pieces += _decode(model, audio[lo:hi], lang, a - lo, b - lo, offset=lo)
    return pieces


def transcribe_whole(model, audio, hint: str | None) -> list[dict]:
    """Live partial: ONE encoder pass, no splitting. Uses the previous language when known (skips language ID)."""
    rate = 16000
    if len(audio) / rate < 0.2:
        return []
    lang = hint or pick_language(language_probs(model, audio), None)
    return _decode(model, audio, lang, 0, len(audio))


def main() -> None:
    import numpy as np
    from faster_whisper import WhisperModel

    model = make_model(MODEL, os.environ.get("LMT_WHISPER_DEVICE", "cuda"), os.environ.get("LMT_WHISPER_COMPUTE", "int8"))
    small = None
    if os.environ.get("LMT_LID_MODEL", "small") != "off":
        try:                      # optional: a failed download only costs speed, never correctness
            small = WhisperModel(os.environ.get("LMT_LID_MODEL", "small"), device=os.environ.get("LMT_WHISPER_DEVICE", "cuda"),
                                 compute_type="int8")
        except Exception:
            small = None
    lid = LanguageId(model, small)
    out = sys.stdout
    inp = sys.stdin.buffer
    out.write(json.dumps({"ready": True}) + "\n")
    out.flush()
    while True:
        head = inp.read(8)
        if len(head) < 8:
            return
        rid, n = struct.unpack("<II", head)
        if not valid_length(n):                         # s16le audio only; refuse anything that is not a plausible clip
            out.write(json.dumps({"id": rid >> 8, "error": f"bad request length {n}"}) + "\n")
            out.flush()
            return                                       # the stream is out of step now; the parent restarts the worker
        pcm = inp.read(n)
        if len(pcm) < n:
            return
        flags = rid & 0xFF
        hint, partial = HINTS.get(flags & 0x0F), bool(flags & PARTIAL_FLAG)
        rid >>= 8
        try:
            audio = np.frombuffer(pcm, dtype=np.int16).astype(np.float32) / 32768.0
            t0 = time.perf_counter()
            pieces = transcribe_whole(model, audio, hint) if partial else transcribe_pieces(model, audio, hint, lid)
            result = {"id": rid, "pieces": pieces, "ms": round((time.perf_counter() - t0) * 1000),
                      "audio_s": round(len(audio) / 16000, 2), "partial": partial}
        except Exception as e:  # keep serving; the parent falls back to the first-pass text
            result = {"id": rid, "error": f"{type(e).__name__}: {e}"}
        out.write(json.dumps(result, ensure_ascii=False) + "\n")
        out.flush()


if __name__ == "__main__":
    main()
