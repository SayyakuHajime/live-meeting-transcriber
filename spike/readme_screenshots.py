"""Take clean README screenshots: the floating window over a neutral dark page (not the user's own windows)."""
import json, os, subprocess, time, urllib.request
from PIL import Image

root = os.path.expanduser("~/projects/live-meeting-transcriber")
img = f"{root}/dist/LiveMeetingTranscriber-0.1.0-x86_64.AppImage"
shots = f"{root}/docs"
os.makedirs(shots, exist_ok=True)
env = dict(os.environ, XDG_RUNTIME_DIR=f"/run/user/{os.getuid()}", WAYLAND_DISPLAY="wayland-1",
           XDG_DATA_HOME=os.path.expanduser("~/.hermes/cache/scratch/shots-data"))

lines = ["fn main() {", "    let config = Config::load()?;", "    let engine = Engine::start(&config).await?;", "    // stream audio, split by speaker",
         "    for chunk in capture.chunks(Duration::from_millis(100)) {", "        let events = engine.feed(chunk).await?;", "        ui.render(events);", "    }", "}"] * 8
html = "<body style='margin:0;background:#1b1e24;color:#6d7686;font:15px/1.7 ui-monospace,monospace;padding:40px;white-space:pre;overflow:hidden'>" + "\n".join(lines) + "</body>"
open("/tmp/lmt-bg.html", "w").write(html)

def status():
    try: return json.load(urllib.request.urlopen("http://127.0.0.1:8700/api/status", timeout=1.5))
    except Exception: return None

def session(name, args, secs):
    # pointer on the primary monitor so the window opens there
    subprocess.run(["python3", f"{root}/spike/uinput_pointer.py", "move", "900", "600"], capture_output=True)
    bg = subprocess.Popen(["google-chrome", "--app=file:///tmp/lmt-bg.html", "--start-fullscreen", "--user-data-dir=/tmp/lmt-bg-profile"], env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    time.sleep(4)
    app = subprocess.Popen([img, *args], env=env, cwd="/tmp", stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    t0 = time.time()
    while (status() or {}).get("engine") != "ready" and time.time() - t0 < 120: time.sleep(1)
    time.sleep(2)
    subprocess.run([img, "toggle"], env=env, capture_output=True)
    time.sleep(secs)
    out = f"/tmp/lmt-{name}-full.png"
    subprocess.run(["spectacle", "-b", "-n", "-f", "-o", out], env=env, capture_output=True)
    pts = Image.open(out).convert("RGB")
    # the window is 520x400 at (120, 153) on the active output; detect which monitor by the dark background colour
    for ox in (0, 1920):
        red = sum(1 for x in range(ox + 134, ox + 194, 3) for y in range(515, 540, 3)       # the red Stop button of a recording window
                  if pts.getpixel((x, y))[0] > 170 and pts.getpixel((x, y))[1] < 90 and pts.getpixel((x, y))[2] < 90)
        if red > 20:
            pts.crop((ox + 96, 130, ox + 96 + 568, 130 + 450)).save(f"{shots}/{name}.png"); print(name, "saved from monitor offset", ox)
            break
    else: print(name, "background not found")
    subprocess.run([img, "toggle"], env=env, capture_output=True)
    import signal
    wins = subprocess.run(["pgrep", "-P", str(app.pid), "-x", "lmt-overlay"], capture_output=True, text=True).stdout.split()
    if wins: os.kill(int(wins[0]), signal.SIGTERM)
    try: app.wait(15)
    except subprocess.TimeoutExpired: app.kill()
    bg.terminate(); time.sleep(2)

if os.path.exists(os.path.expanduser("~/.config/lmt-overlay")): subprocess.run(["rm", "-rf", os.path.expanduser("~/.config/lmt-overlay")])
if os.environ.get("ONLY") != "ja": session("window-english", ["--demo", f"{root}/data/yt_council.wav", "--demo-start", "20", "--demo-seconds", "60"], 24)
if os.environ.get("ONLY") != "en": session("window-japanese", ["--model", "multi", "--lang", "ja-JP", "--demo", f"{root}/data/ja_nhk.wav", "--demo-seconds", "60"], 24)
