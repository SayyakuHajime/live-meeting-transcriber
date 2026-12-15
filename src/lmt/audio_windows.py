"""Windows audio capture via WASAPI loopback + default mic (pyaudiowpatch).

Yields the exact same 16 kHz mono s16le 100 ms (3200-byte) chunks as `lmt.audio`,
with lazy import of `pyaudiowpatch` so Linux has zero new runtime dependencies.
"""
from __future__ import annotations

import asyncio
import sys
import threading
from array import array
from collections.abc import AsyncIterator

RATE = 16000
CHUNK_BYTES = RATE * 2 // 10  # 100 ms of s16le mono
_SENTINEL = object()


def _load_pyaudio():
    """Lazily import pyaudiowpatch so non-Windows hosts need no Windows audio packages."""
    try:
        import pyaudiowpatch as pyaudio  # type: ignore[import-not-found]
    except ImportError as exc:
        raise RuntimeError(
            "Windows audio capture requires pyaudiowpatch (install with: pip install pyaudiowpatch)"
        ) from exc
    return pyaudio


class PCMConverter:
    """Convert native s16le PCM (any channel count & sample rate) to 16 kHz mono s16le."""

    def __init__(self, src_rate: int, channels: int, dst_rate: int = RATE):
        self.src_rate = max(1, int(src_rate))
        self.channels = max(1, int(channels))
        self.dst_rate = max(1, int(dst_rate))
        self._phase = 0.0
        self._prev: int | None = None

    def convert(self, pcm: bytes) -> bytes:
        frame_bytes = 2 * self.channels
        usable = len(pcm) // frame_bytes * frame_bytes
        if usable == 0:
            return b""
        samples = array("h")
        samples.frombytes(pcm[:usable])
        if sys.byteorder != "little":
            samples.byteswap()
        if self.channels == 1:
            mono = list(samples)
        elif self.channels == 2:
            mono = [(samples[i] + samples[i + 1]) // 2 for i in range(0, len(samples), 2)]
        else:
            ch = self.channels
            mono = [sum(samples[i:i + ch]) // ch for i in range(0, len(samples), ch)]
        if self.src_rate == self.dst_rate:
            out = array("h", mono)
            if sys.byteorder != "little":
                out.byteswap()
            return out.tobytes()

        step = self.src_rate / self.dst_rate
        buf = ([self._prev] + mono) if self._prev is not None else mono
        pos = self._phase
        last_idx = len(buf) - 1
        out_vals: list[int] = []
        while pos < last_idx:
            i0 = int(pos)
            frac = pos - i0
            v = int(round(buf[i0] * (1.0 - frac) + buf[i0 + 1] * frac))
            out_vals.append(max(-32768, min(32767, v)))
            pos += step
        self._phase = pos - last_idx
        self._prev = mono[-1]
        out = array("h", out_vals)
        if sys.byteorder != "little":
            out.byteswap()
        return out.tobytes()


def _source_id(index: int, is_loopback: bool) -> str:
    return f"wasapi:loopback:{index}" if is_loopback else f"wasapi:mic:{index}"


def list_sources() -> dict:
    """Return {"mics": [...], "monitors": [...], "default_mic": str, "default_monitor": str}."""
    empty = {"mics": [], "monitors": [], "default_mic": "", "default_monitor": ""}
    try:
        pyaudio = _load_pyaudio()
    except RuntimeError:
        return empty
    pa = pyaudio.PyAudio()
    try:
        try:
            wasapi = pa.get_host_api_info_by_type(pyaudio.paWASAPI)
            wasapi_idx = wasapi.get("index")
        except Exception:
            wasapi = {}
            wasapi_idx = None

        mics: list[dict[str, str]] = []
        monitors: list[dict[str, str]] = []
        mic_by_idx: dict[int, str] = {}
        mon_by_idx: dict[int, tuple[str, str]] = {}

        for i in range(pa.get_device_count()):
            dev = pa.get_device_info_by_index(i)
            if wasapi_idx is not None and dev.get("hostApi") != wasapi_idx:
                continue
            if int(dev.get("maxInputChannels", 0)) <= 0:
                continue
            idx = int(dev.get("index", i))
            is_lb = bool(dev.get("isLoopbackDevice", False))
            sid = _source_id(idx, is_lb)
            desc = str(dev.get("name", sid))
            item = {"name": sid, "description": desc}
            if is_lb:
                monitors.append(item)
                mon_by_idx[idx] = (sid, desc)
            else:
                mics.append(item)
                mic_by_idx[idx] = sid

        default_mic = ""
        def_in = wasapi.get("defaultInputDevice", -1)
        if isinstance(def_in, int) and def_in in mic_by_idx:
            default_mic = mic_by_idx[def_in]
        elif mics:
            default_mic = mics[0]["name"]

        default_monitor = ""
        get_lb = getattr(pa, "get_default_wasapi_loopback", None)
        if callable(get_lb):
            try:
                lb = get_lb()
                if isinstance(lb, dict) and "index" in lb:
                    lb_idx = int(lb["index"])
                    default_monitor = mon_by_idx.get(lb_idx, (_source_id(lb_idx, True), ""))[0]
            except Exception:
                pass
        if not default_monitor:
            def_out = wasapi.get("defaultOutputDevice", -1)
            if isinstance(def_out, int) and def_out >= 0:
                try:
                    out_name = str(pa.get_device_info_by_index(def_out).get("name", ""))
                except Exception:
                    out_name = ""
                if out_name:
                    for sid, desc in mon_by_idx.values():
                        if out_name in desc:
                            default_monitor = sid
                            break
        if not default_monitor and monitors:
            default_monitor = monitors[0]["name"]

        return {
            "mics": mics,
            "monitors": monitors,
            "default_mic": default_mic,
            "default_monitor": default_monitor,
        }
    finally:
        pa.terminate()


def _resolve_device(pa, source: str) -> dict:
    if source.startswith(("wasapi:mic:", "wasapi:loopback:")):
        try:
            idx = int(source.rsplit(":", 1)[1])
        except ValueError as exc:
            raise RuntimeError(f"Unknown Windows audio source: {source!r}") from exc
        try:
            return pa.get_device_info_by_index(idx)
        except Exception as exc:
            raise RuntimeError(f"Windows audio device {source!r} is not available") from exc
    for i in range(pa.get_device_count()):
        dev = pa.get_device_info_by_index(i)
        if dev.get("name") == source and int(dev.get("maxInputChannels", 0)) > 0:
            return dev
    raise RuntimeError(f"Unknown Windows audio source: {source!r}")


async def capture(source: str) -> AsyncIterator[bytes]:
    """Capture a Windows WASAPI microphone or loopback source as 16 kHz mono s16le."""
    pyaudio = _load_pyaudio()
    pa = pyaudio.PyAudio()
    stream = None
    stop_event = threading.Event()
    reader: threading.Thread | None = None
    try:
        dev = _resolve_device(pa, source)
        native_rate = max(1, int(round(float(dev.get("defaultSampleRate") or RATE))))
        channels = max(1, int(dev.get("maxInputChannels") or 1))
        frames_per_buffer = max(1, native_rate // 10)  # ~100 ms native frames
        converter = PCMConverter(native_rate, channels, RATE)

        stream = pa.open(
            format=pyaudio.paInt16,
            channels=channels,
            rate=native_rate,
            input=True,
            input_device_index=int(dev["index"]),
            frames_per_buffer=frames_per_buffer,
        )

        loop = asyncio.get_running_loop()
        queue: asyncio.Queue[bytes | Exception | object] = asyncio.Queue(maxsize=64)

        def push(item: bytes | Exception | object, important: bool = False) -> None:
            def _put() -> None:
                if queue.full():
                    if not important:
                        try:
                            queue.get_nowait()
                        except asyncio.QueueEmpty:
                            pass
                    else:
                        while queue.full():
                            try:
                                queue.get_nowait()
                            except asyncio.QueueEmpty:
                                break
                try:
                    queue.put_nowait(item)
                except asyncio.QueueFull:
                    pass

            if not loop.is_closed():
                try:
                    loop.call_soon_threadsafe(_put)
                except RuntimeError:
                    pass

        def run_reader() -> None:
            buf = bytearray()
            try:
                while not stop_event.is_set():
                    raw = stream.read(frames_per_buffer, exception_on_overflow=False)
                    if not raw:
                        break
                    pcm = converter.convert(raw)
                    if pcm:
                        buf.extend(pcm)
                        while len(buf) >= CHUNK_BYTES:
                            push(bytes(buf[:CHUNK_BYTES]))
                            del buf[:CHUNK_BYTES]
                if buf and not stop_event.is_set():
                    push(bytes(buf), important=True)
            except Exception as exc:
                if not stop_event.is_set():
                    push(exc, important=True)
            finally:
                push(_SENTINEL, important=True)

        reader = threading.Thread(target=run_reader, name=f"lmt-wasapi-{source}", daemon=True)
        reader.start()

        while True:
            item = await queue.get()
            if item is _SENTINEL:
                return
            if isinstance(item, Exception):
                raise item
            assert isinstance(item, bytes)
            yield item
    finally:
        stop_event.set()
        if stream is not None:
            for meth in ("stop_stream", "close"):
                fn = getattr(stream, meth, None)
                if callable(fn):
                    try:
                        fn()
                    except Exception:
                        pass
        if reader is not None and reader.is_alive():
            reader.join(timeout=1.0)
        try:
            pa.terminate()
        except Exception:
            pass
