import asyncio
from pathlib import Path

from lmt import engine
from lmt.engine import Engine, model_cached


def fake_model(home: Path, model_id: str) -> None:
    d = home / ".cache/nemo-speech/models/nvidia" / engine.MODEL_DIRS[model_id] / "abc123"
    d.mkdir(parents=True)
    (d / "model.q8_0.gguf").write_bytes(b"x")


def test_model_cached_detects_downloaded_models(tmp_path, monkeypatch):
    monkeypatch.setattr(Path, "home", lambda: tmp_path)
    assert not model_cached("nemotron-en")
    fake_model(tmp_path, "nemotron-en")
    assert model_cached("nemotron-en") and not model_cached("nemotron-3-diarization")


async def test_first_run_pulls_only_missing_models_and_reports_progress(tmp_path, monkeypatch):
    monkeypatch.setattr(Path, "home", lambda: tmp_path)
    monkeypatch.setattr(engine, "find_binary", lambda: "/fake/nemo-speech")
    fake_model(tmp_path, "nemotron-en")                     # ASR model already there, diarizer missing
    e = Engine(8089, "en")
    pulled, details = [], []

    async def fake_run(*cmd, env=None):
        pulled.append(cmd[-1]); details.append(e.detail)
        fake_model(tmp_path, cmd[-1])
        return 0, ""
    monkeypatch.setattr(e, "_run", fake_run)
    assert await e._ensure_runtime() == "/fake/nemo-speech"
    assert pulled == ["nemotron-3-diarization"]
    assert details[0].startswith("First run")


async def test_failed_download_sets_a_readable_error(tmp_path, monkeypatch):
    monkeypatch.setattr(Path, "home", lambda: tmp_path)
    monkeypatch.setattr(engine, "find_binary", lambda: "/fake/nemo-speech")
    e = Engine(8089, "en")

    async def fail(*cmd, env=None):
        return 1, "network unreachable"
    monkeypatch.setattr(e, "_run", fail)
    assert await e._ensure_runtime() is None
    assert e.status == "error" and "network unreachable" in e.error
