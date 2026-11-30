"""Probe nemo-speech realtime WS: stream a wav at Nx real time, print raw events."""
import asyncio, json, sys, time
import aiohttp, soundfile as sf, numpy as np

URL = "ws://127.0.0.1:8080/v1/audio/transcriptions/realtime"
path, speed, secs = sys.argv[1], float(sys.argv[2]), float(sys.argv[3])

async def main():
    a, sr = sf.read(path, dtype="int16"); a = a[: int(secs * sr)]
    async with aiohttp.ClientSession() as s, s.ws_connect(URL, max_msg_size=0) as ws:
        print("<<", (await ws.receive()).data[:300])
        await ws.send_json({"type": "session.update", "session": {
            "sample_rate": 16000, "language": "en-US", "speaker_diarization": True,
            "word_timestamps": True, "endpointing_ms": 600}})
        t0 = time.time()
        async def recv():
            async for m in ws:
                if m.type == aiohttp.WSMsgType.TEXT:
                    d = json.loads(m.data)
                    print(f"[{time.time()-t0:6.2f}s]", json.dumps(d)[:420])
                    if d.get("type") == "input_audio_buffer.committed": return
                else:
                    print("ws", m.type); return
        r = asyncio.create_task(recv())
        step = int(sr * 0.1)
        for i in range(0, len(a), step):
            await ws.send_bytes(a[i:i+step].tobytes())
            await asyncio.sleep(0.1 / speed)
        await ws.send_json({"type": "input_audio_buffer.commit"})
        await asyncio.wait_for(r, 30)

asyncio.run(main())
