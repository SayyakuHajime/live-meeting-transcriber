"""HTTP + WebSocket bridge between the browser UI and the pipeline."""
from __future__ import annotations

import asyncio
import json
import os
from pathlib import Path

from aiohttp import WSMsgType, web

from . import audio
from .engine import MODELS, Engine, gpu_memory
from .pipeline import Demo, Pipeline
from .refine import Refiner

UI_DIR = Path(__file__).parent / "ui"


class App:
    def __init__(self, engine: Engine, data_dir: Path, demo: Demo | None, language: str = "en-US"):
        self.engine, self.demo, self.language = engine, demo, language
        self.clients: set[web.WebSocketResponse] = set()
        self.pipeline = Pipeline(engine, data_dir, self.broadcast, demo)
        self.pipeline.refiner = Refiner()
        self.devices = audio.list_sources()

    async def broadcast(self, msg: dict) -> None:
        data = json.dumps(msg)
        for ws in list(self.clients):
            try:
                await ws.send_str(data)
            except ConnectionError:
                self.clients.discard(ws)

    def state(self) -> dict:
        t = self.pipeline.transcript
        return {
            "type": "state",
            "engine": {"status": self.engine.status, "error": self.engine.error, "detail": self.engine.detail,
                       "model": self.engine.model_key, "language": self.language,
                       "models": {k: {"label": v["label"], "languages": v["languages"]} for k, v in MODELS.items()}},
            "devices": self.devices, "demo": bool(self.demo), "gpu": gpu_memory(),
            "recording": self.pipeline.recording, "session": t.snapshot() if t else None,
        }

    # ---- websocket ------------------------------------------------------
    async def ws(self, request: web.Request) -> web.WebSocketResponse:
        ws = web.WebSocketResponse(heartbeat=20)
        await ws.prepare(request)
        self.clients.add(ws)
        await ws.send_str(json.dumps(self.state()))
        try:
            async for m in ws:
                if m.type == WSMsgType.TEXT:
                    await self.handle(json.loads(m.data))
        finally:
            self.clients.discard(ws)
        return ws

    async def handle(self, msg: dict) -> None:
        kind, p = msg.get("type"), self.pipeline
        try:
            if kind == "start":
                self.language = msg.get("language", self.language)
                await p.start(mic=msg.get("mic"), sys_src=msg.get("sys"), language=self.language,
                              title=msg.get("title", ""))
            elif kind == "stop":
                await p.stop()
            elif kind == "rename" and p.transcript:
                p.transcript.rename(msg["key"], msg.get("name", ""))
                await self.broadcast({"type": "speakers", "speakers": p.transcript.speaker_summary()})
            elif kind == "title" and p.transcript:
                p.transcript.set_title(msg.get("title", ""))
                await self.broadcast({"type": "title", "title": p.transcript.title})
            elif kind == "engine" and not p.recording and msg.get("model") in MODELS:
                asyncio.create_task(self._restart_engine(msg["model"]))
            elif kind == "devices":
                self.devices = audio.list_sources()
                await self.broadcast(self.state())
        except Exception as e:  # surface to the UI instead of dying silently
            await self.broadcast({"type": "error", "message": str(e)})

    async def _restart_engine(self, model: str) -> None:
        self.language = MODELS[model]["languages"][0]
        self.engine.status = "starting"
        await self.broadcast(self.state())
        await self.engine.start(model)
        await self.broadcast(self.state())

    async def status_loop(self) -> None:
        last = None
        while True:
            await asyncio.sleep(2)
            cur = (self.engine.status, json.dumps(gpu_memory()))
            if cur != last and self.clients:
                last = cur
                await self.broadcast(self.state())

    # ---- control (shared by the WebSocket, HTTP and CLI) ------------------
    async def start_default(self) -> None:
        """Start with the default mic + default speaker monitor (what a hotkey wants)."""
        d = self.devices
        await self.pipeline.start(mic=d.get("default_mic") or None, sys_src=d.get("default_monitor") or None,
                                  language=self.language)

    async def toggle(self) -> bool:
        if self.pipeline.recording:
            await self.pipeline.stop()
        else:
            await self.start_default()
        return self.pipeline.recording

    def control_state(self) -> dict:
        return {"recording": self.pipeline.recording, "engine": self.engine.status, "error": self.engine.error}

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
    async def export(self, request: web.Request) -> web.Response:
        t = self.pipeline.transcript
        if not t:
            raise web.HTTPNotFound(text="No transcript yet")
        fmt = request.query.get("fmt", "md")
        try:
            body, mime = t.export(fmt)
        except ValueError:
            raise web.HTTPBadRequest(text="fmt must be md, srt, txt or json")
        safe = "".join(c if c.isalnum() or c in "-_" else "-" for c in t.title.lower()).strip("-") or "transcript"
        return web.Response(text=body, content_type=mime, charset="utf-8",
                            headers={"Content-Disposition": f'attachment; filename="{safe}-{t.session_id}.{fmt}"'})


def build_app(engine: Engine, data_dir: Path, demo: Demo | None = None, language: str = "en-US") -> web.Application:
    app_state = App(engine, data_dir, demo, language)
    app = web.Application()
    app["state"] = app_state

    async def index(_: web.Request) -> web.FileResponse:
        return web.FileResponse(UI_DIR / "index.html", headers={"Cache-Control": "no-store"})

    async def on_startup(a: web.Application) -> None:
        a["status_task"] = asyncio.create_task(app_state.status_loop())
        a["engine_task"] = asyncio.create_task(engine.start())
        if app_state.language == "mix" and app_state.pipeline.refiner:      # load Whisper while the engine loads
            a["refiner_task"] = asyncio.create_task(app_state.pipeline.refiner.ensure())

    async def on_cleanup(a: web.Application) -> None:
        a["status_task"].cancel()
        await app_state.pipeline.stop()
        await engine.stop()
        if app_state.pipeline.refiner:
            await app_state.pipeline.refiner.stop()

    app.add_routes([web.get("/", index), web.get("/ws", app_state.ws),
                    web.get("/api/export", app_state.export),
                    web.post("/api/{action:start|stop|toggle|status}", app_state.control),
                    web.get("/api/status", app_state.control),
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
