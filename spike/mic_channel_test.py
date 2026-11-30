"""Mic-channel test with a virtual mic (null sink). Phase A: different speech on mic vs meeting audio.
Phase B: identical speech on both (speaker bleed) -> echo filter must drop the mic copy."""
import asyncio, collections, json, os, subprocess, time
import aiohttp

root = os.path.expanduser("~/projects/live-meeting-transcriber")
CLIP = f"{root}/data/yt_council.wav"
MOD = subprocess.run(["pactl", "load-module", "module-null-sink", "sink_name=lmt_test_mic",
                      "sink_properties=device.description=lmt_test_mic"], capture_output=True, text=True).stdout.strip()
print("null sink module:", MOD)

def play(start, sink=None, vol=40):
    if sink:   # ffplay ignores PULSE_SINK; ffmpeg's pulse output targets the device explicitly
        return subprocess.Popen(["ffmpeg", "-v", "error", "-re", "-ss", str(start), "-t", "26", "-i", CLIP,
                                 "-f", "pulse", "-device", sink, "lmt"])
    return subprocess.Popen(["ffplay", "-nodisp", "-autoexit", "-v", "quiet", "-volume", str(vol), "-ss", str(start),
                             "-i", CLIP, "-t", "26"])

async def phase(name, mic_start, sys_start):
    async with aiohttp.ClientSession() as s, s.ws_connect("http://127.0.0.1:8700/ws") as ws:
        st = await ws.receive_json()
        mon = st["devices"]["default_monitor"]
        await ws.send_json({"type": "start", "mic": "lmt_test_mic.monitor", "sys": mon, "language": "en-US", "title": name})
        procs = [play(mic_start, "lmt_test_mic"), play(sys_start)]
        end = time.time() + 30
        while time.time() < end:
            await asyncio.wait_for(ws.receive_json(), 5)
        await ws.send_json({"type": "stop"})
        while True:
            m = await asyncio.wait_for(ws.receive_json(), 30)
            if m["type"] == "recording" and not m["recording"]:
                segs = m["session"]["segments"]; break
        for p in procs: p.terminate()
    c = collections.Counter(x["speaker"] for x in segs)
    print(f"\n[{name}] segments by speaker: {dict(c)}")
    for x in segs:
        if x["channel"] == "mic": print(f'   MIC  {x["speaker"]:5s} {x["start"]:5.1f}  {x["text"][:70]}')
    return segs

try:
    asyncio.run(phase("A different speech", 100, 20))
    asyncio.run(phase("B same speech (bleed)", 20, 20))
finally:
    subprocess.run(["pactl", "unload-module", MOD])
    print("\nunloaded", MOD)
