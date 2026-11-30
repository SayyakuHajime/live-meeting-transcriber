import os, re, sys, json, jiwer

def norm(s: str) -> str:
    s = re.sub(r"\[[^\]]*\]", " ", s).lower().replace("-", " ")
    s = re.sub(r"[^a-z' ]+", " ", s)
    return re.sub(r"\s+", " ", s).strip()

ref = norm(open(os.environ.get("REF","data/clip.ref.txt")).read())
for name in sys.argv[1:]:
    try:
        hyp = norm(open(f"out/{name}.txt").read())
    except FileNotFoundError:
        print(name, "missing"); continue
    print(f"{name:16s} WER={jiwer.wer(ref, hyp)*100:5.2f}%  words={len(hyp.split())}/{len(ref.split())}")
