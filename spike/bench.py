"""Run a command, sample GPU VRAM while it runs, report wall time + peak VRAM."""
import subprocess, sys, threading, time, json

def vram():
    o = subprocess.run(["nvidia-smi", "--query-gpu=memory.used", "--format=csv,noheader,nounits"],
                       capture_output=True, text=True).stdout.strip()
    return int(o.splitlines()[0])

name, cmd = sys.argv[1], sys.argv[2:]
samples, stop = [vram()], threading.Event()
def sampler():
    while not stop.is_set():
        samples.append(vram()); time.sleep(0.25)
t = threading.Thread(target=sampler); t.start()
t0 = time.time()
p = subprocess.run(cmd, capture_output=True, text=True)
wall = time.time() - t0
stop.set(); t.join()
open(f"out/{name}.txt", "w").write(p.stdout)
open(f"out/{name}.err", "w").write(p.stderr)
res = dict(name=name, rc=p.returncode, wall_s=round(wall, 1), vram_idle_mib=samples[0],
           vram_peak_mib=max(samples), vram_delta_mib=max(samples) - samples[0])
print(json.dumps(res))
open("out/results.jsonl", "a").write(json.dumps(res) + "\n")
