"""Request guard and file permissions for the local server.

The server has no login, so the browser is the attacker: any web page the user has open can talk to
`http://127.0.0.1:<port>` (and to `ws://127.0.0.1:<port>/ws`, which browsers do not protect with CORS).
Measured on the unguarded server: a page on another origin could open the WebSocket and receive the live
state and transcript, POST `/api/toggle` to start recording the microphone, and, through DNS rebinding
(a hostname that resolves to 127.0.0.1, so the `Host` header is the attacker's), read `/api/sessions`.

Two rules close that, and neither affects non-browser clients (the overlay, curl, a phone app), which
send no `Origin` header:

* `Host` must be one of the names the server is meant to be reached by;
* if the request carries an `Origin` header (browsers always send it on WebSocket and cross-site POST),
  it must be this very server.
"""
from __future__ import annotations

import ipaddress
import os
from pathlib import Path
from typing import Callable, Protocol
from urllib.parse import urlsplit

from aiohttp import web

LOCAL_NAMES = {"127.0.0.1", "localhost", "[::1]", "::1"}
EMULATOR_HOST = "10.0.2.2"      # how the Android emulator sees this computer; only accepted with --dev-emulator

IS_LOOPBACK = web.RequestKey("is_loopback", bool)
DEVICE_ID = web.RequestKey("device_id", str)


def allowed_names(extra: str | None = None) -> set[str]:
    """Local names plus any in `extra` / $LMT_ALLOWED_HOSTS (comma separated; for a LAN address, later)."""
    names = set(LOCAL_NAMES)
    for item in (extra if extra is not None else os.environ.get("LMT_ALLOWED_HOSTS", "")).split(","):
        if item.strip():
            names.add(item.strip().lower())
    return names


def _hostname(host_header: str) -> str:
    h = host_header.strip().lower()
    if h.startswith("["):                       # [::1]:8700
        return h.split("]")[0] + "]"
    return h.rsplit(":", 1)[0] if h.count(":") == 1 else h


def check(host: str, origin: str | None, names: set[str]) -> str | None:
    """None when the request is acceptable, else the reason it is refused."""
    if _hostname(host) not in names:
        return "unexpected Host header"
    if origin is not None:
        if origin.strip().lower() == "null":
            return "opaque Origin"
        o = urlsplit(origin)
        if o.scheme not in ("http", "https") or (o.netloc or "").lower() != host.strip().lower():
            return "cross-origin request"
    return None


def peer_is_loopback(request: web.Request) -> bool:
    """True for a direct connection from this computer. A reverse proxy (it adds a forwarding header) makes
    every request look local, so such requests are never treated as loopback."""
    if "X-Forwarded-For" in request.headers or "Forwarded" in request.headers or "X-Real-IP" in request.headers:
        return False
    try:
        addr = ipaddress.ip_address((request.remote or "").split("%")[0])
    except ValueError:
        return False
    if getattr(addr, "ipv4_mapped", None):
        addr = addr.ipv4_mapped
    return addr.is_loopback


class Authenticator(Protocol):
    def authenticate(self, token: str) -> dict | None: ...


PUBLIC_REMOTE = ("POST", "/api/pair")          # a phone with no token yet may only redeem a pairing code


def bearer(request: web.Request) -> str:
    h = request.headers.get("Authorization", "")
    return h[7:].strip() if h[:7].lower() == "bearer " else ""


def guard(names: set[str] | None = None, auth: Authenticator | None = None,
          is_loopback: Callable[[web.Request], bool] = peer_is_loopback):
    """Host and Origin checks; with `auth`, clients that are not on this computer must also present a device token.

    Sets `request[IS_LOOPBACK]` and `request[DEVICE_ID]` ("" for loopback) for the handlers."""
    allowed = names if names is not None else allowed_names()

    @web.middleware
    async def middleware(request: web.Request, handler):
        reason = check(request.headers.get("Host", ""), request.headers.get("Origin"), allowed)
        if reason:
            raise web.HTTPForbidden(text=reason)
        local = request[IS_LOOPBACK] = is_loopback(request)
        request[DEVICE_ID] = ""
        if auth is not None and not local and (request.method, request.path) != PUBLIC_REMOTE:
            token = bearer(request)
            dev = auth.authenticate(token) if token else None
            if not dev:
                raise web.HTTPUnauthorized(text="pair this device first", headers={"WWW-Authenticate": "Bearer"})
            request[DEVICE_ID] = dev["id"]
        return await handler(request)

    return middleware


# ---- files -----------------------------------------------------------------
def harden_data_dir(data_dir: Path) -> None:
    """Transcripts are private: directories 0700, files 0600 (they were 0755/0644, readable by other users)."""
    root = data_dir / "sessions"
    for d in (data_dir, root):
        if d.is_dir():
            os.chmod(d, 0o700)
    if root.is_dir():
        for sess in root.iterdir():
            if sess.is_dir():
                os.chmod(sess, 0o700)
                for f in sess.iterdir():
                    if f.is_file():
                        os.chmod(f, 0o600)
    devices = data_dir / "devices.json"
    if devices.is_file():
        os.chmod(devices, 0o600)


def private_mkdir(path: Path) -> None:
    path.mkdir(parents=True, exist_ok=True, mode=0o700)


def open_private_append(path: Path):
    """Open for appending, creating the file as 0600."""
    fd = os.open(path, os.O_WRONLY | os.O_APPEND | os.O_CREAT, 0o600)
    return os.fdopen(fd, "a", encoding="utf-8")
