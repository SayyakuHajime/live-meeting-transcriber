"""Self-signed certificate for the phone link (roadmap D5).

There is no CA: the phone pins the SHA-256 fingerprint of this exact certificate, which it learns from the
pairing QR code (or by the user comparing it on screen for manual entry). So the certificate only has to be
stable, cover every address the phone may use, and be replaced when that set changes.
"""
from __future__ import annotations

import datetime as dt
import hashlib
import ipaddress
import logging
import os
import socket
import ssl
from dataclasses import dataclass
from pathlib import Path

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID

log = logging.getLogger("lmt.tls")
VALIDITY_DAYS = 825
RENEW_BEFORE_DAYS = 30


@dataclass(frozen=True)
class Cert:
    cert_path: Path
    key_path: Path
    fingerprint: str                 # lowercase hex SHA-256 of the DER certificate (64 chars)
    regenerated: bool = False
    reason: str = ""


def fingerprint_of(cert: x509.Certificate) -> str:
    return hashlib.sha256(cert.public_bytes(serialization.Encoding.DER)).hexdigest()


def group(fp: str) -> str:
    """4-character blocks for reading aloud / comparing on screen."""
    return " ".join(fp[i:i + 4] for i in range(0, len(fp), 4))


def _wanted(ips: list[str], hostname: str) -> tuple[set[str], set[str]]:
    names = {"localhost"} | ({hostname} if hostname else set())
    return {str(ipaddress.ip_address(i)) for i in ips} | {"127.0.0.1"}, names


def _san(cert: x509.Certificate) -> tuple[set[str], set[str]]:
    try:
        ext = cert.extensions.get_extension_for_class(x509.SubjectAlternativeName).value
    except x509.ExtensionNotFound:
        return set(), set()
    return {str(i) for i in ext.get_values_for_type(x509.IPAddress)}, set(ext.get_values_for_type(x509.DNSName))


def _write_private(path: Path, data: bytes) -> None:
    tmp = path.with_suffix(path.suffix + ".tmp")
    fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "wb") as f:
        f.write(data)
    os.replace(tmp, path)


def _generate(cert_path: Path, key_path: Path, ips: set[str], names: set[str], now: dt.datetime) -> None:
    key = ec.generate_private_key(ec.SECP256R1())
    name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Live Meeting Transcriber")])
    san = [x509.DNSName(n) for n in sorted(names)] + [x509.IPAddress(ipaddress.ip_address(i)) for i in sorted(ips)]
    cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(key.public_key())
            .serial_number(x509.random_serial_number())
            .not_valid_before(now - dt.timedelta(minutes=5))
            .not_valid_after(now + dt.timedelta(days=VALIDITY_DAYS))
            .add_extension(x509.SubjectAlternativeName(san), critical=False)
            .add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
            .add_extension(x509.ExtendedKeyUsage([x509.oid.ExtendedKeyUsageOID.SERVER_AUTH]), critical=False)
            .sign(key, hashes.SHA256()))
    _write_private(key_path, key.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8,
                                               serialization.NoEncryption()))
    _write_private(cert_path, cert.public_bytes(serialization.Encoding.PEM))


def ensure_cert(data_dir: Path, ips: list[str], hostname: str | None = None,
                now: dt.datetime | None = None) -> Cert:
    """Return the certificate in `data_dir`, creating or replacing it when missing, unreadable, near expiry,
    or when `ips`/hostname are not all in its SAN. A replacement changes the fingerprint: phones must re-pair."""
    now = now or dt.datetime.now(dt.timezone.utc)
    hostname = socket.gethostname() if hostname is None else hostname
    data_dir.mkdir(parents=True, exist_ok=True, mode=0o700)
    os.chmod(data_dir, 0o700)
    cert_path, key_path = data_dir / "cert.pem", data_dir / "key.pem"
    want_ips, want_names = _wanted(ips, hostname)
    reason = ""
    try:
        cert = x509.load_pem_x509_certificate(cert_path.read_bytes())
        serialization.load_pem_private_key(key_path.read_bytes(), None)
        have_ips, have_names = _san(cert)
        if cert.not_valid_after_utc - now < dt.timedelta(days=RENEW_BEFORE_DAYS):
            reason = "certificate expired or about to expire"
        elif not want_ips <= have_ips or not want_names <= have_names:
            reason = "this computer has an address or name the certificate does not cover"
    except (OSError, ValueError):
        reason = "no usable certificate yet"
    if not reason:
        os.chmod(key_path, 0o600)
        return Cert(cert_path, key_path, fingerprint_of(cert))
    first = reason == "no usable certificate yet"
    _generate(cert_path, key_path, want_ips, want_names, now)
    fp = fingerprint_of(x509.load_pem_x509_certificate(cert_path.read_bytes()))
    (log.info if first else log.warning)("generated a new TLS certificate (%s); fingerprint %s%s", reason, group(fp),
                                         "" if first else ". Paired phones must pair again.")
    return Cert(cert_path, key_path, fp, regenerated=True, reason=reason)


def server_context(cert: Cert) -> ssl.SSLContext:
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.minimum_version = ssl.TLSVersion.TLSv1_2
    ctx.load_cert_chain(cert.cert_path, cert.key_path)
    return ctx


async def serve(app, port: int, lan, ctx: ssl.SSLContext | None, stop=None) -> None:
    """Plain HTTP on 127.0.0.1:port and HTTPS on each phone-facing address, same port, until SIGINT/SIGTERM
    (or until `stop`, an asyncio.Event, is set). aiohttp's run_app takes one SSL context for every listener,
    which would break the overlay and curl on loopback, hence the explicit sites."""
    import asyncio
    import signal
    from aiohttp import web
    runner = web.AppRunner(app, handle_signals=False)
    await runner.setup()
    try:
        await web.TCPSite(runner, "127.0.0.1", port).start()
        for addr in lan.listen_addresses:
            if addr != "127.0.0.1":
                await web.TCPSite(runner, addr, port, ssl_context=ctx).start()
        stop = stop or asyncio.Event()
        loop = asyncio.get_running_loop()
        for sig in (signal.SIGINT, signal.SIGTERM):
            try:
                loop.add_signal_handler(sig, stop.set)
            except (NotImplementedError, RuntimeError):
                pass
        await stop.wait()
    finally:
        await runner.cleanup()
