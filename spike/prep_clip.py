import io, json, numpy as np, soundfile as sf, pyarrow.parquet as pq
t = pq.read_table("data/ls_dummy.parquet").to_pylist()
sil = np.zeros(int(16000*0.6), dtype="float32"); parts=[]; refs=[]
for r in t:
    a, sr = sf.read(io.BytesIO(r["audio"]["bytes"]), dtype="float32")
    assert sr == 16000, sr
    parts += [a, sil]; refs.append(r["text"].lower())
audio = np.concatenate(parts)
sf.write("data/clip.wav", audio, 16000, subtype="PCM_16")
open("data/clip.ref.txt","w").write(" ".join(refs))
print(len(t), "utts", round(len(audio)/16000,1), "s")
