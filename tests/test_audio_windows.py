"""Unit tests for Windows WASAPI audio capture (`lmt.audio_windows`) and platform dispatch."""
from __future__ import annotations

import math
import struct
import sys
from types import SimpleNamespace

import pytest

from lmt import audio, audio_windows


def _sine_pcm(rate: int, channels: int, duration_s: float, freq: float = 440.0, amp: int = 12000) -> bytes:
    n_frames = int(rate * duration_s)
    buf = bytearray()
    for i in range(n_frames):
        s = int(amp * math.sin(2.0 * math.pi * freq * i / rate))
        for _ in range(channels):
            buf.extend(struct.pack("<h", s))
    return bytes(buf)


class FakeStream:
    def __init__(self, chunks: list[bytes]):
        self._chunks = list(chunks)
        self.stopped = False
        self.closed = False

    def read(self, frames: int, exception_on_overflow: bool = False) -> bytes:
        if not self._chunks:
            return b""
        return self._chunks.pop(0)

    def stop_stream(self) -> None:
        self.stopped = True

    def close(self) -> None:
        self.closed = True


class FakePyAudioInstance:
    def __init__(self, devices: list[dict], streams: dict[int, FakeStream] | None = None,
                 default_input: int = 1, default_output: int = 2, loopback_dev: dict | None = None):
        self._devices = devices
        self._streams = streams or {}
        self._default_input = default_input
        self._default_output = default_output
        self._loopback_dev = loopback_dev
        self.terminated = False
        self.opened: list[dict] = []

    def get_host_api_info_by_type(self, api_type: int) -> dict:
        return {
            "index": 3,
            "name": "Windows WASAPI",
            "defaultInputDevice": self._default_input,
            "defaultOutputDevice": self._default_output,
        }

    def get_device_count(self) -> int:
        return len(self._devices)

    def get_device_info_by_index(self, idx: int) -> dict:
        for d in self._devices:
            if d["index"] == idx:
                return d
        raise IOError(f"Invalid device index {idx}")

    def get_default_wasapi_loopback(self) -> dict:
        if self._loopback_dev is None:
            raise OSError("no default loopback")
        return self._loopback_dev

    def open(self, **kwargs) -> FakeStream:
        self.opened.append(kwargs)
        return self._streams[kwargs["input_device_index"]]

    def terminate(self) -> None:
        self.terminated = True


def _sample_devices() -> list[dict]:
    return [
        {"index": 0, "hostApi": 0, "name": "MME Mic", "maxInputChannels": 1, "defaultSampleRate": 44100.0, "isLoopbackDevice": False},
        {"index": 1, "hostApi": 3, "name": "USB Microphone", "maxInputChannels": 1, "defaultSampleRate": 16000.0, "isLoopbackDevice": False},
        {"index": 2, "hostApi": 3, "name": "Speakers (Realtek)", "maxInputChannels": 0, "maxOutputChannels": 2, "defaultSampleRate": 48000.0, "isLoopbackDevice": False},
        {"index": 3, "hostApi": 3, "name": "Speakers (Realtek) [Loopback]", "maxInputChannels": 2, "defaultSampleRate": 48000.0, "isLoopbackDevice": True},
    ]


def test_list_sources_splits_wasapi_mics_and_loopback_monitors(monkeypatch):
    devices = _sample_devices()
    pa = FakePyAudioInstance(devices, default_input=1, default_output=2, loopback_dev=devices[3])
    fake_mod = SimpleNamespace(paWASAPI=13, paInt16=8, PyAudio=lambda: pa)
    monkeypatch.setattr(audio_windows, "_load_pyaudio", lambda: fake_mod)

    res = audio_windows.list_sources()
    assert res == {
        "mics": [{"name": "wasapi:mic:1", "description": "USB Microphone"}],
        "monitors": [{"name": "wasapi:loopback:3", "description": "Speakers (Realtek) [Loopback]"}],
        "default_mic": "wasapi:mic:1",
        "default_monitor": "wasapi:loopback:3",
    }
    assert pa.terminated is True


def test_list_sources_fallback_matches_default_output_name(monkeypatch):
    devices = _sample_devices()
    pa = FakePyAudioInstance(devices, default_input=1, default_output=2, loopback_dev=None)
    fake_mod = SimpleNamespace(paWASAPI=13, paInt16=8, PyAudio=lambda: pa)
    monkeypatch.setattr(audio_windows, "_load_pyaudio", lambda: fake_mod)

    res = audio_windows.list_sources()
    assert res["default_monitor"] == "wasapi:loopback:3"
    assert pa.terminated is True


def test_missing_pyaudiowpatch_degrades_cleanly(monkeypatch):
    def boom():
        raise RuntimeError("Windows audio capture requires pyaudiowpatch")

    monkeypatch.setattr(audio_windows, "_load_pyaudio", boom)
    assert audio_windows.list_sources() == {"mics": [], "monitors": [], "default_mic": "", "default_monitor": ""}

    async def _run():
        with pytest.raises(RuntimeError, match="pyaudiowpatch"):
            async for _ in audio_windows.capture("wasapi:mic:1"):
                pass

    import asyncio
    asyncio.run(_run())


async def test_capture_loopback_downmixes_and_resamples_48khz_stereo_to_16khz_mono(monkeypatch):
    devices = _sample_devices()
    # 0.5 seconds of 48 kHz stereo sine wave -> should produce ~5 chunks of 3200 bytes (16 kHz mono)
    raw = _sine_pcm(rate=48000, channels=2, duration_s=0.5)
    step = 4800 * 2 * 2  # 100 ms of 48 kHz stereo s16le
    stream = FakeStream([raw[i:i + step] for i in range(0, len(raw), step)])
    pa = FakePyAudioInstance(devices, streams={3: stream}, loopback_dev=devices[3])
    fake_mod = SimpleNamespace(paWASAPI=13, paInt16=8, PyAudio=lambda: pa)
    monkeypatch.setattr(audio_windows, "_load_pyaudio", lambda: fake_mod)

    chunks = [c async for c in audio_windows.capture("wasapi:loopback:3")]
    assert len(chunks) == 5
    assert all(len(c) == audio.CHUNK_BYTES for c in chunks)
    assert audio.rms_level(chunks[2]) > 0.2
    assert pa.opened[0]["input_device_index"] == 3
    assert pa.opened[0]["rate"] == 48000
    assert pa.opened[0]["channels"] == 2
    assert stream.stopped and stream.closed and pa.terminated


async def test_capture_mic_closes_cleanly_when_consumer_stops_early(monkeypatch):
    devices = _sample_devices()
    raw = _sine_pcm(rate=16000, channels=1, duration_s=0.1)
    stream = FakeStream([raw] * 20)
    pa = FakePyAudioInstance(devices, streams={1: stream})
    fake_mod = SimpleNamespace(paWASAPI=13, paInt16=8, PyAudio=lambda: pa)
    monkeypatch.setattr(audio_windows, "_load_pyaudio", lambda: fake_mod)

    gen = audio_windows.capture("wasapi:mic:1")
    first = await gen.__anext__()
    assert len(first) == audio.CHUNK_BYTES
    await gen.aclose()
    assert stream.stopped and stream.closed and pa.terminated


async def test_audio_dispatches_to_audio_windows_on_win32(monkeypatch):
    monkeypatch.setattr(sys, "platform", "win32")
    expected_sources = {"mics": [{"name": "wasapi:mic:1", "description": "Mic"}], "monitors": [], "default_mic": "wasapi:mic:1", "default_monitor": ""}
    monkeypatch.setattr(audio_windows, "list_sources", lambda: expected_sources)

    async def fake_win_capture(src: str):
        yield b"\x01\x00" * (audio.CHUNK_BYTES // 2)

    monkeypatch.setattr(audio_windows, "capture", fake_win_capture)

    assert audio.list_sources() == expected_sources
    got = [c async for c in audio.capture("wasapi:mic:1")]
    assert len(got) == 1 and len(got[0]) == audio.CHUNK_BYTES
