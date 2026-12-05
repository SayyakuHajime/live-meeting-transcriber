import asyncio
from types import SimpleNamespace

from lmt.server import App


class FakePipeline:
    def __init__(self):
        self.recording, self.calls = False, []

    async def start(self, **kw):
        self.calls.append(("start", kw))
        self.recording = True

    async def stop(self):
        self.calls.append(("stop", {}))
        self.recording = False


def make_app():
    app = App.__new__(App)
    app.pipeline = FakePipeline()
    app.engine = SimpleNamespace(status="ready", error="")
    app._engine_lock = asyncio.Lock()
    app.language = "en-US"
    app.devices = {"default_mic": "mic0", "default_monitor": "spk0.monitor"}
    return app


async def test_toggle_starts_with_default_devices_then_stops():
    app = make_app()
    assert await app.toggle() is True
    assert app.pipeline.calls[0] == ("start", {"mic": "mic0", "sys_src": "spk0.monitor", "language": "en-US"})
    assert await app.toggle() is False
    assert app.pipeline.calls[1][0] == "stop"


async def test_missing_devices_become_none_not_empty_strings():
    app = make_app()
    app.devices = {"default_mic": "", "default_monitor": ""}
    await app.start_default()
    assert app.pipeline.calls[0][1]["mic"] is None and app.pipeline.calls[0][1]["sys_src"] is None


async def test_shutdown_closes_connected_websockets_so_exit_is_not_delayed():
    from aiohttp import web
    from aiohttp.test_utils import TestClient, TestServer
    from lmt.server import build_app

    class E:                      # minimal engine stand-in: no process, always "ready"
        status, error, detail, model_key, ws_url = "ready", "", "", "en", "ws://x"
        async def start(self, *a, **k): pass
        async def stop(self): pass
    import tempfile, pathlib
    app = build_app(E(), pathlib.Path(tempfile.mkdtemp()))
    async with TestClient(TestServer(app)) as client:
        ws = await client.ws_connect("/ws")
        await ws.receive_json()                         # initial state
        await app.shutdown()                            # what aiohttp runs on exit
        msg = await asyncio.wait_for(ws.receive(), 3)   # must be a close frame, not a hang
        assert msg.type in (aiohttp_close_types())


def aiohttp_close_types():
    import aiohttp
    return (aiohttp.WSMsgType.CLOSE, aiohttp.WSMsgType.CLOSING, aiohttp.WSMsgType.CLOSED)
