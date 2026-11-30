"""Close the overlay window that `lmt --overlay` launched; the whole app must exit and stop the engine."""
import os, signal, subprocess, time, urllib.request
root = os.path.expanduser("~/projects/live-meeting-transcriber")
env = dict(os.environ, XDG_RUNTIME_DIR=f"/run/user/{os.getuid()}", WAYLAND_DISPLAY="wayland-1")
app = subprocess.Popen([root + "/.venv/bin/python", "-u", "-m", "lmt", "--overlay", "--port", "8702", "--engine-port", "8098", "--demo", root + "/data/yt_council.wav"], cwd=root, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True)
for _ in range(90):
    try: urllib.request.urlopen("http://127.0.0.1:8702/api/status", timeout=1); break
    except Exception: time.sleep(1)
time.sleep(6)
kids = subprocess.run(["pgrep", "-P", str(app.pid)], capture_output=True, text=True).stdout.split()
names = {k: open(f"/proc/{k}/comm").read().strip() for k in kids}
print("app children:", names)
win = [k for k, n in names.items() if n == "lmt-overlay"][0]
listening = lambda: subprocess.run("ss -ltn | grep -cE ':8702|:8098'", shell=True, capture_output=True, text=True).stdout.strip()
print("listening ports (8702 app + 8098 engine):", listening())
t = time.time(); os.kill(int(win), signal.SIGTERM)          # what closing the window does
try: app.wait(20)
except subprocess.TimeoutExpired: print("app still running after 20 s")
print(f"app exit rc={app.returncode} after {time.time()-t:.1f}s")
time.sleep(2); print("listening ports after exit:", listening(), "(expect 0)")
