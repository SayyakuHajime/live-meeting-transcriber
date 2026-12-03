"""Manage the nemo-speech inference server (one process, models loaded once)."""
from __future__ import annotations

import asyncio
import atexit
import os
import shutil
import subprocess
from pathlib import Path

import aiohttp

# UI-facing model choices -> nemo-speech model ids
MODELS = {
    "en": {"id": "nemotron-en", "label": "English · best accuracy", "languages": ["en-US"]},
    "multi": {"id": "nemotron-3.5", "label": "Multilingual · EN, JA +30",
              "languages": ["en-US", "ja-JP", "auto", "mix"]},
}


# nemo-speech model id -> repo folder name inside ~/.cache/nemo-speech/models/nvidia/
MODEL_DIRS = {"nemotron-en": "nemotron-speech-streaming-en-0.6b", "nemotron-3.5": "nemotron-3.5-asr-streaming-0.6b",
              "nemotron-3-diarization": "Nemotron-3-Diarization"}
INSTALL_URL = "https://github.com/NVIDIA/NeMo-Speech.cpp/raw/main/scripts/install.sh"


def model_cached(model_id: str) -> bool:
    base = Path.home() / ".cache/nemo-speech/models/nvidia" / MODEL_DIRS.get(model_id, model_id)
    return any(base.glob("*/*.gguf"))


def find_binary() -> str | None:
    return shutil.which("nemo-speech") or (str(p) if (p := Path.home() / ".local/bin/nemo-speech").exists() else None)


def gpu_memory() -> dict | None:
    try:
        out = subprocess.run(
            ["nvidia-smi", "--query-gpu=name,memory.used,memory.total", "--format=csv,noheader,nounits"],
            capture_output=True, text=True, timeout=3).stdout.strip().splitlines()[0]
        name, used, total = [x.strip() for x in out.split(",")]
        return {"name": name, "used_mib": int(used), "total_mib": int(total)}
    except (OSError, IndexError, ValueError, subprocess.TimeoutExpired):
        return None


class Engine:
    def __init__(self, port: int, model_key: str = "en", external_url: str | None = None):
        self.port = port
        self.model_key = model_key
        self.external_url = external_url
        self.proc: asyncio.subprocess.Process | None = None
        self.status = "stopped"      # stopped | starting | ready | error
        self.error = ""
        self.detail = ""             # human text while starting, e.g. "Downloading models (first run)"
        self._log: list[str] = []
        atexit.register(self._kill_now)      # last resort: never leave a GPU process behind

    def _kill_now(self) -> None:
        if self.proc and self.proc.returncode is None:
            try:
                self.proc.kill()
            except ProcessLookupError:
                pass

    @property
    def base(self) -> str:
        return self.external_url or f"http://127.0.0.1:{self.port}"

    @property
    def ws_url(self) -> str:
        return self.base.replace("http", "ws", 1) + "/v1/audio/transcriptions/realtime"

    async def start(self, model_key: str | None = None) -> None:
        if model_key:
            self.model_key = model_key
        if self.external_url:
            await self._wait_ready()
            return
        await self.stop()
        self.status, self.error, self._log, self.detail = "starting", "", [], ""
        binary = await self._ensure_runtime()
        if not binary:
            return
        self.detail = "Loading the speech model"
        env = {k: v for k, v in os.environ.items() if k != "LD_LIBRARY_PATH"}  # CUDA 12 libs break nemo-speech
        cmd = [binary, "serve", "--asr-model", MODELS[self.model_key]["id"],
               "--diar-model", "nemotron-3-diarization", "--asr.endpointing.enable=true",
               "--host", "127.0.0.1", "--port", str(self.port), "--no-ui"]
        self.proc = await asyncio.create_subprocess_exec(
            *cmd, env=env, stdout=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.STDOUT)
        asyncio.create_task(self._drain(self.proc))
        await self._wait_ready()

    async def _run(self, *cmd: str, env: dict | None = None) -> tuple[int, str]:
        proc = await asyncio.create_subprocess_exec(*cmd, env=env, stdout=asyncio.subprocess.PIPE,
                                                    stderr=asyncio.subprocess.STDOUT)
        out, _ = await proc.communicate()
        return proc.returncode or 0, out.decode(errors="replace")

    async def _ensure_runtime(self) -> str | None:
        """First run: install the NeMo-Speech.cpp runtime and pull the models that are missing."""
        env = {k: v for k, v in os.environ.items() if k != "LD_LIBRARY_PATH"}
        binary = find_binary()
        if not binary:
            self.detail = "First run: downloading the speech engine (about 1 GB)"
            backend = "cuda" if shutil.which("nvidia-smi") else "cpu"
            code, out = await self._run("sh", "-c", f'curl -fsSL "{INSTALL_URL}" | sh -s -- --backend {backend} --no-modify-path --binary-only', env=env)
            binary = find_binary()
            if not binary:
                self.status, self.error = "error", "Could not install the speech engine: " + out.strip()[-300:]
                return None
        wanted = [MODELS[self.model_key]["id"], "nemotron-3-diarization"]
        for mid in wanted:
            if not model_cached(mid):
                self.detail = f"First run: downloading model {mid} (about 0.7 GB)"
                code, out = await self._run(binary, "pull", mid, env=env)
                if code != 0 or not model_cached(mid):
                    self.status, self.error = "error", f"Could not download model {mid}: " + out.strip()[-300:]
                    return None
        return binary

    async def _drain(self, proc: asyncio.subprocess.Process) -> None:
        assert proc.stdout
        async for line in proc.stdout:
            self._log.append(line.decode(errors="replace").rstrip())
            del self._log[:-60]
        if proc is self.proc and self.status != "stopped":
            self.status, self.error = "error", "engine exited: " + " | ".join(self._log[-3:])

    async def _wait_ready(self, timeout: float = 120) -> None:
        loop = asyncio.get_running_loop()
        deadline = loop.time() + timeout
        async with aiohttp.ClientSession() as s:
            while loop.time() < deadline:
                if self.status == "error":
                    return
                try:
                    async with s.get(self.base + "/ready", timeout=aiohttp.ClientTimeout(total=2)) as r:
                        if r.status == 200:
                            self.status, self.detail = "ready", ""
                            return
                except (aiohttp.ClientError, asyncio.TimeoutError):
                    pass
                await asyncio.sleep(0.5)
        self.status, self.error = "error", "engine did not become ready in time"

    async def stop(self) -> None:
        proc, self.proc = self.proc, None
        self.status = "stopped"
        if proc and proc.returncode is None:
            proc.terminate()
            try:
                await asyncio.wait_for(proc.wait(), 8)
            except asyncio.TimeoutError:
                proc.kill()
                await proc.wait()
