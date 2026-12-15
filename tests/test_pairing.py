import json
import os
import stat

import pytest
from aiohttp import web
from aiohttp.test_utils import TestClient, TestServer

from lmt import pairing, security
from lmt.pairing import CODE_MAX_TRIES, CODE_TTL, DeviceStore, Lan, Pairing, PairingCodes, resolve_lan


class Clock:
    def __init__(self):
        self.now = 1_000_000.0

    def __call__(self):
        return self.now


@pytest.fixture
def clock():
    return Clock()


@pytest.fixture
async def rig(tmp_path, clock):
    """A small app with the real guard and pairing routes. A request is 'remote' unless it sends X-Peer: local."""
    lan = Lan(bind="0.0.0.0", port=8700, addresses=["100.64.1.2", "192.168.1.9"], tailscale=True)
    pair = Pairing(tmp_path, lan, clock)
    pair.rate.limit = 1000                                    # most tests are not about the rate limit

    async def ok(request):
        return web.json_response({"device": request[security.DEVICE_ID]})

    async def ws(request):
        sock = web.WebSocketResponse()
        await sock.prepare(request)
        pair.track(request[security.DEVICE_ID], sock)
        await sock.send_str("hello")
        async for _ in sock:
            pass
        pair.untrack(request[security.DEVICE_ID], sock)
        return sock

    names = security.allowed_names("") | lan.host_names
    app = web.Application(middlewares=[security.guard(names, auth=pair.store, is_loopback=lambda r: r.headers.get("X-Peer") == "local")])
    app.add_routes([web.get("/api/x", ok), web.get("/ws", ws), *pair.routes()])
    async with TestClient(TestServer(app)) as c:
        c.pair, c.tmp = pair, tmp_path
        yield c


LOCAL = {"X-Peer": "local"}


async def new_code(c) -> str:
    return (await (await c.post("/api/pair/new", headers=LOCAL)).json())["code"]


async def pair_phone(c, name="Pixel") -> str:
    r = await c.post("/api/pair", json={"code": await new_code(c), "device": name})
    assert r.status == 200
    return (await r.json())["token"]


def auth(token):
    return {"Authorization": f"Bearer {token}"}


async def test_loopback_needs_no_token(rig):
    r = await rig.get("/api/x", headers=LOCAL)
    assert r.status == 200 and (await r.json())["device"] == ""


async def test_remote_without_token_is_refused_everywhere_but_pair(rig):
    for path in ("/api/x", "/api/ping", "/api/devices", "/ws"):
        r = await rig.get(path)
        assert r.status == 401, path
        assert r.headers["WWW-Authenticate"] == "Bearer"
    assert (await rig.post("/api/pair/new")).status == 401
    assert (await rig.post("/api/pair", json={"code": "AAAA-AAAA"})).status == 403      # reachable, code is just wrong


async def test_token_is_not_accepted_in_the_query_string(rig):
    token = await pair_phone(rig)
    assert (await rig.get(f"/api/x?token={token}")).status == 401
    assert (await rig.get("/api/x", headers=auth(token))).status == 200


async def test_pairing_flow_and_ping(rig):
    token = await pair_phone(rig, "Pixel 9")
    ping = await (await rig.get("/api/ping", headers=auth(token))).json()
    assert ping["ok"] and ping["protocol"] == 1 and ping["server_id"] == rig.pair.server_id
    assert len(token) >= 43                                                              # 256 bits, urlsafe base64
    devices = (await (await rig.get("/api/devices", headers=LOCAL)).json())["devices"]
    assert [d["name"] for d in devices] == ["Pixel 9"] and "token_hash" not in devices[0]


async def test_pair_new_contract(rig):
    body = await (await rig.post("/api/pair/new", headers=LOCAL)).json()
    assert len(body["code"]) == 9 and body["code"][4] == "-" and body["expires_in"] == 120
    assert body["urls"] == ["http://100.64.1.2:8700", "http://192.168.1.9:8700"]
    assert body["uri"] == f"lmt://pair?host=100.64.1.2%3A8700&code={body['code'].replace('-', '')}&id={body['server_id']}"
    assert (await rig.post("/api/pair/new", headers=auth(await pair_phone(rig)))).status == 403   # a paired phone cannot mint codes


async def test_management_is_loopback_only_even_with_a_valid_token(rig):
    token = await pair_phone(rig)
    assert (await rig.get("/api/devices", headers=auth(token))).status == 403
    assert (await rig.get("/api/pair/qr.svg", headers=auth(token))).status == 403
    assert (await rig.delete("/api/devices/anything", headers=auth(token))).status == 403


async def test_code_is_single_use_and_typing_variants_work(rig):
    code = await new_code(rig)
    typed = code.lower().replace("-", " ")
    assert (await rig.post("/api/pair", json={"code": typed})).status == 200
    assert (await rig.post("/api/pair", json={"code": code})).status == 403              # reused


async def test_wrong_code_and_garbage_are_refused(rig):
    await new_code(rig)
    assert (await rig.post("/api/pair", json={"code": "ZZZZ-ZZZZ"})).status == 403
    assert (await rig.post("/api/pair", data=b"not json")).status == 400
    assert (await rig.post("/api/pair", json={"code": 5})).status == 400
    assert (await rig.post("/api/pair", json={"nope": 1})).status == 400


async def test_expired_code_is_refused(rig, clock):
    code = await new_code(rig)
    clock.now += CODE_TTL + 1
    assert (await rig.post("/api/pair", json={"code": code})).status == 403


async def test_code_is_burned_after_five_wrong_tries(rig):
    code = await new_code(rig)
    for _ in range(CODE_MAX_TRIES):
        assert (await rig.post("/api/pair", json={"code": "ZZZZ-ZZZZ"})).status == 403
    assert (await rig.post("/api/pair", json={"code": code})).status == 403              # even the right one now
    assert (await rig.post("/api/pair", json={"code": await new_code(rig)})).status == 200  # a fresh code works


async def test_pair_endpoint_is_rate_limited_per_peer(rig, clock):
    rig.pair.rate.limit = 3
    for _ in range(3):
        assert (await rig.post("/api/pair", json={"code": "ZZZZ-ZZZZ"})).status == 403
    r = await rig.post("/api/pair", json={"code": "ZZZZ-ZZZZ"})
    assert r.status == 429 and "Retry-After" in r.headers
    clock.now += 61
    assert (await rig.post("/api/pair", json={"code": "ZZZZ-ZZZZ"})).status == 403


async def test_revoke_invalidates_token_and_closes_open_socket(rig):
    token = await pair_phone(rig)
    sock = await rig.ws_connect("/ws", headers=auth(token))
    assert (await sock.receive()).data == "hello"
    dev = (await (await rig.get("/api/devices", headers=LOCAL)).json())["devices"][0]
    assert (await rig.delete(f"/api/devices/{dev['id']}", headers=LOCAL)).status == 200
    msg = await sock.receive()
    assert msg.type.name in ("CLOSE", "CLOSING", "CLOSED") and sock.close_code == 4001
    assert (await rig.get("/api/x", headers=auth(token))).status == 401
    assert (await rig.delete(f"/api/devices/{dev['id']}", headers=LOCAL)).status == 404


async def test_websocket_handshake_needs_the_header(rig):
    with pytest.raises(Exception):
        await rig.ws_connect("/ws")
    sock = await rig.ws_connect("/ws", headers=auth(await pair_phone(rig)))
    assert (await sock.receive()).data == "hello"
    await sock.close()


async def test_only_the_token_hash_is_stored_and_file_is_private(rig):
    token = await pair_phone(rig)
    path = rig.tmp / "devices.json"
    raw = path.read_text()
    assert token not in raw and json.loads(raw)["devices"][0]["token_hash"] != token
    assert stat.S_IMODE(os.stat(path).st_mode) == 0o600
    again = DeviceStore(path)                                                            # survives a restart, same server id
    assert again.server_id == rig.pair.server_id and again.authenticate(token)


async def test_reverse_proxy_requests_are_not_loopback():
    class R:
        def __init__(self, remote, headers=None):
            self.remote, self.headers = remote, headers or {}
    assert security.peer_is_loopback(R("127.0.0.1"))
    assert security.peer_is_loopback(R("::1"))
    assert security.peer_is_loopback(R("::ffff:127.0.0.1"))
    assert not security.peer_is_loopback(R("127.0.0.1", {"X-Forwarded-For": "8.8.8.8"}))
    assert not security.peer_is_loopback(R("100.64.1.2"))
    assert not security.peer_is_loopback(R(None))


async def test_qr_needs_an_active_matching_code(rig, clock):
    assert (await rig.get("/api/pair/qr.svg", headers=LOCAL)).status == 404
    code = await new_code(rig)
    r = await rig.get(f"/api/pair/qr.svg?code={code}", headers=LOCAL)
    assert r.status == 200 and r.content_type == "image/svg+xml" and b"<svg" in await r.read()
    assert (await rig.get("/api/pair/qr.svg?code=ZZZZ-ZZZZ", headers=LOCAL)).status == 404
    clock.now += CODE_TTL + 1
    assert (await rig.get("/api/pair/qr.svg", headers=LOCAL)).status == 404


# ---- Host header, bind selection --------------------------------------------
def test_host_header_accepts_own_lan_addresses_only_with_lan():
    plain = security.allowed_names("")
    lan = Lan(bind="100.64.1.2", port=8700, addresses=["100.64.1.2"], tailscale=True)
    names = plain | lan.host_names
    assert security.check("100.64.1.2:8700", None, names) is None
    assert security.check("100.64.1.2", None, names) is None
    assert security.check("100.64.1.2:8700", None, plain) is not None
    assert security.check("evil.example:8700", None, names) is not None
    assert security.check("100.64.1.3:8700", None, names) is not None


def test_cross_origin_still_refused_on_a_lan_host():
    names = security.allowed_names("") | {"100.64.1.2"}
    assert security.check("100.64.1.2:8700", "http://100.64.1.2:8700", names) is None
    assert security.check("100.64.1.2:8700", "https://evil.example", names) is not None


def test_bind_selection():
    both = ["192.168.1.9", "100.101.102.103"]
    lan = resolve_lan(None, 8700, both)
    assert (lan.bind, lan.addresses, lan.tailscale) == ("100.101.102.103", ["100.101.102.103"], True)
    lan = resolve_lan(None, 8700, ["192.168.1.9", "10.0.0.4"])
    assert (lan.bind, lan.tailscale) == ("0.0.0.0", False) and lan.addresses == ["10.0.0.4", "192.168.1.9"]
    assert pairing.lan_warning(lan) and "Tailscale" in pairing.lan_warning(lan)
    assert resolve_lan("192.168.1.9", 8700, both).bind == "192.168.1.9"
    assert resolve_lan("0.0.0.0", 8700, both).addresses[0] == "100.101.102.103"
    assert pairing.lan_warning(resolve_lan(None, 8700, both)) is not None          # plain HTTP is always flagged
    assert pairing.lan_warning(resolve_lan(None, 8700, both, tls=True)) is None


def test_code_alphabet_has_no_lookalikes_and_40_bits():
    assert len(pairing.CODE_ALPHABET) == 32 and not set("IO01") & set(pairing.CODE_ALPHABET)
    c = PairingCodes()
    assert len(c.new()) == 8 and set(c.code) <= set(pairing.CODE_ALPHABET)
