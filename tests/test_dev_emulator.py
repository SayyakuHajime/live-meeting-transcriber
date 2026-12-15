"""`--dev-emulator`: the Android emulator reaches this computer as 10.0.2.2, with connections arriving from 127.0.0.1.

Off by default (the Host guard refuses the name); on, it only widens the Host allowlist: a client that is not
local still needs a device token."""
import pathlib
import tempfile

import pytest
from aiohttp.test_utils import TestClient, TestServer

from lmt.server import build_app

EMU = {"Host": "10.0.2.2:8700"}


class E:                      # minimal engine stand-in: no process
    status, error, detail, model_key, ws_url = "ready", "", "", "en", "ws://x"

    async def start(self, *a, **k):
        pass

    async def stop(self):
        pass


def make(**kw):
    return build_app(E(), pathlib.Path(tempfile.mkdtemp()), **kw)


async def test_emulator_host_is_refused_by_default():
    async with TestClient(TestServer(make())) as c:
        assert (await c.get("/api/ping", headers=EMU)).status == 403


async def test_flag_lets_the_emulator_reach_the_local_server_without_a_token():
    async with TestClient(TestServer(make(dev_emulator=True))) as c:
        r = await c.get("/api/ping", headers=EMU)
        assert r.status == 200 and (await r.json())["ok"] is True


async def test_env_var_is_an_equivalent_opt_in(monkeypatch):
    monkeypatch.setenv("LMT_DEV_EMULATOR", "1")
    async with TestClient(TestServer(make())) as c:
        assert (await c.get("/api/ping", headers=EMU)).status == 200


async def test_flag_does_not_waive_the_token_for_a_remote_client():
    async with TestClient(TestServer(make(dev_emulator=True))) as c:
        r = await c.get("/api/ping", headers={**EMU, "X-Forwarded-For": "203.0.113.9"})      # a proxy: never local
        assert r.status == 401


async def test_a_foreign_host_is_still_refused_with_the_flag():
    async with TestClient(TestServer(make(dev_emulator=True))) as c:
        assert (await c.get("/api/ping", headers={"Host": "evil.example"})).status == 403
