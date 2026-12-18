"""Sample the release build on the disposable Android 15 display during HOME delivery."""
import re
import struct
import subprocess
import time
import xml.etree.ElementTree as ET

rects = []
for node in ET.parse("home.xml").iter("node"):
    if (node.get("package") == "com.sul404.soul" and node.get("clickable") == "true"
            and node.get("class") == "android.widget.LinearLayout" and node.get("content-desc")):
        rects.append(tuple(map(int, re.findall(r"\d+", node.get("bounds")))))
assert rects


def sample():
    raw = subprocess.check_output(["adb", "exec-out", "screencap"], timeout=12)
    w, h, fmt = struct.unpack_from("<III", raw)
    header = len(raw) - w*h*4
    assert fmt in (1, 2, 5) and 12 <= header <= 64, (w, h, fmt, header)
    # Use the inner area of known app tiles. Avoid the clock, wallpaper edges and nav bar.
    samples = bytearray()
    for l, t, r, b in rects:
        side = min(r-l, b-t) // 4
        x, y = (l+r)//2, (t+b)//2
        for row in range(y-side, y+side, 7):
            start = header + 4*(row*w+x-side)
            samples.extend(raw[start:start+8*side:28])
            samples.extend(raw[start+1:start+8*side:28])
            samples.extend(raw[start+2:start+8*side:28])
    assert len(samples) > 300
    return samples


baseline = sample()
pid = subprocess.check_output(["adb", "shell", "pidof", "com.sul404.soul"]).strip()
presses = subprocess.Popen(["adb", "shell", "for n in 1 2 3 4 5 6; do input keyevent HOME; sleep 0.28; done"])
differences = []
start = time.monotonic()
while presses.poll() is None or len(differences) < 3:
    pixels = sample()
    differences.append(sum(abs(a-b) > 24 for a, b in zip(baseline, pixels)) / len(baseline))
    assert time.monotonic()-start < 35
assert presses.wait() == 0
assert subprocess.check_output(["adb", "shell", "pidof", "com.sul404.soul"]).strip() == pid
print("SOUL_HOME_SAMPLES", len(differences), "max changed fraction", max(differences), flush=True)
assert max(differences) < 0.08, differences
