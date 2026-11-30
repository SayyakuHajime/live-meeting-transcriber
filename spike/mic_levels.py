import asyncio, os, subprocess, sys
sys.path.insert(0, os.path.expanduser("~/projects/live-meeting-transcriber/src"))
from lmt import audio

root = os.path.expanduser("~/projects/live-meeting-transcriber")
src = audio.list_sources()
print("default mic:", src["default_mic"])
print("mics:", [m["name"] for m in src["mics"]])

async def level(name, secs=6, play=True):
    p = subprocess.Popen(["ffplay", "-nodisp", "-autoexit", "-v", "quiet", "-volume", "25", "-ss", "20",
                          "-i", f"{root}/data/yt_council.wav", "-t", str(secs + 2)]) if play else None
    lv, n = [], 0
    async for c in audio.capture(name):
        lv.append(audio.rms_level(c)); n += 1
        if n >= secs * 10: break
    if p: p.terminate()
    return n, max(lv), sum(lv) / len(lv)

async def main():
    for play in (False, True):
        n, mx, mean = await level(src["default_mic"], play=play)
        print(f"mic, speakers {'ON ' if play else 'OFF'}: chunks={n} max={mx:.2f} mean={mean:.3f}")
    n, mx, mean = await level(src["default_monitor"], play=True)
    print(f"monitor, speakers ON : chunks={n} max={mx:.2f} mean={mean:.3f}")

asyncio.run(main())
