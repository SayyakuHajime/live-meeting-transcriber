"""Find the overlay's footer buttons from a real screenshot and click them with a virtual pointer.
Usage: overlay_buttons.py <Copy|Settings|Quit|GlassMinus|GlassPlus|TextMinus|TextPlus|Stop> [...]"""
import os, subprocess, sys, tempfile, time
from PIL import Image

HERE = os.path.dirname(__file__)

def footer_runs():
    shot = os.path.join(tempfile.gettempdir(), "lmt-footer.png")
    subprocess.run(["spectacle", "-b", "-n", "-f", "-o", shot], capture_output=True)
    im = Image.open(shot).convert("RGB")
    # window: find the red Stop/white Start button (left monitor, below the top panel) to get the footer row
    ys = [y for y in range(120, 800) for x in (150, 160, 170) if im.getpixel((x, y))[0] > 180 and im.getpixel((x, y))[1] < 80]
    row = (min(ys) + max(ys)) // 2 if ys else 529
    cols = [x for x in range(120, 700) if any(sum(im.getpixel((x, y))) > 560 for y in range(row - 10, row + 10))]
    runs, s, p = [], None, None
    for x in cols:
        if s is None: s = x
        elif x - p > 9: runs.append((s, p)); s = x
        p = x
    runs.append((s, p))
    return row, [(a + b) // 2 for a, b in runs]

def centers():
    row, c = footer_runs()
    # right to left: Quit, Settings, Copy, Glass+, Glass-, Text+, Text-
    names = ["Quit", "Settings", "Copy", "GlassPlus", "GlassMinus", "TextPlus", "TextMinus"]
    return row, {n: c[-1 - i] for i, n in enumerate(names)}

if __name__ == "__main__":
    row, pos = centers()
    print("footer row y =", row, "| button x:", pos)
    for name in sys.argv[1:]:
        subprocess.run([sys.executable, os.path.join(HERE, "uinput_pointer.py"), "click", str(pos[name]), str(row)], capture_output=True)
        print("clicked", name, "at", pos[name]); time.sleep(1.0)
