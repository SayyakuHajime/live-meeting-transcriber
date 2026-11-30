"""Drag the overlay by its header N times with a virtual pointer and compare the saved position with the expected one."""
import json, os, subprocess, sys, time
cfg = os.path.expanduser("~/.config/lmt-overlay/config.json")
PANEL = 33          # KDE top panel: layer-shell margins start below it
HEADER_Y = 18       # inside the 40 px header

def pos():
    c = json.load(open(cfg)); return c["left"], c["top"], c.get("w", 460), c.get("h", 380)

left, top = 120, 120
errs = []
for dx, dy in [(200, 150), (-100, -100), (-100, -30), (150, 200), (-170, -190)]:
    l, t, w, h = pos() if os.path.exists(cfg) else (left, top, 460, 380)
    x0, y0 = l + w // 2, t + PANEL + HEADER_Y
    subprocess.run([sys.executable, os.path.dirname(__file__) + "/uinput_pointer.py", "drag", str(x0), str(y0), str(x0 + dx), str(y0 + dy)], capture_output=True)
    time.sleep(0.6)
    nl, nt, _, _ = pos()
    exp = (max(0, l + dx), max(0, t + dy))
    errs.append(abs(nl - exp[0]) + abs(nt - exp[1]))
    print(f"drag ({dx:+4d},{dy:+4d}): {l:4d},{t:4d} -> {nl:4d},{nt:4d}   expected {exp[0]:4d},{exp[1]:4d}   off by {nl-exp[0]:+d},{nt-exp[1]:+d}")
print("max error (px, summed axes):", max(errs))
