"""Phone pairing and per-device tokens (roadmap 1.2).

Model: loopback clients (the overlay, the web page, curl) need nothing. A client on any other address needs
`Authorization: Bearer <token>`, obtained once by typing or scanning a short pairing code that the desktop
shows. The server stores only the SHA-256 of each token, so a leaked `devices.json` cannot be replayed.

Transport is HTTPS/WSS with a self-signed certificate that the phone pins by fingerprint (lmt.tls); the
plain-HTTP LAN mode is the unsafe `--no-tls` opt-out (see docs/protocol.md).
"""
from __future__ import annotations

import hashlib
import hmac
import ipaddress
import json
import os
import secrets
import socket
import subprocess
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable
from urllib.parse import quote

from aiohttp import web

from .security import IS_LOOPBACK

CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"      # 32 symbols (no I, O, 0, 1): 8 characters = 40 bits
CODE_LENGTH = 8
CODE_TTL = 120.0
CODE_MAX_TRIES = 5
PAIR_RATE = (10, 60.0)                                   # requests per peer per window (seconds)
LAST_SEEN_WRITE_EVERY = 60.0
TAILSCALE_NET = ipaddress.ip_network("100.64.0.0/10")


# ---- addresses ---------------------------------------------------------------
def local_ipv4s() -> list[str]:
    """Non-loopback IPv4 addresses of this machine, without third-party packages."""
    found: list[str] = []
    try:
        out = subprocess.run(["ip", "-4", "-o", "addr", "show"], capture_output=True, text=True, timeout=3).stdout
        for line in out.splitlines():
            parts = line.split()
            if "inet" in parts:
                found.append(parts[parts.index("inet") + 1].split("/")[0])
    except (OSError, subprocess.SubprocessError):
        pass
    if not found:
        try:
            found = [i[4][0] for i in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET)]
        except OSError:
            pass
    return [a for a in dict.fromkeys(found) if not ipaddress.ip_address(a).is_loopback]


def is_tailscale(addr: str) -> bool:
    try:
        return ipaddress.ip_address(addr) in TAILSCALE_NET
    except ValueError:
        return False


@dataclass
class Lan:
    """Where the server is reachable from other devices. `None` of this exists without --lan."""
    bind: str
    port: int
    addresses: list[str]                 # what clients should type, Tailscale first
    tailscale: bool
    tls: bool = False
    fingerprint: str = ""                # lowercase hex SHA-256 of the DER certificate when tls

    @property
    def scheme(self) -> str:
        return "https" if self.tls else "http"

    @property
    def urls(self) -> list[str]:
        return [f"{self.scheme}://{a}:{self.port}" for a in self.addresses]

    @property
    def listen_addresses(self) -> list[str]:
        """Addresses to listen on for phones. With TLS the loopback listener must stay plain HTTP on the same
        port, so a 0.0.0.0 wildcard (which would also take 127.0.0.1) is replaced by the concrete addresses."""
        if self.bind == "0.0.0.0" and self.tls:
            return list(self.addresses)
        return [self.bind]

    @property
    def host_names(self) -> set[str]:
        """Host header names (without port) the guard must accept in addition to the loopback ones."""
        names = {a.lower() for a in self.addresses}
        names.add(self.bind.lower())
        host = socket.gethostname().lower()
        names.update({host, f"{host}.local"})
        return {n for n in names if n and n != "0.0.0.0"}


def resolve_lan(bind: str | None, port: int, addrs: list[str] | None = None, tls: bool = False) -> Lan:
    """`--lan [--bind ADDR]`: an explicit address wins, else the Tailscale address, else every interface."""
    addrs = local_ipv4s() if addrs is None else addrs
    ts = [a for a in addrs if is_tailscale(a)]
    if bind and bind != "0.0.0.0":
        shown = [bind]
    elif bind == "0.0.0.0" or not ts:
        bind, shown = "0.0.0.0", sorted(addrs, key=lambda a: (not is_tailscale(a), a))
    else:
        bind, shown = ts[0], [ts[0]]
    return Lan(bind=bind, port=port, addresses=shown, tailscale=any(is_tailscale(a) for a in shown), tls=tls)


def lan_warning(lan: Lan) -> str | None:
    if ipaddress.ip_address(lan.bind).is_loopback:
        return None
    if not lan.tls:
        return ("WARNING: --no-tls serves plain HTTP: anyone on the network can read captions and the token in transit "
                "and try to guess the pairing code. Unsafe except on Tailscale/WireGuard or a LAN you fully trust.")
    return None


# ---- devices -----------------------------------------------------------------
def _hash(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()


class DeviceStore:
    """`devices.json` (0600): the server id and, per paired phone, name, SHA-256 of its token and timestamps."""

    def __init__(self, path: Path, clock: Callable[[], float] = time.time):
        self.path, self.clock = path, clock
        self.server_id = ""
        self.devices: list[dict] = []
        self._saved_seen = 0.0
        self._load()

    def _load(self) -> None:
        try:
            data = json.loads(self.path.read_text())
            self.server_id = data.get("server_id", "")
            self.devices = [d for d in data.get("devices", []) if {"id", "name", "token_hash"} <= d.keys()]
        except (OSError, ValueError):
            pass
        if not self.server_id:
            self.server_id = secrets.token_hex(8)
            self._save()

    def _save(self) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
        tmp = self.path.with_suffix(".tmp")
        fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            json.dump({"server_id": self.server_id, "devices": self.devices}, f)
        os.replace(tmp, self.path)

    def add(self, name: str) -> tuple[str, dict]:
        token = secrets.token_urlsafe(32)                         # 256 bits
        now = int(self.clock())
        dev = {"id": secrets.token_hex(8), "name": name, "token_hash": _hash(token), "created": now, "last_seen": now}
        self.devices.append(dev)
        self._save()
        return token, dev

    def authenticate(self, token: str) -> dict | None:
        want, hit = _hash(token), None
        for d in self.devices:                                    # no early exit: constant work per request
            if hmac.compare_digest(d["token_hash"], want):
                hit = d
        if hit:
            now = self.clock()
            hit["last_seen"] = int(now)
            if now - self._saved_seen >= LAST_SEEN_WRITE_EVERY:   # do not rewrite the file on every request
                self._saved_seen = now
                self._save()
        return hit

    def revoke(self, device_id: str) -> bool:
        keep = [d for d in self.devices if d["id"] != device_id]
        if len(keep) == len(self.devices):
            return False
        self.devices = keep
        self._save()
        return True

    def public(self) -> list[dict]:
        return [{k: d[k] for k in ("id", "name", "created", "last_seen")} for d in self.devices]


# ---- codes -------------------------------------------------------------------
def normalise(code: str) -> str:
    return "".join(c for c in str(code).upper() if c.isalnum())


def show(code: str) -> str:
    return f"{code[:4]}-{code[4:]}"


@dataclass
class PairingCodes:
    """One active code at a time: single use, 120 s, burned after 5 wrong tries."""
    clock: Callable[[], float] = time.time
    code: str = ""
    expires: float = 0.0
    tries: int = 0

    def new(self) -> str:
        self.code = "".join(secrets.choice(CODE_ALPHABET) for _ in range(CODE_LENGTH))
        self.expires, self.tries = self.clock() + CODE_TTL, 0
        return self.code

    @property
    def active(self) -> bool:
        return bool(self.code) and self.clock() < self.expires

    def redeem(self, given: str) -> bool:
        if not self.active:
            self.code = ""
            return False
        ok = hmac.compare_digest(normalise(given).encode(), self.code.encode())
        if ok:
            self.code = ""                                        # single use
            return True
        self.tries += 1
        if self.tries >= CODE_MAX_TRIES:
            self.code = ""                                        # burned: the desktop must make a new one
        return False


@dataclass
class RateLimit:
    limit: int = PAIR_RATE[0]
    window: float = PAIR_RATE[1]
    clock: Callable[[], float] = time.time
    hits: dict[str, list[float]] = field(default_factory=dict)

    def allow(self, peer: str) -> bool:
        now = self.clock()
        recent = [t for t in self.hits.get(peer, []) if now - t < self.window]
        if len(recent) >= self.limit:
            self.hits[peer] = recent
            return False
        recent.append(now)
        self.hits[peer] = recent
        if len(self.hits) > 1000:                                 # forget idle peers
            self.hits = {p: v for p, v in self.hits.items() if v and now - v[-1] < self.window}
        return True


# ---- http --------------------------------------------------------------------
class Pairing:
    """Owns the device store, the active code, and the open sockets per device (so revoking can close them)."""

    def __init__(self, data_dir: Path, lan: Lan | None = None, clock: Callable[[], float] = time.time):
        self.store = DeviceStore(data_dir / "devices.json", clock)
        self.codes = PairingCodes(clock)
        self.rate = RateLimit(clock=clock)
        self.lan = lan
        self.name = socket.gethostname()
        self.sockets: dict[str, set[web.WebSocketResponse]] = {}

    # sockets
    def track(self, device_id: str, ws: web.WebSocketResponse) -> None:
        if device_id:
            self.sockets.setdefault(device_id, set()).add(ws)

    def untrack(self, device_id: str, ws: web.WebSocketResponse) -> None:
        if device_id and device_id in self.sockets:
            self.sockets[device_id].discard(ws)

    # helpers
    def uri(self, code: str) -> str:
        host = f"{self.lan.addresses[0]}:{self.lan.port}" if self.lan and self.lan.addresses else ""
        fp = f"&fp={self.lan.fingerprint}" if self.lan and self.lan.tls and self.lan.fingerprint else ""
        return f"lmt://pair?host={quote(host, safe='')}&code={code}&id={self.server_id}{fp}"

    def _fingerprint(self) -> str:
        return self.lan.fingerprint if self.lan and self.lan.tls else ""

    @property
    def server_id(self) -> str:
        return self.store.server_id

    @staticmethod
    def _loopback_only(request: web.Request) -> None:
        if not request.get(IS_LOOPBACK, False):
            raise web.HTTPForbidden(text="this action is only available on the computer running the app")

    # handlers
    async def pair_new(self, request: web.Request) -> web.Response:
        self._loopback_only(request)
        code = self.codes.new()
        return web.json_response({
            "code": show(code), "expires_in": int(CODE_TTL), "server_id": self.server_id, "name": self.name,
            "urls": self.lan.urls if self.lan else [], "fingerprint": self._fingerprint(), "tls": bool(self.lan and self.lan.tls), "uri": self.uri(code), "lan": self.lan is not None,
            "warning": (lan_warning(self.lan) if self.lan else "Start the app with --lan so phones can reach it."),
        })

    async def pair(self, request: web.Request) -> web.Response:
        peer = (request.remote or "?")
        if not self.rate.allow(peer):
            return web.json_response({"error": "too many attempts, wait a minute"}, status=429,
                                     headers={"Retry-After": str(int(PAIR_RATE[1]))})
        try:
            body = await request.json()
        except ValueError:
            body = None
        if not isinstance(body, dict) or not isinstance(body.get("code"), str) or len(body["code"]) > 32:
            raise web.HTTPBadRequest(text='expected {"code": "...", "device": "..."}')
        device = body.get("device", "Phone")
        device = " ".join(device.split())[:60] if isinstance(device, str) else "Phone"
        if not self.codes.redeem(body["code"]):
            return web.json_response({"error": "invalid or expired code"}, status=403)
        token, _ = self.store.add(device or "Phone")
        return web.json_response({"token": token, "server_id": self.server_id, "name": self.name})

    async def ping(self, request: web.Request) -> web.Response:
        return web.json_response({"ok": True, "server_id": self.server_id, "name": self.name, "protocol": 1,
                                  "fingerprint": self._fingerprint()})

    async def devices(self, request: web.Request) -> web.Response:
        self._loopback_only(request)
        return web.json_response({"devices": self.store.public()})

    async def revoke(self, request: web.Request) -> web.Response:
        self._loopback_only(request)
        device_id = request.match_info["id"]
        if not self.store.revoke(device_id):
            raise web.HTTPNotFound(text="no such device")
        for ws in list(self.sockets.pop(device_id, set())):
            await ws.close(code=4001, message=b"revoked")
        return web.json_response({"ok": True})

    async def qr(self, request: web.Request) -> web.Response:
        """SVG QR of the *active* code's pairing URI. Loopback only; `?code=` must match when given."""
        self._loopback_only(request)
        given = request.query.get("code")
        if not self.codes.active or (given is not None and normalise(given) != self.codes.code):
            raise web.HTTPNotFound(text="no active pairing code")
        import io
        import segno
        buf = io.BytesIO()
        segno.make(self.uri(self.codes.code), error="m").save(buf, kind="svg", scale=6, border=2, dark="#000", light="#fff", xmldecl=False)
        return web.Response(body=buf.getvalue(), content_type="image/svg+xml", headers={"Cache-Control": "no-store"})

    def routes(self) -> list[web.RouteDef]:
        return [web.post("/api/pair/new", self.pair_new), web.post("/api/pair", self.pair),
                web.get("/api/pair/qr.svg", self.qr), web.get("/api/ping", self.ping),
                web.get("/api/devices", self.devices), web.delete("/api/devices/{id}", self.revoke)]
