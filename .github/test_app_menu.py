"""Exercise actual Android dialogs on a disposable AVD. Never accept a removal."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

APP = "com.sul404.soul"
PROBE = APP + ".test"


def adb(*args):
    return subprocess.check_output(["adb", "shell", *map(str, args)], text=True, timeout=20)


def tree():
    adb("uiautomator", "dump", "/sdcard/menu.xml")
    return list(ET.fromstring(adb("cat", "/sdcard/menu.xml")).iter("node"))


def locate(label, nodes):
    for node in nodes:
        if node.get("package") == APP and label in (node.get("content-desc"), node.get("text")):
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
            assert x2 > x1 and y2 > y1
            return (x1+x2)//2, (y1+y2)//2
    raise AssertionError((label, [(n.get("package"),n.get("text"),n.get("content-desc")) for n in nodes][:40]))


for action in ("App info", "Uninstall"):
    adb("input", "keyevent", "HOME")
    time.sleep(1)
    x, y = locate("SoulMenuProbe", tree())
    adb("input", "swipe", x, y, x, y, 850)
    menu = tree()
    locate("App info", menu)
    locate("Uninstall", menu)
    # The only tap in this test targets an action inside the launcher itself.
    adb("input", "tap", *locate(action, menu))
    time.sleep(1)
    dialog = tree()
    packages = {n.get("package") for n in dialog}
    labels = [n.get("text", "") for n in dialog]
    assert any("SoulMenuProbe" in s for s in labels), (packages, labels)
    if action == "Uninstall":
        assert any("uninstall" in s.lower() for s in labels) and "com.sul404.soul" not in packages, (packages, labels)
    else:
        assert "com.android.settings" in packages, packages
    adb("input", "keyevent", "BACK")
    assert "package:" in adb("pm", "path", PROBE)
    print("SOUL_MENU_OK", action, "dismissed, test APK remains installed")
