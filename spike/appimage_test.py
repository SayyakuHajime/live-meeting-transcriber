"""Launch the AppImage with a minimal environment (no project venv, no uv) and run a short session through it."""
import os, signal, subprocess, time, urllib.request, json
root = os.path.expanduser("~/projects/live-meeting-transcriber")
img = f"{root}/dist/LiveMeetingTranscriber-0.1.0-x86_64.AppImage"
env = {"HOME": os.environ["HOME"], "PATH": "/usr/bin:/bin:/usr/sbin", "XDG_RUNTIME_DIR": f"/run/user/{os.getuid()}",
       "WAYLAND_DISPLAY": "wayland-1", "XDG_DATA_HOME": os.path.expanduser("~/.hermes/cache/scratch/appimage-data")}
app = subprocess.Popen([img, "--demo", f"{root}/data/ja_nhk.wav", "--demo-seconds", "40", "--model", "multi", "--lang", "ja-JP"],
                       env=env, cwd="/tmp", stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
def status():
    try: return json.load(urllib.request.urlopen("http://127.0.0.1:8700/api/status", timeout=1.5))
    except Exception: return None
t0 = time.time()
while (status() or {}).get("engine") != "ready" and time.time() - t0 < 120: time.sleep(1)
print(f"AppImage up, engine ready after {time.time()-t0:.0f}s:", status())
kids = subprocess.run(["pgrep", "-P", str(app.pid)], capture_output=True, text=True).stdout.split()
print("children:", sorted(open(f"/proc/{k}/comm").read().strip() for k in kids))
time.sleep(2)
r = subprocess.run([img, "toggle"], env=env, capture_output=True, text=True); print("toggle via AppImage:", r.stdout.strip())
time.sleep(28)
subprocess.run(["spectacle", "-b", "-n", "-f", "-o", f"{root}/out/appimage-shot.png"], env=dict(env, WAYLAND_DISPLAY="wayland-1"), capture_output=True)
data = f"{env['XDG_DATA_HOME']}/live-meeting-transcriber/sessions"
rows = [json.loads(l) for d in sorted(os.listdir(data))[-1:] for l in open(f"{data}/{d}/transcript.jsonl")]
print(f"session saved under XDG_DATA_HOME: {len(rows)} segments; first: {rows[0]['text']} | {rows[0]['romaji']}")
# close the window the app launched -> everything must exit
win = [k for k in kids if open(f"/proc/{k}/comm").read().strip() == "lmt-overlay"]
t = time.time(); os.kill(int(win[0]), signal.SIGTERM)
try: app.wait(20)
except subprocess.TimeoutExpired: print("AppImage still running 20 s after closing the window")
print(f"closed window -> AppImage exited rc={app.returncode} after {time.time()-t:.1f}s")
