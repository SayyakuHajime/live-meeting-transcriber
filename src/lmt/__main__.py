"""CLI: `uv run lmt` starts the engine + the web UI."""
from __future__ import annotations

import argparse
import asyncio
import signal
import subprocess
import webbrowser

from aiohttp import web

from .engine import Engine
from .pairing import lan_warning, resolve_lan
from .pipeline import Demo
from .server import build_app, default_data_dir

OVERLAY = web.AppKey("overlay", subprocess.Popen)
OVERLAY_WATCH = web.AppKey("overlay_watch", asyncio.Task)


def _control(action: str, port: int) -> int:
    """`lmt toggle|start|stop|status`: talk to a running instance (bind these to a KDE shortcut)."""
    import json
    import urllib.error
    import urllib.request
    req = urllib.request.Request(f"http://127.0.0.1:{port}/api/{action}", method="POST", data=b"")
    try:
        with urllib.request.urlopen(req, timeout=15) as r:
            body = json.load(r)
    except urllib.error.HTTPError as e:
        body = json.loads(e.read() or b"{}")
    except OSError:
        print("Live Meeting Transcriber is not running. Start the app first.")
        return 2
    print("recording" if body.get("recording") else "stopped", f"(engine: {body.get('engine')})" + (f" - {body['error']}" if body.get("error") else ""))
    return 0 if not body.get("error") else 1


def _pair(port: int) -> int:
    """`lmt pair [--port N]`: ask the running app for a pairing code and show it (with a QR) in the terminal."""
    import json
    import urllib.error
    import urllib.request
    req = urllib.request.Request(f"http://127.0.0.1:{port}/api/pair/new", method="POST", data=b"")
    try:
        with urllib.request.urlopen(req, timeout=10) as r:
            body = json.load(r)
    except (urllib.error.URLError, OSError):
        print("Live Meeting Transcriber is not running. Start it with `lmt --lan` first.")
        return 2
    print(f"Pairing code: {body['code']}   (valid {body['expires_in']} s, one use)")
    print(f"Computer:     {body['name']}")
    for url in body["urls"] or ["(none: restart the app with --lan)"]:
        print(f"Address:      {url}")
    if body.get("fingerprint"):
        from .tls import group
        print(f"Fingerprint:  {group(body['fingerprint'])}   (SHA-256; the phone must show the same when you type the code by hand)")
    if body.get("warning"):
        print(body["warning"])
    if body["urls"]:
        try:
            import segno
            segno.make(body["uri"], error="m").terminal(compact=True)
        except ImportError:
            pass
    return 0 if body["urls"] else 1


def _already_running(port: int) -> bool:
    import urllib.request
    try:
        with urllib.request.urlopen(f"http://127.0.0.1:{port}/api/status", timeout=1.5) as r:
            return r.status == 200
    except OSError:
        return False


def _overlay_exe():
    import os
    import shutil
    from pathlib import Path as P
    if os.environ.get("LMT_OVERLAY") and P(os.environ["LMT_OVERLAY"]).exists():
        return os.environ["LMT_OVERLAY"]
    here = P(__file__).resolve()
    for cand in (here.parents[2] / "overlay/target/release/lmt-overlay", here.parents[2] / "bin/lmt-overlay"):
        if cand.exists():
            return str(cand)
    return shutil.which("lmt-overlay")


def main() -> None:
    import faulthandler
    import sys
    faulthandler.register(signal.SIGUSR1, all_threads=True)   # `kill -USR1 <pid>` dumps stacks to stderr when it hangs
    if len(sys.argv) > 1 and sys.argv[1] in ("toggle", "start", "stop", "status"):
        port = int(sys.argv[3]) if len(sys.argv) > 3 and sys.argv[2] == "--port" else 8700
        raise SystemExit(_control(sys.argv[1], port))
    if len(sys.argv) > 1 and sys.argv[1] == "pair":
        port = int(sys.argv[3]) if len(sys.argv) > 3 and sys.argv[2] == "--port" else 8700
        raise SystemExit(_pair(port))
    p = argparse.ArgumentParser(prog="lmt", description="Live meeting transcriber (local)")
    p.add_argument("--port", type=int, default=8700, help="UI port (default 8700)")
    p.add_argument("--engine-port", type=int, default=8089)
    p.add_argument("--engine-url", help="use an already running nemo-speech server instead of spawning one")
    p.add_argument("--model", choices=["en", "multi"], default="en",
                   help="en = Nemotron EN (best English), multi = Nemotron 3.5 (adds Japanese + more)")
    p.add_argument("--lang", default=None, help="en-US, ja-JP, auto or mix = Indonesian + Japanese + English via Whisper (default: en-US)")
    p.add_argument("--demo", metavar="FILE", help="feed this audio/video file as the 'others' channel instead of capturing")
    p.add_argument("--demo-speed", type=float, default=1.0)
    p.add_argument("--demo-start", type=float, default=0.0)
    p.add_argument("--demo-seconds", type=float)
    p.add_argument("--open", action="store_true", help="open the UI in your browser")
    p.add_argument("--overlay", action="store_true", help="also launch the native floating window (overlay/target/release/lmt-overlay)")
    p.add_argument("--window", action="store_true", help="open as a small standalone app window (Chromium --app)")
    p.add_argument("--lan", action="store_true",
                   help="let paired phones connect over HTTPS with a pinned self-signed certificate: binds the Tailscale address if there is one, else every interface (see docs/protocol.md)")
    p.add_argument("--no-tls", action="store_true",
                   help="with --lan: serve plain HTTP to phones. UNSAFE: captions and tokens are readable on the network")
    p.add_argument("--bind", metavar="ADDR", help="with --lan: bind this address instead of choosing one")
    p.add_argument("--dev-emulator", action="store_true",
                   help="development only: also accept Host 10.0.2.2 so the Android emulator's debug 'this computer' shortcut works")
    p.add_argument("--data-dir", help="where sessions are saved")
    a = p.parse_args()

    if a.lang == "mix":
        a.model = "multi"            # the Settings page lists the mixed option under the multilingual model
    demo = Demo(a.demo, a.demo_speed, a.demo_start, a.demo_seconds) if a.demo else None
    engine = Engine(a.engine_port, a.model, a.engine_url)
    from pathlib import Path
    if a.bind and not a.lan:
        p.error("--bind needs --lan")
    if a.no_tls and not a.lan:
        p.error("--no-tls needs --lan")
    data_dir = Path(a.data_dir) if a.data_dir else default_data_dir()
    lan = resolve_lan(a.bind, a.port, tls=not a.no_tls) if a.lan else None
    cert = ctx = None
    if lan and lan.tls:
        import logging
        from . import tls
        logging.basicConfig(level=logging.INFO, format="%(message)s")
        cert = tls.ensure_cert(data_dir, lan.addresses)
        lan.fingerprint = cert.fingerprint
        ctx = tls.server_context(cert)
    app = build_app(engine, data_dir, demo, a.lang or ("en-US"), lan, a.dev_emulator)
    if a.overlay:
        exe = _overlay_exe()
        if not exe:
            print("overlay not built: cd overlay && cargo build --release")
        elif _already_running(a.port):
            # a second click on the icon: reuse the running backend, just open another window
            print(f"lmt already running on :{a.port}; opening the window only")
            raise SystemExit(subprocess.call([exe, "--url", f"ws://127.0.0.1:{a.port}/ws"]))
        else:
            async def _overlay(_app: web.Application) -> None:
                proc = subprocess.Popen([exe, "--url", f"ws://127.0.0.1:{a.port}/ws"])
                _app[OVERLAY] = proc

                async def watch() -> None:        # closing the window quits the whole app
                    while proc.poll() is None:
                        await asyncio.sleep(0.5)
                    # same path as Ctrl-C, so aiohttp runs its cleanup (which stops the engine)
                    signal.raise_signal(signal.SIGINT)
                _app[OVERLAY_WATCH] = asyncio.create_task(watch())

            async def _overlay_stop(_app: web.Application) -> None:
                proc = _app.get(OVERLAY)
                if proc and proc.poll() is None:
                    proc.terminate()
            app.on_startup.append(_overlay)
            app.on_cleanup.append(_overlay_stop)
    if a.window:
        async def _window(_app: web.Application) -> None:
            import shutil
            browser = next((b for b in ("google-chrome", "chromium", "brave") if shutil.which(b)), None)
            url = f"http://127.0.0.1:{a.port}"
            if browser:
                subprocess.Popen([browser, f"--app={url}", "--window-size=440,720"], stderr=subprocess.DEVNULL)
            else:
                webbrowser.open(url)
        app.on_startup.append(_window)
    if a.open:
        async def _open(_app: web.Application) -> None:
            webbrowser.open(f"http://127.0.0.1:{a.port}")
        app.on_startup.append(_open)
    print(f"UI: http://127.0.0.1:{a.port}  (engine loading in the background)")
    if lan:
        for url in lan.urls:
            print(f"Phones: {url}   (pair with `lmt pair` or Settings > Pair phone)")
        if not lan.tailscale:
            print("Note: no Tailscale address found (is tailscaled running?); serving on the local network addresses instead.")
        if lan.tls:
            from .tls import group
            print(f"Certificate fingerprint (SHA-256): {group(lan.fingerprint)}")
        if lan_warning(lan):
            print(lan_warning(lan))
    if lan and lan.tls:
        from .tls import serve
        try:
            asyncio.run(serve(app, a.port, lan, ctx))
        except OSError as e:
            raise SystemExit(f"cannot listen on {', '.join(lan.listen_addresses)}:{a.port}: {e}. "
                             "If Tailscale is down, start it or pass --bind ADDR.")
        return
    hosts = ["127.0.0.1"] + ([lan.bind] if lan and lan.bind not in ("127.0.0.1", "0.0.0.0") else [])
    web.run_app(app, host="0.0.0.0" if lan and lan.bind == "0.0.0.0" else hosts, port=a.port, print=None)


if __name__ == "__main__":
    main()
