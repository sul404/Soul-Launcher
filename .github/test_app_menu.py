"""Exercise actual Android dialogs on a disposable AVD. Never accept a removal."""
import re
import subprocess
import struct
import time
import xml.etree.ElementTree as ET

APP = "com.sul404.soul"
PROBE = APP + ".test"


def adb(*args):
    return subprocess.check_output(["adb", "shell", *map(str, args)], text=True, timeout=20)


def tree(ready):
    # A null accessibility root during a window transition can leave the
    # previous XML file on disk even if uiautomator exits successfully.
    deadline = time.monotonic() + 18
    last = None
    while time.monotonic() < deadline:
        adb("rm", "-f", "/sdcard/menu.xml")
        try:
            adb("uiautomator", "dump", "/sdcard/menu.xml")
            xml = adb("cat", "/sdcard/menu.xml")
            nodes = list(ET.fromstring(xml).iter("node"))
        except (subprocess.CalledProcessError, ET.ParseError) as exc:
            last = str(exc)
        else:
            if nodes and ready(nodes):
                return nodes
            last = [(n.get("package"), n.get("text"), n.get("content-desc")) for n in nodes[:38]]
        time.sleep(.25)
    raise AssertionError(("No fresh matching window", last))


def includes(nodes, label):
    return any(n.get("package") == APP and label in (n.get("content-desc"), n.get("text"))
               for n in nodes)


def locate(label, nodes, package=APP):
    for node in nodes:
        if node.get("package") == package and label in (node.get("content-desc"), node.get("text")):
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
            assert x2 > x1 and y2 > y1
            return (x1+x2)//2, (y1+y2)//2
    raise AssertionError((label, [(n.get("package"),n.get("text"),n.get("content-desc")) for n in nodes][:40]))


for action in ("App info", "Uninstall"):
    adb("input", "keyevent", "HOME")
    time.sleep(1)
    x, y = locate("SoulMenuProbe", tree(lambda nodes: includes(nodes, "SoulMenuProbe")))
    adb("input", "swipe", x, y, x, y, 850)
    menu = tree(lambda nodes: includes(nodes, "App info") and includes(nodes, "Uninstall"))
    locate("App info", menu)
    locate("Uninstall", menu)
    # The only tap in this test targets an action inside the launcher itself.
    adb("input", "tap", *locate(action, menu))
    time.sleep(1)
    dialog = tree(lambda nodes: all(n.get("package") != APP for n in nodes)
                  and any("SoulMenuProbe" in n.get("text", "") for n in nodes))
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


def pixels(x, y):
    data = subprocess.check_output(["adb", "exec-out", "screencap"], timeout=12)
    w, h, fmt = struct.unpack_from("<III", data)
    header = len(data) - w*h*4
    assert 12 <= header <= 64 and fmt in (1, 2, 5)
    return b"".join(data[header+4*(w*row+x-40):header+4*(w*row+x+40)] for row in range(y-40, y+40))


def check_component(wanted):
    # Disabling an alias can close its window immediately. Inspect the actual
    # launchable components, independently of any UI in the app or in Soul.
    deadline = time.monotonic() + 12
    while True:
        found = adb("cmd", "package", "query-activities", "--components",
                    "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER",
                    "-p", PROBE)
        components = {line.strip() for line in found.splitlines() if line.strip().startswith(PROBE + "/")}
        if components == {PROBE + "/soul.home." + wanted}:
            print("SOUL_ALIAS_SYSTEM_OK", wanted, flush=True)
            return
        if time.monotonic() > deadline:
            raise AssertionError(("Expected one enabled launcher alias", wanted, found))
        time.sleep(.15)


def check_single_home(wanted, stale):
    # Never press HOME again to make the assertion pass.
    adb("input", "keyevent", "HOME")
    nodes = tree(lambda n: includes(n, wanted) and not includes(n, stale))
    loc = locate(wanted, nodes)
    assert sum(n.get("package") == APP and n.get("content-desc") == wanted for n in nodes) == 1
    return loc


def launch_probe(place, label):
    adb("input", "tap", *place)
    nodes = tree(lambda collection: any(n.get("package") == PROBE and n.get("text") == label for n in collection))
    return locate(label, nodes, PROBE)


check_component("ProbeOriginal")
initial = check_single_home("SoulMenuProbe", "SoulRenamedProbe")
old_pixels = pixels(*initial)
for cold, name, new_name, opened in (
        (False, "SoulMenuProbe", "SoulRenamedProbe", "Opened original"),
        (True, "SoulRenamedProbe", "SoulMenuProbe", "Opened alternate")):
    button = launch_probe(initial, opened)
    if cold:
        adb("am", "force-stop", APP)
    adb("input", "tap", *button)
    check_component("ProbeOriginal" if cold else "ProbeAlternate")
    new = check_single_home(new_name, name)
    assert new == initial, (new, initial)
    deadline = time.monotonic() + 4
    while True:
        current = pixels(*new)
        changed = sum(abs(a-b) > 22 for a, b in zip(old_pixels, current))
        if changed > 100:
            break
        if time.monotonic() >= deadline:
            raise AssertionError(("Same artwork after icon switch", changed))
        time.sleep(.12)
    old_pixels = current
    print("SOUL_ALIAS_OK", "cold" if cold else "warm", name, "->", new_name,
          "unchanged cell", new, "changed color samples", changed, flush=True)
launch_probe(initial, "Opened original")
assert check_single_home("SoulMenuProbe", "SoulRenamedProbe") == initial
print("SOUL_ALIAS_LAUNCH_OK both components reopened with a single tap")
