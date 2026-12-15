"""Tests for lazy Nemotron loading when started in --lang mix mode."""
from __future__ import annotations

import asyncio

from aiohttp.test_utils import TestClient, TestServer

from lmt import server
from lmt.pipeline import MIX
from lmt.server import APP_STATE, build_app


class SpyEngine:
    def __init__(self, model_key: str = "multi"):
        self.status = "stopped"
        self.error = ""
        self.detail = ""
        self.model_key = model_key
        self.ws_url = "ws://127.0.0.1:8089/ws"
        self.start_calls: list[str | None] = []
        self.stop_calls = 0

    async def start(self, model_key: str | None = None) -> None:
        self.start_calls.append(model_key)
        if model_key:
            self.model_key = model_key
        self.status = "ready"

    async def stop(self) -> None:
        self.stop_calls += 1
        self.status = "stopped"


class SpyRefiner:
    def __init__(self):
        self.status = "stopped"
        self.error = ""
        self.ensure_calls = 0
        self.stop_calls = 0
        self.stats = {"status": "stopped"}

    async def ensure(self) -> bool:
        self.ensure_calls += 1
        self.status = "ready"
        self.stats = {"status": "ready"}
        return True

    async def stop(self) -> None:
        self.stop_calls += 1
        self.status = "stopped"


async def test_mix_mode_skips_nemotron_on_startup_and_loads_whisper(tmp_path, monkeypatch):
    engine = SpyEngine(model_key="multi")
    refiner = SpyRefiner()
    monkeypatch.setattr(server, "Refiner", lambda: refiner)
    monkeypatch.setattr(server.audio, "list_sources", lambda: {"mics": [], "monitors": [], "default_mic": "", "default_monitor": ""})

    app = build_app(engine, tmp_path, language=MIX)
    async with TestClient(TestServer(app)):
        await asyncio.sleep(0.05)
        state = app[APP_STATE]
        assert state.lazy_engine is True
        assert engine.start_calls == []
        assert engine.status == "stopped"
        assert refiner.ensure_calls == 1
        assert state.engine_view()[0] == "ready"


async def test_non_mix_mode_starts_nemotron_on_startup(tmp_path, monkeypatch):
    engine = SpyEngine(model_key="en")
    refiner = SpyRefiner()
    monkeypatch.setattr(server, "Refiner", lambda: refiner)
    monkeypatch.setattr(server.audio, "list_sources", lambda: {"mics": [], "monitors": [], "default_mic": "", "default_monitor": ""})

    app = build_app(engine, tmp_path, language="en-US")
    async with TestClient(TestServer(app)):
        await asyncio.sleep(0.05)
        state = app[APP_STATE]
        assert state.lazy_engine is False
        assert engine.start_calls == [None]
        assert refiner.ensure_calls == 0


async def test_mix_mode_lazily_starts_nemotron_when_switching_to_ja_or_en(tmp_path, monkeypatch):
    engine = SpyEngine(model_key="multi")
    refiner = SpyRefiner()
    monkeypatch.setattr(server, "Refiner", lambda: refiner)
    monkeypatch.setattr(server.audio, "list_sources", lambda: {
        "mics": [{"name": "mic0", "description": "Mic 0"}],
        "monitors": [],
        "default_mic": "mic0",
        "default_monitor": "",
    })

    app = build_app(engine, tmp_path, language=MIX)
    started_langs: list[str] = []

    async def fake_start(**kw):
        started_langs.append(kw["language"])
        app[APP_STATE].pipeline.recording = True

    async def fake_stop():
        app[APP_STATE].pipeline.recording = False

    monkeypatch.setattr(app[APP_STATE].pipeline, "start", fake_start)
    monkeypatch.setattr(app[APP_STATE].pipeline, "stop", fake_stop)

    async with TestClient(TestServer(app)):
        await asyncio.sleep(0.05)
        state = app[APP_STATE]

        # Starting in mix mode keeps Nemotron unloaded
        await state.handle({"type": "start", "mic": "mic0", "language": MIX})
        assert engine.start_calls == []
        assert state.lazy_engine is True
        assert started_langs == [MIX]
        await state.handle({"type": "stop"})

        # Switching to ja-JP loads Nemotron on demand
        await state.handle({"type": "start", "mic": "mic0", "language": "ja-JP"})
        assert engine.start_calls == [None]
        assert engine.status == "ready"
        assert state.lazy_engine is False
        assert state.language == "ja-JP"
        assert started_langs == [MIX, "ja-JP"]


async def test_mix_mode_switching_model_in_settings_starts_nemotron_cleanly(tmp_path, monkeypatch):
    engine = SpyEngine(model_key="multi")
    refiner = SpyRefiner()
    monkeypatch.setattr(server, "Refiner", lambda: refiner)
    monkeypatch.setattr(server.audio, "list_sources", lambda: {"mics": [], "monitors": [], "default_mic": "", "default_monitor": ""})

    app = build_app(engine, tmp_path, language=MIX)
    async with TestClient(TestServer(app)):
        await asyncio.sleep(0.05)
        state = app[APP_STATE]
        assert engine.start_calls == []
        assert state.lazy_engine is True

        await state.handle({"type": "engine", "model": "en"})
        await asyncio.sleep(0.05)
        assert engine.start_calls == ["en"]
        assert engine.model_key == "en"
        assert engine.status == "ready"
        assert state.lazy_engine is False
        assert state.language == "en-US"
