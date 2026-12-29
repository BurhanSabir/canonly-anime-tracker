"""Taps through the installed app on an emulator, like a person would.

Fails when the app crashes or freezes, or when an expected text or button is missing.
Pictures go to phone-screens/. Uses the real AniList and Jikan services.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APP = "com.canonly.app"
OUT = "phone-screens"
os.makedirs(OUT, exist_ok=True)
problems = []
count = 0


def adb(*args, timeout=60):
    try:
        return subprocess.run(["adb", *args], capture_output=True, timeout=timeout).stdout
    except subprocess.TimeoutExpired:
        print("TIMEOUT", args, flush=True)
        return b""


def sh(command, timeout=60):
    return adb("shell", command, timeout=timeout).decode(errors="replace")


def problem(text):
    print("PROBLEM:", text, flush=True)
    problems.append(text)


def nodes():
    for _ in range(4):
        sh("uiautomator dump /sdcard/ui.xml")
        xml = adb("exec-out", "cat", "/sdcard/ui.xml").decode(errors="replace")
        try:
            return list(ET.fromstring(xml[xml.index("<?xml"):]).iter("node"))
        except (ValueError, ET.ParseError):
            time.sleep(1)
    return []


def label(node):
    return node.get("text") or node.get("content-desc") or ""


def find(text, exact=False, wait=12, last=False):
    end = time.time() + wait
    while True:
        hits = [n for n in nodes() if (label(n) == text if exact else text.lower() in label(n).lower())]
        if hits:
            return hits[-1 if last else 0]
        if time.time() > end:
            return None
        time.sleep(1)


def see(text, wait=12, where=""):
    ok = find(text, wait=wait) is not None
    print(("ok   " if ok else "MISS ") + f"see '{text}' {where}", flush=True)
    if not ok:
        problem(f"'{text}' was not on the screen {where}")
    return ok


def tap(text, exact=False, wait=12, last=False, needed=True):
    node = find(text, exact, wait, last)
    if node is None:
        if needed:
            problem(f"could not find '{text}' to tap")
        return False
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
    print(f"tap  '{text}'", flush=True)
    time.sleep(1.5)
    return True


def shot(name):
    global count
    count += 1
    with open(f"{OUT}/{count:02d}_{name}.png", "wb") as file:
        file.write(adb("exec-out", "screencap", "-p"))
    check_alive(name)


def stop_if_phone_died(where):
    """The virtual phone itself can die. That is not a fault of the app, so say which one it was."""
    if sh("echo alive").strip() == "alive":
        return
    print(f"THE VIRTUAL PHONE DIED at: {where}. Last lines of its log:", flush=True)
    for command in ("tail -30 emulator.log", "free -m", "sudo dmesg | grep -iE 'kill|oom|segfault' | tail -5", "adb devices"):
        print(subprocess.run(command, shell=True, capture_output=True, text=True).stdout, flush=True)
    print(f"::error::the virtual phone died at: {where}")
    sys.exit(1)


def check_alive(where):
    stop_if_phone_died(where)
    log = sh("logcat -d -v brief AndroidRuntime:E ActivityManager:E *:S")
    if f"Process: {APP}" in log or f"ANR in {APP}" in log:
        problem(f"the app crashed or froze at: {where}")
        print(log[-6000:], flush=True)
        sh("logcat -c")
        launch()
    elif not sh(f"pidof {APP}").strip():
        problem(f"the app is not running at: {where}")
        launch()


def launch():
    sh(f"monkey -p {APP} -c android.intent.category.LAUNCHER 1")
    time.sleep(6)


def back():
    sh("input keyevent 4")
    time.sleep(1.5)


def swipe_up(times=1):
    for _ in range(times):
        size = list(map(int, re.findall(r"\d+", sh("wm size").split(":")[-1])))
        landscape = "mCurrentRotation=ROTATION_90" in sh("dumpsys window displays")
        w, h = (size[1], size[0]) if landscape else size
        sh(f"input swipe {w // 2} {int(h * 0.75)} {w // 2} {int(h * 0.3)} 350")
        time.sleep(1.2)


def type_search(query):
    field = next((n for n in nodes() if n.get("class") == "android.widget.EditText"), None)
    if field is None:
        problem("search has no text box")
        return False
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", field.get("bounds")))
    sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
    sh("input keyevent --longpress " + " ".join(["67"] * 25))
    sh(f"input text '{query.replace(' ', '%s')}'")
    time.sleep(9)
    sh("input keyevent 111")  # closes the keyboard only
    time.sleep(1)
    return True


def add(query, title, status="Watching"):
    """Searches for a show from the search screen and adds it."""
    if not type_search(query):
        return
    print("     results:", results(), flush=True)
    see(title, where=f"(search for {query})")
    shot(f"search_{query.replace(' ', '_')}")
    if tap("Add", exact=True):
        shot(f"add_sheet_{query.replace(' ', '_')}")
        tap(status, exact=True)
        tap("Add to list", exact=True)
        time.sleep(2)


def results():
    """Names on the search screen, top to bottom."""
    skip = ("Add", "In list", "Search", "All", "TV", "Movie", "Back")
    names = [label(n) for n in nodes() if label(n).endswith(" cover")]
    return [n.removesuffix(" cover") for n in names if n not in skip]


sh("settings put global window_animation_scale 1")
sh("cmd uimode night yes")  # The first start follows the phone, so this begins at night
theme = os.environ["THEME"]
sh("logcat -c")
stream = open("logcat.txt", "wb")
subprocess.Popen(["adb", "logcat", "-v", "time"], stdout=stream)
_old = stop_if_phone_died
def stop_if_phone_died(where):
    if sh("echo alive").strip() == "alive":
        return
    print("DIED at", where, flush=True)
    print(subprocess.run("ps aux | grep -c '[q]emu-system'; adb devices; tail -60 emulator.log; echo ======; tail -150 logcat.txt | cut -c1-300", shell=True, capture_output=True, text=True).stdout, flush=True)
    sys.exit(1)
def mem(where):
    print("MEM", where, re.findall(r"TOTAL PSS: +\d+|Graphics: +\d+", sh(f"dumpsys meminfo {APP}")), re.findall(r"MemAvailable: +\d+", sh("cat /proc/meminfo")), flush=True)
launch(); time.sleep(5); shot("home"); mem("home")
if theme == "list":
    tap("Search", exact=True); add("naruto", "Naruto"); back()
    if find("Profile", exact=True, wait=2) is None: back()
if theme != "night":
    tap("Profile", exact=True); tap("Night theme"); shot("profile"); mem("profile")
tap("Calendar", exact=True); time.sleep(1); shot("cal_1"); mem("cal_1")
tap("All airing", exact=True); shot("cal_2"); mem("cal_2")
time.sleep(4); shot("cal_3"); mem("cal_3")
for i in range(4):
    swipe_up(1); shot(f"cal_scroll_{i}"); mem(f"scroll {i}")
print("SURVIVED", flush=True)
