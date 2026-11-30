import os, sys
import soundfile as sf
from faster_whisper import WhisperModel
model_name, compute, lang = sys.argv[1], sys.argv[2], sys.argv[3]
m = WhisperModel(model_name, device="cuda", compute_type=compute)
segs, info = m.transcribe(sf.read(os.environ.get("CLIP","data/clip.wav"), dtype="float32")[0], language=lang, vad_filter=True,
                          condition_on_previous_text=False, beam_size=1)
print(" ".join(s.text.strip() for s in segs))
