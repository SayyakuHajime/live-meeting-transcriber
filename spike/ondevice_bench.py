"""Proxy benchmark for on-device ASR candidates (see docs/on-device-asr.md).

Runs each candidate on CPU with 4 threads, pinned to 4 distinct physical cores, over the repo's own test clips, and
reports error rate, real-time factor (RTF = decode seconds / audio seconds) and peak RSS.

THIS IS A LAPTOP, NOT A PHONE. Use the numbers to rank candidates and to bound feasibility, never as phone numbers.

    # one-off environment (kept outside the repo)
    uv venv $SCRATCH/venv --python 3.12
    uv pip install --python $SCRATCH/venv/bin/python sherpa-onnx jiwer soundfile numpy faster-whisper psutil
    # models: see spike/ondevice_bench.md for the download list
    MODELS_DIR=$SCRATCH/models taskset -c 0,2,4,6 $SCRATCH/venv/bin/python spike/ondevice_bench.py all

    python spike/ondevice_bench.py all                  # every (model, task) pair, one subprocess each
    python spike/ondevice_bench.py one moonshine-base-ja ja   # a single run
"""
from __future__ import annotations

import json
import os
import re
import resource
import subprocess
import sys
import time
import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "data"
MODELS = Path(os.environ.get("MODELS_DIR", "/tmp/asr-models"))
OUT = Path(os.environ.get("BENCH_OUT", ROOT / "spike" / "ondevice_results.json"))
THREADS = 4
SR = 16000

# task -> (wav, language code for the model, reference kind)
TASKS = {
    "en": ("clip.wav", "en", "ref-file"),          # LibriSpeech read speech, 524.8 s, data/clip.ref.txt
    "ja": ("ja_nhk.wav", "ja", "json3"),           # NHK Easy News, 100 s, YouTube captions (see doc for caveats)
    "id": ("id_news.wav", "id", "pseudo"),         # Indonesian news, 45 s, NO human reference: Whisper large-v3-turbo output
}

SHERPA = {
    # name: (kind, subdir, languages supported)
    "moonshine-tiny-ja": ("moonshine_v2", "sherpa-onnx-moonshine-tiny-ja-quantized-2026-02-27", {"ja"}),
    "moonshine-base-ja": ("moonshine_v2", "sherpa-onnx-moonshine-base-ja-quantized-2026-02-27", {"ja"}),
    "sensevoice-int8": ("sense_voice", "sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09", {"en", "ja"}),
    "omnilingual-300m-int8": ("omnilingual", "sherpa-onnx-omnilingual-asr-1600-languages-300M-ctc-v2-int8-2026-02-05", {"en", "ja", "id"}),
}
STREAMING = {"nemotron35-160ms": ("sherpa-onnx-nemotron-3.5-asr-streaming-0.6b-160ms-int8-2026-06-11", {"en", "ja"})}  # id: tested, no output (model has no Indonesian)
WHISPER = {"whisper-tiny": "tiny", "whisper-base": "base", "whisper-small": "small"}  # faster-whisper int8 (CTranslate2)


def load_wav(name: str):
    import soundfile as sf
    a, sr = sf.read(DATA / name, dtype="float32")
    assert sr == SR and a.ndim == 1, (name, sr, a.shape)
    return a


def norm_en(s: str) -> str:
    s = re.sub(r"\[[^\]]*\]", " ", s).lower().replace("-", " ")
    return re.sub(r"\s+", " ", re.sub(r"[^a-z' ]+", " ", s)).strip()


def norm_cjk(s: str) -> str:
    s = unicodedata.normalize("NFKC", s)
    return re.sub(r"[\W_]+", "", s)


def norm_id(s: str) -> str:
    s = unicodedata.normalize("NFKC", s).lower()
    return re.sub(r"\s+", " ", re.sub(r"[^\w' ]+", " ", s)).strip()


def reference(task: str) -> str:
    kind = TASKS[task][2]
    if kind == "ref-file":
        return (DATA / "clip.ref.txt").read_text()
    if kind == "json3":
        d = json.loads((DATA / "ja_nhk.ja.json3").read_text())
        ev = [e for e in d["events"] if "segs" in e and e["tStartMs"] < 100_000]
        t = "".join(s.get("utf8", "") for e in ev for s in e["segs"])
        # The clip starts at "これから"; the captions also carry an intro sentence that is not in the audio, and one caption
        # typo ("20204年", the audio says 2024). Both were checked against the Whisper-small transcript.
        return t[t.index("これから"):].replace("20204年", "2024年")
    p = Path(os.environ.get("ID_REF", MODELS / "id_news.turbo.txt"))
    return p.read_text()


def vad_segments(audio):
    """Silero VAD, pause 0.4 s, hard cap 15 s: the same phrase-at-a-pause shape a live app would feed an offline model."""
    import sherpa_onnx
    cfg = sherpa_onnx.VadModelConfig()
    cfg.silero_vad.model = str(MODELS / "silero_vad.onnx")
    cfg.silero_vad.min_silence_duration = 0.4
    cfg.silero_vad.max_speech_duration = 15.0
    cfg.sample_rate = SR
    vad = sherpa_onnx.VoiceActivityDetector(cfg, buffer_size_in_seconds=60)
    t0 = time.perf_counter()
    segs = []
    w = 512
    for i in range(0, len(audio), w):
        vad.accept_waveform(audio[i:i + w])
        while not vad.empty():
            segs.append(vad.front.samples.copy()); vad.pop()
    vad.flush()
    while not vad.empty():
        segs.append(vad.front.samples.copy()); vad.pop()
    return segs, time.perf_counter() - t0


def build_sherpa(kind: str, d: Path, lang: str):
    import sherpa_onnx as so
    R = so.OfflineRecognizer
    if kind == "moonshine_v2":
        return R.from_moonshine_v2(encoder=str(d / "encoder_model.ort"), decoder=str(d / "decoder_model_merged.ort"),
                                   tokens=str(d / "tokens.txt"), num_threads=THREADS)
    if kind == "sense_voice":
        return R.from_sense_voice(model=str(d / "model.int8.onnx"), tokens=str(d / "tokens.txt"), num_threads=THREADS,
                                  language=lang, use_itn=True)
    if kind == "omnilingual":
        return R.from_omnilingual_asr_ctc(model=str(d / "model.int8.onnx"), tokens=str(d / "tokens.txt"), num_threads=THREADS)
    raise ValueError(kind)


def run_sherpa(name: str, task: str):
    kind, sub, langs = SHERPA[name]
    wav, lang, _ = TASKS[task]
    audio = load_wav(wav)
    t_load = time.perf_counter()
    rec = build_sherpa(kind, MODELS / sub, lang)
    load_s = time.perf_counter() - t_load
    segs, vad_s = vad_segments(audio)
    texts, per_seg = [], []
    t0 = time.perf_counter()
    for s in segs:
        st = rec.create_stream()
        st.accept_waveform(SR, s)
        a = time.perf_counter()
        rec.decode_stream(st)
        per_seg.append(time.perf_counter() - a)
        texts.append(st.result.text.strip())
    dec_s = time.perf_counter() - t0
    return " ".join(texts), dec_s, load_s, vad_s, len(segs), max(per_seg or [0]), audio.shape[0] / SR


def run_streaming(name: str, task: str):
    """True streaming: feed 160 ms chunks, decode whenever ready. 'worst' is the slowest single chunk (a live-latency proxy)."""
    import sherpa_onnx as so
    sub, _ = STREAMING[name]
    d = MODELS / sub
    wav, lang, _ = TASKS[task]
    audio = load_wav(wav)
    t = time.perf_counter()
    rec = so.OnlineRecognizer.from_transducer(tokens=str(d / "tokens.txt"), encoder=str(d / "encoder.int8.onnx"),
                                              decoder=str(d / "decoder.int8.onnx"), joiner=str(d / "joiner.int8.onnx"),
                                              num_threads=THREADS, decoding_method="greedy_search")
    load_s = time.perf_counter() - t
    st = rec.create_stream()
    st.set_option("language", lang)
    chunk = int(0.16 * SR)
    worst = 0.0
    t0 = time.perf_counter()
    for i in range(0, len(audio), chunk):
        st.accept_waveform(SR, audio[i:i + chunk])
        a = time.perf_counter()
        while rec.is_ready(st):
            rec.decode_stream(st)
        worst = max(worst, time.perf_counter() - a)
    st.accept_waveform(SR, [0.0] * int(0.8 * SR))
    st.input_finished()
    while rec.is_ready(st):
        rec.decode_stream(st)
    dec_s = time.perf_counter() - t0
    return rec.get_result(st), dec_s, load_s, 0.0, 0, worst, audio.shape[0] / SR


def run_whisper(name: str, task: str):
    from faster_whisper import WhisperModel
    wav, lang, _ = TASKS[task]
    audio = load_wav(wav)
    t = time.perf_counter()
    m = WhisperModel(WHISPER[name], device="cpu", compute_type="int8", cpu_threads=THREADS)
    load_s = time.perf_counter() - t
    t0 = time.perf_counter()
    segs, _ = m.transcribe(audio, language=lang, beam_size=1, vad_filter=True, condition_on_previous_text=False)
    text = " ".join(s.text.strip() for s in segs)
    dec_s = time.perf_counter() - t0
    return text, dec_s, load_s, 0.0, 0, 0.0, audio.shape[0] / SR


def score(task: str, hyp: str):
    import jiwer
    ref = reference(task)
    if task == "en":
        r, h = norm_en(ref), norm_en(hyp)
        return {"wer": jiwer.wer(r, h)}
    if task == "ja":
        r, h = norm_cjk(ref), norm_cjk(hyp)
        return {"cer": jiwer.cer(r, h)}
    r, h = norm_id(ref), norm_id(hyp)
    return {"wer": jiwer.wer(r, h), "cer": jiwer.cer(r, h)}


def one(name: str, task: str) -> dict:
    fn = run_sherpa if name in SHERPA else run_streaming if name in STREAMING else run_whisper
    text, dec_s, load_s, vad_s, nseg, worst, dur = fn(name, task)
    hyp_dir = os.environ.get("BENCH_HYP_DIR")
    if hyp_dir:
        Path(hyp_dir).mkdir(parents=True, exist_ok=True)
        (Path(hyp_dir) / f"{task}.{name}.txt").write_text(text)
    res = {"model": name, "task": task, "audio_s": round(dur, 1), "decode_s": round(dec_s, 2), "rtf": round(dec_s / dur, 3),
           "load_s": round(load_s, 2), "vad_s": round(vad_s, 2), "segments": nseg, "worst_segment_s": round(worst, 2),
           "peak_rss_mb": round(resource.getrusage(resource.RUSAGE_SELF).ru_maxrss / 1024), "words": len(text.split()),
           "sample": text[:160], **{k: round(v, 4) for k, v in score(task, text).items()}}
    return res


def supported(name: str, task: str) -> bool:
    lang = TASKS[task][1]
    if name in WHISPER:
        return True
    return lang in (SHERPA[name][2] if name in SHERPA else STREAMING[name][1])


def main() -> int:
    if len(sys.argv) >= 4 and sys.argv[1] == "one":
        print("RESULT " + json.dumps(one(sys.argv[2], sys.argv[3]), ensure_ascii=False)); return 0
    names = list(SHERPA) + list(STREAMING) + list(WHISPER)
    repeat = int(os.environ.get("BENCH_REPEAT", "2"))      # keep the fastest run: the first one pays for cold caches
    best: dict[tuple[str, str], dict] = {}
    for task in TASKS:
        for n in names:
            if not supported(n, task):
                continue
            for _ in range(repeat):
                p = subprocess.run([sys.executable, __file__, "one", n, task], capture_output=True, text=True)
                line = next((l for l in p.stdout.splitlines() if l.startswith("RESULT ")), None)
                if line is None:
                    print(n, task, "FAILED", p.stderr[-400:]); continue
                r = json.loads(line[7:])
                if (task, n) not in best or r["decode_s"] < best[(task, n)]["decode_s"]:
                    best[(task, n)] = r
            r = best.get((task, n))
            if r:
                print(f"{task} {n:24s} rtf={r['rtf']:<6} wer/cer={r.get('wer', r.get('cer'))} rss={r['peak_rss_mb']}MB", flush=True)
    results = list(best.values())
    OUT.write_text(json.dumps(results, ensure_ascii=False, indent=1))
    print("wrote", OUT)
    return 0


if __name__ == "__main__":
    sys.exit(main())
