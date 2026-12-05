import os
import stat

import pytest
from aiohttp import WSMsgType, web
from aiohttp.test_utils import TestClient, TestServer

from lmt import security
from lmt.transcript import Transcript


@pytest.fixture
async def client():
    async def ok(request):
        return web.json_response({"ok": True})

    async def ws(request):
        sock = web.WebSocketResponse()
        await sock.prepare(request)
        await sock.send_str("hello")
        await sock.close()
        return sock

    app = web.Application(middlewares=[security.guard()])
    app.add_routes([web.get("/api/x", ok), web.post("/api/x", ok), web.get("/ws", ws)])
    async with TestClient(TestServer(app)) as c:
        c.hp = f"127.0.0.1:{c.port}"
        yield c


async def test_plain_clients_without_origin_are_allowed(client):          # overlay, curl, a phone app
    assert (await client.get("/api/x")).status == 200
    assert (await client.post("/api/x")).status == 200


async def test_same_origin_page_is_allowed(client):
    r = await client.post("/api/x", headers={"Origin": f"http://{client.hp}"})
    assert r.status == 200


@pytest.mark.parametrize("origin", ["https://evil.example", "http://evil.example:8700", "null", "file://", "http://127.0.0.1:9999"])
async def test_foreign_origin_is_refused_on_post_and_get(client, origin):
    assert (await client.post("/api/x", headers={"Origin": origin})).status == 403
    assert (await client.get("/api/x", headers={"Origin": origin})).status == 403


async def test_cross_site_websocket_is_refused_but_same_origin_works(client):
    with pytest.raises(Exception):
        await client.ws_connect("/ws", headers={"Origin": "https://evil.example"})
    sock = await client.ws_connect("/ws", headers={"Origin": f"http://{client.hp}"})
    assert (await sock.receive()).data == "hello"
    await sock.close()


@pytest.mark.parametrize("host", ["attacker.test:8700", "evil.example", "127.0.0.1.evil.test:8700", "localhost.evil.test"])
async def test_dns_rebinding_host_is_refused(client, host):
    assert (await client.get("/api/x", headers={"Host": host})).status == 403


def test_host_checking_edge_cases():
    names = security.allowed_names("")
    assert security.check("localhost:8700", None, names) is None
    assert security.check("[::1]:8700", None, names) is None
    assert security.check("127.0.0.1", "http://127.0.0.1", names) is None
    assert security.check("192.168.1.5:8700", None, names) is not None
    assert security.check("192.168.1.5:8700", None, security.allowed_names("192.168.1.5")) is None


def test_transcripts_are_private_to_the_user(tmp_path):
    sess = tmp_path / "sessions" / "2026-12-03_200449"
    t = Transcript("2026-12-03_200449", persist_path=sess / "transcript.jsonl")
    t.add_final("sys", "hello world again", [{"word": w, "speaker": 0, "start": i, "end": i + .5} for i, w in enumerate("hello world again".split())])
    t.set_title("Private")
    for p, want in ((sess, 0o700), (sess / "transcript.jsonl", 0o600), (sess / "meta.json", 0o600)):
        assert stat.S_IMODE(os.stat(p).st_mode) == want, p


def test_existing_world_readable_data_is_tightened(tmp_path):
    sess = tmp_path / "sessions" / "2026-12-03_200449"
    sess.mkdir(parents=True)
    f = sess / "transcript.jsonl"
    f.write_text("{}\n")
    os.chmod(f, 0o644), os.chmod(sess, 0o755), os.chmod(tmp_path, 0o755)
    security.harden_data_dir(tmp_path)
    assert [stat.S_IMODE(os.stat(p).st_mode) for p in (tmp_path, sess, f)] == [0o700, 0o700, 0o600]
