# On-device ASR proxy benchmark

`ondevice_bench.py` ranks the candidate engines for a phone without a laptop (see `docs/on-device-asr.md` for the results and what they do and do not mean). It runs on a **laptop CPU**, so treat every number as a ranking and a bound, never as a phone measurement.

What it does: runs each (model, clip) pair in its own process on CPU with 4 threads, pinned to 4 distinct physical cores, twice, keeps the faster run, and records error rate, RTF (decode seconds / audio seconds), peak RSS, and the slowest single segment. Offline models get Silero-VAD segments (pause 0.4 s, hard cap 15 s), like a live app would feed them; Nemotron is fed 160 ms chunks as a true streaming model.

| Task | Clip | Reference | Score |
|---|---|---|---|
| `en` | `data/clip.wav`, 524.8 s LibriSpeech read speech | `data/clip.ref.txt` (human) | WER |
| `ja` | `data/ja_nhk.wav`, 100 s NHK Easy News | `data/ja_nhk.ja.json3` YouTube captions, first 100 s; trimmed to start at "これから" and one caption typo ("20204年") fixed | CER (digits vs kanji numerals count as errors) |
| `id` | `data/id_news.wav`, 45 s news | **none exists**: Whisper large-v3-turbo output is the stand-in, so the score is agreement with Whisper, not accuracy | WER and CER |

## Rerun

```bash
REPO=$PWD; SCRATCH=/tmp/asr-bench && mkdir -p $SCRATCH/models && cd $SCRATCH
uv venv venv --python 3.12
uv pip install --python venv/bin/python sherpa-onnx jiwer soundfile numpy faster-whisper psutil

# models (about 1.1 GB downloaded); everything is from https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models
cd models
B=https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models
for m in sherpa-onnx-moonshine-tiny-ja-quantized-2026-02-27 sherpa-onnx-moonshine-base-ja-quantized-2026-02-27 \
         sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09 \
         sherpa-onnx-omnilingual-asr-1600-languages-300M-ctc-v2-int8-2026-02-05 \
         sherpa-onnx-nemotron-3.5-asr-streaming-0.6b-160ms-int8-2026-06-11; do curl -sL $B/$m.tar.bz2 | tar xj; done
curl -sLO $B/silero_vad.onnx
cd $REPO

# Whisper tiny/base/small (faster-whisper, int8) come from the Hugging Face cache; the Indonesian stand-in reference needs large-v3-turbo:
HF_HUB_OFFLINE=1 taskset -c 0,2,4,6 $SCRATCH/venv/bin/python - <<'EOF'
import soundfile as sf; from faster_whisper import WhisperModel
a,_ = sf.read("data/id_news.wav", dtype="float32")
segs,_ = WhisperModel("large-v3-turbo", device="cpu", compute_type="int8", cpu_threads=4).transcribe(a, language="id", beam_size=5, vad_filter=True)
open("/tmp/asr-bench/models/id_news.turbo.txt","w").write(" ".join(s.text.strip() for s in segs))
EOF

MODELS_DIR=$SCRATCH/models BENCH_HYP_DIR=$SCRATCH/hyp taskset -c 0,2,4,6 $SCRATCH/venv/bin/python spike/ondevice_bench.py all
python spike/ondevice_bench.py one whisper-small ja       # one pair
```

Limits you must keep in mind: CPU governor was `powersave` (cores boost to about 4.6 GHz, not fixed); whisper numbers are CTranslate2 (faster-whisper), not whisper.cpp; Nemotron 3.5 was timed once; the 45 s Indonesian clip is short, so fixed overhead makes the tiny/base RTF order unreliable there. No Moonshine-English, Qwen3-ASR, Cohere or FunASR runs (too large for the budget or not applicable).
