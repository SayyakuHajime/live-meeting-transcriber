import asyncio
import datetime as dt
import hashlib
import json
import os
import socket
import ssl
import stat
import urllib.request
from urllib.parse import parse_qs, urlsplit

import pytest
from aiohttp import web
from cryptography import x509

from lmt import security, tls
from lmt.pairing import Lan, Pairing, resolve_lan

IPS = ["100.64.1.2", "192.168.1.9"]


def test_cert_san_perms_and_fingerprint(tmp_path):
    c = tls.ensure_cert(tmp_path / "d", IPS, "box")
    cert = x509.load_pem_x509_certificate(c.cert_path.read_bytes())
    ips, names = tls._san(cert)
    assert {"100.64.1.2", "192.168.1.9", "127.0.0.1"} <= ips and {"box", "localhost"} <= names
    assert len(c.fingerprint) == 64 and c.fingerprint == hashlib.sha256(
        cert.public_bytes(__import__("cryptography").hazmat.primitives.serialization.Encoding.DER)).hexdigest()
    assert stat.S_IMODE(os.stat(c.key_path).st_mode) == 0o600
    assert stat.S_IMODE(os.stat(tmp_path / "d").st_mode) == 0o700
    assert (cert.not_valid_after_utc - cert.not_valid_before_utc).days <= 825
    assert cert.public_key().curve.name == "secp256r1"


def test_fingerprint_stable_across_restarts_and_regenerates(tmp_path):
    a = tls.ensure_cert(tmp_path, IPS, "box")
    b = tls.ensure_cert(tmp_path, list(reversed(IPS)), "box")
    assert b.fingerprint == a.fingerprint and not b.regenerated
    c = tls.ensure_cert(tmp_path, IPS + ["10.9.9.9"], "box")           # a new address
    assert c.regenerated and c.fingerprint != a.fingerprint and "address" in c.reason
    d = tls.ensure_cert(tmp_path, IPS + ["10.9.9.9"], "box",
                        now=dt.datetime.now(dt.timezone.utc) + dt.timedelta(days=900))   # expired
    assert d.regenerated and d.fingerprint != c.fingerprint and "expire" in d.reason
    assert tls.ensure_cert(tmp_path, IPS, "box2").regenerated          # new hostname


def test_corrupt_files_are_replaced(tmp_path):
    tls.ensure_cert(tmp_path, IPS, "box")
    (tmp_path / "key.pem").write_text("junk")
    assert tls.ensure_cert(tmp_path, IPS, "box").regenerated


def test_group():
    assert tls.group("a" * 8) == "aaaa aaaa"


def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


@pytest.fixture
async def served(tmp_path):
    """Pairing + guard on a real listener pair: HTTPS on 127.0.0.2 (stands in for the LAN address, so it is a
    'remote' peer from 127.0.0.1) and plain HTTP on 127.0.0.1, same port."""
    port = free_port()
    cert = tls.ensure_cert(tmp_path, ["127.0.0.2"], "box")
    lan = Lan(bind="127.0.0.2", port=port, addresses=["127.0.0.2"], tailscale=False, tls=True, fingerprint=cert.fingerprint)
    pair = Pairing(tmp_path, lan)
    pair.rate.limit = 1000

    async def ok(request):
        return web.json_response({"ok": True, "loopback": request[security.IS_LOOPBACK]})

    names = security.allowed_names("") | {"127.0.0.2"}
    # all of 127.0.0.0/8 is loopback, so tell the two listeners apart by the local address the peer connected to
    on_plain_listener = lambda r: r.transport.get_extra_info("sockname")[0] == "127.0.0.1"
    app = web.Application(middlewares=[security.guard(names, auth=pair.store, is_loopback=on_plain_listener)])
    app.add_routes([web.get("/api/x", ok), *pair.routes()])
    stop = asyncio.Event()
    task = asyncio.create_task(tls.serve(app, port, lan, tls.server_context(cert), stop))
    for _ in range(100):
        try:
            socket.create_connection(("127.0.0.1", port), timeout=0.2).close()
            break
        except OSError:
            await asyncio.sleep(0.05)
    yield port, cert, pair
    stop.set()
    await task


def get(url, headers=None, ctx=None):
    req = urllib.request.Request(url, headers=headers or {})
    try:
        with urllib.request.urlopen(req, timeout=5, context=ctx) as r:
            return r.status, json.load(r)
    except urllib.error.HTTPError as e:
        return e.code, {}


def peer_fingerprint(host, port):
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    ctx.check_hostname, ctx.verify_mode = False, ssl.CERT_NONE
    with socket.create_connection((host, port), timeout=5) as s, ctx.wrap_socket(s) as t:
        return hashlib.sha256(t.getpeercert(binary_form=True)).hexdigest()


def pinned_ok(host, port, pin):
    return peer_fingerprint(host, port) == pin


async def test_handshake_pin_accepts_right_and_rejects_wrong(served):
    port, cert, _ = served
    loop = asyncio.get_running_loop()
    assert await loop.run_in_executor(None, pinned_ok, "127.0.0.2", port, cert.fingerprint)
    assert not await loop.run_in_executor(None, pinned_ok, "127.0.0.2", port, "0" * 64)


async def test_plain_http_on_lan_address_fails_and_default_verification_rejects_self_signed(served):
    port, _, _ = served
    loop = asyncio.get_running_loop()
    with pytest.raises(Exception):
        await loop.run_in_executor(None, get, f"http://127.0.0.2:{port}/api/ping")
    with pytest.raises(Exception):
        await loop.run_in_executor(None, get, f"https://127.0.0.2:{port}/api/ping", None, ssl.create_default_context())


async def test_token_still_required_over_tls_and_ping_carries_fingerprint(served):
    port, cert, pair = served
    loop = asyncio.get_running_loop()
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    ctx.check_hostname, ctx.verify_mode = False, ssl.CERT_NONE
    base = f"https://127.0.0.2:{port}"
    assert (await loop.run_in_executor(None, get, f"{base}/api/x", None, ctx))[0] == 401
    status, body = await loop.run_in_executor(None, get, f"{base}/api/ping", None, ctx)
    # /api/ping needs a token from a remote peer like everything but pairing
    assert status == 401
    token, _ = pair.store.add("t")
    status, body = await loop.run_in_executor(None, get, f"{base}/api/ping", {"Authorization": f"Bearer {token}"}, ctx)
    assert status == 200 and body["fingerprint"] == cert.fingerprint
    assert (await loop.run_in_executor(None, get, f"{base}/api/x", {"Authorization": f"Bearer {token}"}, ctx))[0] == 200


async def test_loopback_stays_plain_http_without_a_token(served):
    port, cert, _ = served
    loop = asyncio.get_running_loop()
    status, body = await loop.run_in_executor(None, get, f"http://127.0.0.1:{port}/api/x")
    assert status == 200 and body["loopback"] is True
    status, body = await loop.run_in_executor(None, get, f"http://127.0.0.1:{port}/api/ping")
    assert body["fingerprint"] == cert.fingerprint
    # and the same port does not speak TLS on loopback
    with pytest.raises(Exception):
        ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
        ctx.check_hostname, ctx.verify_mode = False, ssl.CERT_NONE
        await loop.run_in_executor(None, get, f"https://127.0.0.1:{port}/api/x", None, ctx)


async def test_pair_new_fields_and_qr_uri(served):
    port, cert, _ = served
    loop = asyncio.get_running_loop()

    def post():
        req = urllib.request.Request(f"http://127.0.0.1:{port}/api/pair/new", method="POST", data=b"")
        with urllib.request.urlopen(req, timeout=5) as r:
            return json.load(r)
    body = await loop.run_in_executor(None, post)
    assert body["fingerprint"] == cert.fingerprint and body["tls"] is True
    assert body["urls"] == [f"https://127.0.0.2:{port}"]
    q = parse_qs(urlsplit(body["uri"]).query)
    assert q["fp"] == [cert.fingerprint] and q["host"] == [f"127.0.0.2:{port}"] and q["id"] == [body["server_id"]]
    assert body["uri"].startswith("lmt://pair?host=127.0.0.2%3A")


def test_no_tls_path_has_http_urls_no_fp_and_a_warning(tmp_path):
    lan = resolve_lan(None, 8700, ["100.64.1.2"], tls=False)
    pair = Pairing(tmp_path, lan)
    assert lan.urls == ["http://100.64.1.2:8700"] and "fp=" not in pair.uri("ABCDEFGH")
    from lmt.pairing import lan_warning
    assert "--no-tls" in lan_warning(lan)


def test_wildcard_bind_with_tls_listens_on_concrete_addresses():
    lan = resolve_lan(None, 8700, ["192.168.1.9", "10.0.0.4"], tls=True)
    assert lan.bind == "0.0.0.0" and lan.listen_addresses == ["10.0.0.4", "192.168.1.9"]
    assert resolve_lan(None, 8700, ["192.168.1.9", "10.0.0.4"]).listen_addresses == ["0.0.0.0"]


def test_cli_module_imports():
    """`lmt` is only started by hand, so a syntax slip in __main__ (it happened) is otherwise invisible."""
    import importlib
    assert callable(importlib.import_module("lmt.__main__").main)
