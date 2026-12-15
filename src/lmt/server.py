"""HTTP + WebSocket bridge between the browser UI and the pipeline."""
from __future__ import annotations

import asyncio
import json
import os
from pathlib import Path

from aiohttp import WSMsgType, web

from . import audio, security, sessions
from .pairing import Lan, Pairing
from .engine import MODELS, Engine, gpu_memory
from .ambient import PROTOCOL

from .pipeline import MIX, Demo, Pipeline
from .refine import Refiner
from .transcript import Transcript

LANGUAGES = {"en-US", "ja-JP", "auto", "mix"}

UI_DIR = Path(__file__).parent / "ui"
_MODELS_VIEW = {k: {"label": v["label"], "languages": v["languages"]} for k, v in MODELS.items()}


class App:
    def __init__(self, engine: Engine, data_dir: Path, demo: Demo | None, language: str = "en-US", pairing: Pairing | None = None):
        self.engine, self.demo, self.language = engine, demo, language
        self.pairing = pairing
        self.clients: set[web.WebSocketResponse] = set()
        self.pipeline = Pipeline(engine, data_dir, self.broadcast, demo)
        self.pipeline.refiner = Refiner()
        self.devices = audio.list_sources()
        self.lazy_engine = language == MIX      # mixed mode needs no Nemotron: load it only if another mode is used
        self._engine_lock = asyncio.Lock()
        self._gpu = gpu_memory()                # refreshed by status_loop; state() must not run nvidia-smi on the loop

    async def broadcast(self, msg: dict) -> None:
        if not self.clients:
            return                                 # nobody is listening: do not even serialise (levels run 5x a second)
        data = json.dumps(msg)

        async def send(ws: web.WebSocketResponse) -> None:
            try:
                await asyncio.wait_for(ws.send_str(data), 2.0)     # a phone that left the Wi-Fi must not stall the rest
            except (ConnectionError, RuntimeError, OSError, asyncio.TimeoutError):
                self.clients.discard(ws)
                ws.force_close()

        if len(self.clients) == 1:
            await send(next(iter(self.clients)))
        else:
            await asyncio.gather(*(send(ws) for ws in list(self.clients)))

    def engine_view(self) -> tuple[str, str]:
        """(status, detail) shown to the windows. In mixed mode "ready" means Whisper is loaded."""
        if self.language == MIX and self.pipeline.refiner:
            st = self.pipeline.refiner.status
            return ({"stopped": "starting", "ready": "ready", "starting": "starting", "error": "error"}[st],
                    "Loading Whisper (Indonesian + Japanese)" if st != "ready" else "")
        if self.lazy_engine and self.engine.status == "stopped":
            return "ready", ""                      # starts on the first Start in a Nemotron mode
        return self.engine.status, self.engine.detail

    async def _ensure_engine(self, language: str) -> None:
        if language == MIX:
            return
        async with self._engine_lock:               # two Starts must not spawn two engines on one port
            if self.engine.status in ("stopped", "error"):      # a failed start can be retried
                self.lazy_engine = False
                await self.broadcast({"type": "warn", "message": "Loading the speech engine (about 25 s)"})
                await self.engine.start()
                await self.broadcast(self.state())

    def state(self) -> dict:
        t = self.pipeline.transcript
        status, detail = self.engine_view()
        return {
            "type": "state", "protocol": PROTOCOL,
            "engine": {"status": status, "error": self.engine.error, "detail": detail,
                       "model": self.engine.model_key, "language": self.language,
                       "models": _MODELS_VIEW},
            "devices": self.devices, "demo": bool(self.demo), "gpu": self._gpu,
            "recording": self.pipeline.recording, "session": t.snapshot() if t else None,
        }

    # ---- websocket ------------------------------------------------------
    async def ws(self, request: web.Request) -> web.WebSocketResponse:
        ws = web.WebSocketResponse(heartbeat=20, max_msg_size=64 * 1024)     # control messages are tiny
        await ws.prepare(request)
        self.clients.add(ws)
        device_id = request.get(security.DEVICE_ID, "")
        if self.pairing:
            self.pairing.track(device_id, ws)
        await ws.send_str(json.dumps(self.state()))
        try:
            async for m in ws:
                if m.type == WSMsgType.TEXT:
                    try:
                        msg = json.loads(m.data)
                    except ValueError:
                        msg = None
                    if not isinstance(msg, dict):
                        await ws.send_str(json.dumps({"type": "error", "message": "expected a JSON object"}))
                        continue
                    await self.handle(msg)
        finally:
            self.clients.discard(ws)
            if self.pairing:
                self.pairing.untrack(device_id, ws)
        return ws

    @staticmethod
    def _text(msg: dict, key: str, limit: int = 200) -> str:
        v = msg.get(key, "")
        if not isinstance(v, str) or len(v) > limit:
            raise RuntimeError(f"{key} must be text of at most {limit} characters")
        return v

    async def handle(self, msg: dict) -> None:
        kind, p = msg.get("type"), self.pipeline
        try:
            if kind == "start":
                language = msg.get("language", self.language)
                if language not in LANGUAGES:
                    raise RuntimeError(f"language must be one of {', '.join(sorted(LANGUAGES))}")
                names = {d["name"] for d in self.devices.get("mics", []) + self.devices.get("monitors", [])}
                for key in ("mic", "sys"):
                    if msg.get(key) and msg[key] not in names:      # only devices the system actually lists
                        raise RuntimeError(f"unknown audio device for {key}")
                self.language = language
                await self._ensure_engine(self.language)
                await p.start(mic=msg.get("mic") or None, sys_src=msg.get("sys") or None, language=self.language,
                              title=self._text(msg, "title"))
            elif kind == "stop":
                await p.stop()
            elif kind == "rename" and p.transcript:
                p.transcript.rename(self._text(msg, "key", 40), self._text(msg, "name"))
                await self.broadcast({"type": "speakers", "speakers": p.transcript.speaker_summary()})
            elif kind == "title" and p.transcript:
                p.transcript.set_title(self._text(msg, "title"))
                await self.broadcast({"type": "title", "title": p.transcript.title})
            elif kind == "engine" and not p.recording and msg.get("model") in MODELS:
                asyncio.create_task(self._restart_engine(msg["model"]))
            elif kind == "devices":
                self.devices = await asyncio.get_running_loop().run_in_executor(None, audio.list_sources)
                await self.broadcast(self.state())
        except Exception as e:  # surface to the UI instead of dying silently
            await self.broadcast({"type": "error", "message": str(e)})

    async def _restart_engine(self, model: str) -> None:
        async with self._engine_lock:
            self.lazy_engine = False
            self.language = MODELS[model]["languages"][0]
            self.engine.status = "starting"
            await self.broadcast(self.state())
            await self.engine.start(model)
            await self.broadcast(self.state())

    async def status_loop(self) -> None:
        last_engine, last_gpu = None, None
        while True:
            await asyncio.sleep(2)
            if not self.clients:
                continue
            gpu = self._gpu = await asyncio.get_running_loop().run_in_executor(None, gpu_memory)   # nvidia-smi: not on the loop
            cur = self.engine_view()
            if cur != last_engine:                  # engine state changed: send everything
                last_engine = cur
                await self.broadcast(self.state())
            elif gpu != last_gpu:                   # only VRAM moved: a small message, the transcript is not resent
                await self.broadcast({"type": "gpu", "gpu": gpu})
            last_gpu = gpu

    # ---- control (shared by the WebSocket, HTTP and CLI) ------------------
    async def start_default(self) -> None:
        """Start with the default mic + default speaker monitor (what a hotkey wants)."""
        d = self.devices
        await self._ensure_engine(self.language)
        await self.pipeline.start(mic=d.get("default_mic") or None, sys_src=d.get("default_monitor") or None,
                                  language=self.language)

    async def toggle(self) -> bool:
        if self.pipeline.recording:
            await self.pipeline.stop()
        else:
            await self.start_default()
        return self.pipeline.recording

    def control_state(self) -> dict:
        return {"recording": self.pipeline.recording, "engine": self.engine_view()[0], "error": self.engine.error,
                "whisper": self.pipeline.refiner.stats if self.pipeline.refiner else None}

    async def control(self, request: web.Request) -> web.Response:
        action = request.match_info.get("action", "status")
        try:
            if action == "toggle":
                await self.toggle()
            elif action == "start":
                await self.start_default()
            elif action == "stop":
                await self.pipeline.stop()
            elif action != "status":
                raise web.HTTPNotFound(text="actions: start, stop, toggle, status")
        except RuntimeError as e:      # engine not ready, no sources, ...
            return web.json_response({**self.control_state(), "error": str(e)}, status=409)
        return web.json_response(self.control_state())

    # ---- http -----------------------------------------------------------
    @staticmethod
    def _download(t: Transcript, fmt: str) -> web.Response:
        try:
            body, mime = t.export(fmt)
        except ValueError:
            raise web.HTTPBadRequest(text="fmt must be md, srt, txt or json")
        safe = "".join(c if c.isalnum() or c in "-_" else "-" for c in t.title.lower()).strip("-") or "transcript"
        return web.Response(text=body, content_type=mime, charset="utf-8",
                            headers={"Content-Disposition": f'attachment; filename="{safe}-{t.session_id}.{fmt}"'})

    async def export(self, request: web.Request) -> web.Response:
        t = self.pipeline.transcript
        if not t:
            raise web.HTTPNotFound(text="No transcript yet")
        return self._download(t, request.query.get("fmt", "md"))

    # ---- saved sessions --------------------------------------------------
    async def _session(self, request: web.Request) -> Transcript:
        sid = request.match_info["id"]
        live = self.pipeline.transcript if self.pipeline.recording else None
        t = live if (live and live.session_id == sid) else await asyncio.get_running_loop().run_in_executor(
            None, sessions.load, self.pipeline.data_dir, sid)
        if t is None:
            raise web.HTTPNotFound(text="No such session")
        return t

    async def sessions_list(self, request: web.Request) -> web.Response:
        try:
            limit = min(max(int(request.query.get("limit", "50")), 1), 500)
        except ValueError:
            raise web.HTTPBadRequest(text="limit must be a number")
        live = self.pipeline.transcript if self.pipeline.recording else None
        items = await asyncio.get_running_loop().run_in_executor(
            None, lambda: sessions.list_sessions(self.pipeline.data_dir, limit, live))
        return web.json_response({"sessions": items})

    async def session_get(self, request: web.Request) -> web.Response:
        return web.json_response((await self._session(request)).snapshot())

    async def session_export(self, request: web.Request) -> web.Response:
        return self._download(await self._session(request), request.query.get("fmt", "md"))


APP_STATE = web.AppKey("state", App)
PAIRING = web.AppKey("pairing", Pairing)
STATUS_TASK = web.AppKey("status_task", asyncio.Task)
ENGINE_TASK = web.AppKey("engine_task", asyncio.Task)
REFINER_TASK = web.AppKey("refiner_task", asyncio.Task)


def build_app(engine: Engine, data_dir: Path, demo: Demo | None = None, language: str = "en-US",
              lan: Lan | None = None, dev_emulator: bool = False) -> web.Application:
    """`lan` (from --lan) lets phones reach the server; they still need a paired device token.

    `dev_emulator` (--dev-emulator or LMT_DEV_EMULATOR=1) also accepts `Host: 10.0.2.2`, the name under which
    the Android emulator reaches this computer. Such connections arrive from 127.0.0.1, so they are local
    and need no token; that is why it is an explicit opt-in for development, never the default."""
    security.private_mkdir(data_dir)
    pairing = Pairing(data_dir, lan)
    app_state = App(engine, data_dir, demo, language, pairing)
    security.harden_data_dir(data_dir)
    names = security.allowed_names() | (lan.host_names if lan else set())
    if dev_emulator or os.environ.get("LMT_DEV_EMULATOR") == "1":
        names.add(security.EMULATOR_HOST)
    app = web.Application(middlewares=[security.guard(names, auth=pairing.store)])
    app[APP_STATE] = app_state
    app[PAIRING] = pairing

    async def index(_: web.Request) -> web.FileResponse:
        return web.FileResponse(UI_DIR / "index.html", headers={"Cache-Control": "no-store"})

    async def on_startup(a: web.Application) -> None:
        a[STATUS_TASK] = asyncio.create_task(app_state.status_loop())
        if not app_state.lazy_engine:
            a[ENGINE_TASK] = asyncio.create_task(engine.start())
        if app_state.language == "mix" and app_state.pipeline.refiner:      # load Whisper while the engine loads
            a[REFINER_TASK] = asyncio.create_task(app_state.pipeline.refiner.ensure())

    async def on_cleanup(a: web.Application) -> None:
        pending = [a[k] for k in (STATUS_TASK, ENGINE_TASK, REFINER_TASK) if k in a]
        for task in pending:
            task.cancel()
        await asyncio.gather(*pending, return_exceptions=True)
        await app_state.pipeline.stop()
        await engine.stop()
        if app_state.pipeline.refiner:
            await app_state.pipeline.refiner.stop()

    app.add_routes([web.get("/", index), web.get("/ws", app_state.ws),
                    web.get("/api/export", app_state.export),
                    web.get("/api/sessions", app_state.sessions_list),
                    web.get("/api/sessions/{id}", app_state.session_get),
                    web.get("/api/sessions/{id}/export", app_state.session_export),
                    web.post("/api/{action:start|stop|toggle|status}", app_state.control),
                    web.get("/api/status", app_state.control),
                    *pairing.routes(),
                    web.static("/static", UI_DIR, show_index=False)])
    async def on_shutdown(a: web.Application) -> None:
        # Connected pages/windows would otherwise keep shutdown waiting for their heartbeat to time out (~25 s),
        # and the engine (GPU memory) is only stopped afterwards.
        await asyncio.gather(*(ws.close(code=1001, message=b"server shutdown") for ws in list(app_state.clients)),
                             return_exceptions=True)

    app.on_startup.append(on_startup)
    app.on_shutdown.append(on_shutdown)
    app.on_cleanup.append(on_cleanup)
    return app


def default_data_dir() -> Path:
    base = os.environ.get("XDG_DATA_HOME") or str(Path.home() / ".local/share")
    return Path(base) / "live-meeting-transcriber"
