"""Live loopback test: CLI toggle + speakers->mic bleed (exercises mic channel and echo filter)."""
import collections, glob, json, os, subprocess, sys, time

root = os.path.expanduser("~/projects/live-meeting-transcriber")
lmt = [os.path.join(root, ".venv/bin/python"), "-m", "lmt"]

def run(*a):
    t = time.time(); r = subprocess.run([*lmt, *a], capture_output=True, text=True, cwd=root)
    print(f"$ lmt {' '.join(a):8s} -> {r.stdout.strip() or r.stderr.strip()}   ({time.time()-t:.2f}s)")
    return r

run("status")
run("toggle")
p = subprocess.Popen(["ffplay", "-nodisp", "-autoexit", "-v", "quiet", "-volume", "25", "-ss", "20",
                      "-i", os.path.join(root, "data/yt_council.wav"), "-t", "28"])
time.sleep(31)
run("toggle")
run("status")
d = sorted(glob.glob(os.path.expanduser("~/.hermes/cache/scratch/lmt-live/sessions/*/")))[-1]
rows = [json.loads(l) for l in open(d + "transcript.jsonl")]
print("segments by (channel, speaker):", dict(collections.Counter((r["channel"], r["speaker"]) for r in rows)))
for r in rows[:8]:
    print(f'  {r["channel"]:3s} {r["speaker"]:6s} {r["start"]:6.1f}  {r["text"][:72]}')
