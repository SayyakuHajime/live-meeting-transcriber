"""Virtual absolute pointer via /dev/uinput (1 unit = 1 px over the combined desktop). For testing the overlay's drag/click."""
import fcntl, os, struct, sys, time

W, H = 3840, 1080
UI_SET_EVBIT, UI_SET_KEYBIT, UI_SET_ABSBIT = 0x40045564, 0x40045565, 0x40045567
UI_DEV_SETUP, UI_ABS_SETUP, UI_DEV_CREATE, UI_DEV_DESTROY = 0x405C5503, 0x401C5504, 0x5501, 0x5502
EV_SYN, EV_KEY, EV_ABS = 0, 1, 3
BTN_LEFT, ABS_X, ABS_Y = 0x110, 0, 1

fd = os.open("/dev/uinput", os.O_WRONLY | os.O_NONBLOCK)
for ev in (EV_KEY, EV_ABS, EV_SYN):
    fcntl.ioctl(fd, UI_SET_EVBIT, ev)
fcntl.ioctl(fd, UI_SET_KEYBIT, BTN_LEFT)
for ax, mx in ((ABS_X, W - 1), (ABS_Y, H - 1)):
    fcntl.ioctl(fd, UI_SET_ABSBIT, ax)
    fcntl.ioctl(fd, UI_ABS_SETUP, struct.pack("HHiiiiii", ax, 0, 0, 0, mx, 0, 0, 1)[:28])
fcntl.ioctl(fd, UI_DEV_SETUP, struct.pack("HHHH80sI", 3, 0x1234, 0x5678, 1, b"lmt-test-pointer", 0))
fcntl.ioctl(fd, UI_DEV_CREATE)
time.sleep(1.0)

def emit(t, c, v):
    os.write(fd, struct.pack("llHHi", 0, 0, t, c, v))

def sync(): emit(EV_SYN, 0, 0)
def move(x, y): emit(EV_ABS, ABS_X, int(x)); emit(EV_ABS, ABS_Y, int(y)); sync()
def button(down): emit(EV_KEY, BTN_LEFT, 1 if down else 0); sync()

def drag(x0, y0, x1, y1, steps=25):
    move(x0, y0); time.sleep(0.25); button(True); time.sleep(0.15)
    for i in range(1, steps + 1):
        move(x0 + (x1 - x0) * i / steps, y0 + (y1 - y0) * i / steps); time.sleep(0.02)
    time.sleep(0.15); button(False); time.sleep(0.3)

def click(x, y):
    move(x, y); time.sleep(0.3); button(True); time.sleep(0.08); button(False); time.sleep(0.3)

def dblclick(x, y):
    click(x, y); click(x, y)

try:
    cmd = sys.argv[1]
    a = [float(v) for v in sys.argv[2:]]
    {"drag": drag, "click": click, "move": move, "dblclick": dblclick}[cmd](*a)
finally:
    time.sleep(0.3)
    fcntl.ioctl(fd, UI_DEV_DESTROY)
    os.close(fd)
