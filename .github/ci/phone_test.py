"""Taps through the installed app on an emulator, like a person would.

Fails when the app crashes or freezes, or when an expected text or button is missing.
Pictures go to phone-screens/. Uses the real AniList and episode services.
"""
import os
import re
import subprocess
import sys
import time
import urllib.request
import json
import xml.etree.ElementTree as ET

APP = "com.canonly.app"
OUT = "phone-screens"
os.makedirs(OUT, exist_ok=True)
problems = []
count = 0


def adb(*args, timeout=60):
    done = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    return done.stdout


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


def scroll_to(text, swipes=6):
    """Scrolls down until the text is on the screen. How far depends on the show and the list."""
    for _ in range(swipes):
        if find(text, wait=1) is not None:
            return True
        swipe_up()
    return find(text, wait=2) is not None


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


def public_anilist_user():
    """Someone with a small public list, to try the import with. Only the name is used."""
    query = "query($p:Int){Page(page:$p,perPage:50){users(sort:ID){name statistics{anime{count}}}}}"
    for page in (3, 4, 5, 6):
        try:
            request = urllib.request.Request(
                "https://graphql.anilist.co", method="POST",
                data=json.dumps({"query": query, "variables": {"p": page}}).encode(),
                headers={"Content-Type": "application/json", "User-Agent": "canonly-phone-test"})
            users = json.load(urllib.request.urlopen(request, timeout=20))["data"]["Page"]["users"]
        except Exception as error:
            print("     no AniList user:", error, flush=True)
            continue
        for user in users:
            if user["name"].isalnum() and 5 <= user["statistics"]["anime"]["count"] <= 60:
                return user["name"]
    return None


sh("settings put global window_animation_scale 1")
sh("cmd uimode night yes")  # The first start follows the phone, so this begins at night
sh("logcat -c")
launch()
tap("Allow", exact=True, wait=3, needed=False)
see("Add to my list", wait=25, where="(first start, front page)")
time.sleep(3)
shot("home_empty")
sh("input swipe 900 900 150 900 250")
time.sleep(2)
shot("home_empty_second_cover")
swipe_up()
time.sleep(2)
shot("home_empty_scrolled")
see("Airing soon", where="(front page)")
swipe_up()
shot("home_empty_bottom")
for _ in range(4):
    sh("input swipe 540 700 540 1900 200")
for tab in ("My list", "Calendar", "AnimeBot"):
    tap(tab, exact=True)
    time.sleep(4)
    shot(f"empty_{tab.replace(' ', '_').lower()}")
tap("Home", exact=True)

# Search and add three shows
tap("Search", exact=True)
shot("search_empty")
add("naruto", "Naruto")
# The first show to watch: the app offers alerts, and the phone asks for the permission
if see("Turn on alerts", wait=10, where="(first show added)"):
    shot("alert_offer")
    tap("Turn on alerts", exact=True)
    tap("Allow", exact=True, wait=8)
    time.sleep(1)
add("one piece", "One Piece")
add("attack on titan", "Attack on Titan")

# Search quality: a half word, the exact show first, and blocked titles never shown
type_search("narut")
see("Naruto", where="(search for narut)")
for query, wanted in (("aot", "attack on titan"), ("demon sl", "demon slayer"), ("one pun", "one-punch man"), ("fulmetal", "fullmetal"),
                      ("onepiece", "one piece"), ("bleech", "bleach"), ("tokyo gul", "tokyo ghoul")):
    type_search(query)
    names = results()
    print(f"     {query}: {names}", flush=True)
    if not names or wanted.replace("-", " ") not in names[0].lower().replace("-", " "):
        problem(f"search for '{query}' does not start with '{wanted}', but with {names[:1]}")
for query, first in (("attack on titan", "Attack on Titan"), ("bleach", "Bleach"), ("death note", "DEATH NOTE")):
    type_search(query)
    names = results()
    print(f"     {query}: {names}", flush=True)
    if not names or names[0].lower() != first.lower():
        problem(f"search for '{query}' does not start with the show itself, but with {names[:1]}")
for query, blocked in (("high school dxd", "dxd"), ("to love ru", "love ru"), ("prison school", "prison school")):
    type_search(query)
    names = results()
    print(f"     {query}: {names}", flush=True)
    shot(f"blocked_{query.replace(' ', '_')}")
    if any(blocked in name.lower() for name in names):
        problem(f"a blocked title is shown for '{query}'")

# Paging: more results load while scrolling, and they are still there after opening a show
type_search("gundam")
see("More than 25 results", where="(gundam, first page)")
seen = list(results())
for _ in range(45):
    swipe_up()
    seen += [name for name in results() if name not in seen]
    if len(seen) > 40:
        break
print(f"     gundam: {len(seen)} different results after scrolling", flush=True)
if len(seen) <= 40:
    problem(f"search does not load more while scrolling: only {len(seen)} results for gundam")
shot("search_more_pages")
visible = results()
if visible and tap(visible[0] + " cover", exact=True):
    time.sleep(8)
    shot("opened_from_page_two")
    back()
    time.sleep(2)
    if visible[0] not in results():
        problem(f"the result list moved after opening a show: {results()} instead of {visible}")
    shot("search_after_back")
back()
if find("Mark watched", wait=6) is None:
    back()

# Home with shows
see("Next episode", where="(Home)")
see("Mark watched", where="(Home)")
time.sleep(4)
shot("home_night")
swipe_up()
shot("home_scrolled")
swipe_up(2)
shot("home_bottom")
for _ in range(4):
    sh("input swipe 540 700 540 1900 200")
time.sleep(1)
tap("Mark watched")
see("UNDO", wait=4, where="(after Mark watched)")
shot("home_marked")
time.sleep(5)
tap("Mark watched")
if tap("UNDO", wait=3):
    see("Episode 2", where="(after UNDO)")

# Show page of Naruto, with the real filler guide
tap("Profile", exact=True)
tap("My list", exact=True)
shot("my_list_night")
tap("Naruto")
see("Watch order", where="(show page)")
shot("detail_night")
see("Story guide", wait=60, where="(show page, filler guide)")
time.sleep(8)
shot("detail_guide")
swipe_up()
shot("detail_scrolled")
if tap("All episodes"):
    shot("detail_all_episodes")
    tap("Story only")
tap("What is filler", needed=False)
shot("filler_dialog")
back() if find("Got it", wait=2) is None else tap("Got it")
if find("Story only", wait=3) is None:
    problem("left the show page after closing the filler text")
swipe_up()
shot("detail_list")
for _ in range(5):
    sh("input swipe 540 700 540 1900 200")
time.sleep(1)
if tap("Mark episode"):
    see("UNDO", wait=4, where="(after Mark episode)")
    shot("detail_marked")
tap("Watching", exact=True)
shot("status_sheet")
back()

# Episode names and filler marks of shows that have no hand-made guide in the app. This is what
# broke when the old episode service closed, and no picture of Naruto could show it.
def open_show(query, title):
    for _ in range(5):
        if find("Home", exact=True, wait=1) is not None:
            break
        back()
    tap("Home", exact=True)
    tap("Search", exact=True)
    if type_search(query):
        tap(title + " cover", exact=True)


for query, title in (("bleach", "Bleach"), ("mashle", "MASHLE: MAGIC AND MUSCLES")):
    open_show(query, title)
    time.sleep(3)
    shot(f"episodes_{query}_first")
    swipe_up()
    if see("Story guide", wait=20, where=f"({title})"):
        print(f"     {title}: guide on screen", flush=True)
    swipe_up()
    shot(f"episodes_{query}_list")
    listed = [label(n) for n in nodes() if label(n)]
    print("     rows:", listed[:30], flush=True)
    named = [t for t in listed if len(t) > 12 and not t.lower().startswith(("episode ", "mark episode", "story,", "skip "))]
    if len(named) < 3:
        problem(f"{title} shows no episode names")

# Shows with odd data: names of a later season, holes in the episode list, and not out yet
open_show("tokyo ghoul", "Tokyo Ghoul √A")
time.sleep(3)
swipe_up(2)
see("New Surge", wait=15, where="(own episode name of Tokyo Ghoul √A)")
if find("Tragedy", wait=1) is not None:
    problem("Tokyo Ghoul √A shows an episode name of the first season")
shot("names_of_a_later_season")
open_show("soul land 2", "Soul Land 2: The Peerless Tang Clan")
time.sleep(4)
swipe_up(2)
see("Episode 3", wait=15, where="(Soul Land 2, an episode that the service does not list)")
shot("holes_in_the_list")
open_show("bocchi the rock", "Bocchi the Rock! 2nd Season")
see("Not out yet", wait=15, where="(Bocchi the Rock 2)")
shot("not_out_yet")

# The hand-made watch orders, with real AniList data. "first" is the show that must be at the top.
for query, title, first, note in (
    ("fate zero", "Fate/Zero", "Fate/stay night: Unlimited Blade Works", "Best order"),
    ("dragon ball z", "Dragon Ball Z", "Dragon Ball", "Best order"),
    ("bakemonogatari", "Bakemonogatari", "Bakemonogatari", "Start here"),
    ("one piece", "ONE PIECE", "ONE PIECE", "Hand-checked guide"),
    ("psycho-pass", "PSYCHO-PASS", "PSYCHO-PASS", "Best order"),
    ("fullmetal alchemist brotherhood", "Fullmetal Alchemist: Brotherhood", "Fullmetal Alchemist: Brotherhood", "New here?"),
):
    name = query.replace(" ", "_")
    open_show(query, title)
    time.sleep(3)
    if not tap("Watch order"):
        shot(f"guide_{name}_missing")
        continue
    see("Hand-checked guide", wait=40, where=f"(watch order of {title})")
    see(note, wait=3, where=f"(watch order of {title})")
    listed = [label(n) for n in nodes() if label(n)]
    print(f"     {title}:", listed[:40], flush=True)
    if not any(first in text for text in listed):
        problem(f"{first} is not on the first page of the watch order of {title}")
    shot(f"guide_{name}")
    tap("+ Side stories", needed=False)
    swipe_up(2)
    shot(f"guide_{name}_side")
    if query == "bakemonogatari":
        swipe_up(3)
        see("Canonly blocks ecchi", wait=3, where="(Bakemonogatari, end of the list)")
        shot(f"guide_{name}_end")
    back()
for _ in range(4):
    if find("Home", exact=True, wait=1) is not None:
        break
    back()
tap("My list", exact=True)
tap("Naruto")
time.sleep(4)

# Watch order and AnimeBot from the show page
time.sleep(4)
tap("Watch order")
see("finished", wait=40, where="(Watch order)")
shot("watch_order_night")
tap("+ Side stories", needed=False)
shot("watch_order_side")
tap("Back", exact=True)
see("Ask AnimeBot", where="(back from Watch order)")
tap("Ask AnimeBot")
shot("animebot_from_show")
back()
if find("Ask AnimeBot", wait=3) is not None:
    back()

# The big jump over filler: Naruto from 142 to 220
tap("My list", exact=True)
swipe_up()
tap("Naruto", exact=True)
see("Story guide", wait=20, where="(Naruto from My list)")
if tap("Watching", exact=True):
    field = None
    for _ in range(8):  # The sheet needs a moment to open
        field = next((n for n in nodes() if n.get("class") == "android.widget.EditText"), None)
        if field is not None:
            break
        time.sleep(1)
    if field is None:
        problem("no box to type the progress in")
    else:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", field.get("bounds")))
        sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
        sh("input keyevent --longpress 67 67 67 67")
        sh("input text 141")
        time.sleep(1)
        shot("progress_typed")
    if not tap("Save", exact=True, wait=3, needed=False):
        sh("input keyevent 111")  # the keyboard covers it
        time.sleep(1)
        tap("Save", exact=True)
    time.sleep(2)
back()
tap("Home", exact=True)
time.sleep(2)
for _ in range(4):
    if find("Episode 142", wait=1) is not None:
        break
    sh("input swipe 900 900 150 900 250")
    time.sleep(1.5)
shot("deck_at_142")
sh("input swipe 150 900 900 900 250")
time.sleep(2)
shot("deck_other_show")
sh("input swipe 900 900 150 900 250")
time.sleep(1.5)
see("Episode 142", where="(big number)")
node = find("Mark watched")
if node is not None:
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    # A film of the number rolling from 142 to 220
    film = subprocess.Popen(["adb", "shell", "screenrecord --time-limit 6 --size 540x1200 /sdcard/roll.mp4"])
    time.sleep(2)
    sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
    film.wait(timeout=30)
    adb("pull", "/sdcard/roll.mp4", f"{OUT}/roll.mp4")
    see("Episode 220", where="(after the jump)")
    shot("jump_landed")

# A tab opens its own first screen, even when a show page was left open in it
tap("My list", exact=True)
sh("input swipe 540 1000 540 1900 200")
time.sleep(1)
see("Last updated", where="(My list after AnimeBot)")

# Tabs
for tab in ("Calendar", "AnimeBot", "Profile"):
    tap(tab, exact=True)
    time.sleep(5)
    shot(f"tab_{tab.lower()}_night")

# Day theme. The status bar icons must be white on artwork, also after going there and back
tap("Night theme")
time.sleep(1)
shot("profile_day")
tap("Calendar", exact=True)
tap("All airing", exact=True)
time.sleep(3)
shot("calendar_all_airing")
if find("airs in Japan", wait=6) is None:
    # Late in the day every show of today has aired, so there is no next one. Tomorrow always has one.
    tap(time.strftime("%a", time.gmtime(time.time() + 86_400)), exact=True)
see("airs in Japan", where="(next show to air)")
for _ in range(3):
    sh("input swipe 950 520 100 520 200")
    time.sleep(3)
shot("calendar_later_weeks")
swipe_up(4)
shot("calendar_all_airing_scrolled")
print("     memory:", re.findall(r"TOTAL PSS: +\d+", sh(f"dumpsys meminfo {APP}")), flush=True)
for _ in range(6):
    sh("input swipe 540 700 540 1900 150")
tap("My shows", exact=True)
tap("Home", exact=True)
time.sleep(2)
shot("home_day")
tap("Details")
time.sleep(3)
shot("detail_day")
tap("Watch order")
time.sleep(6)
shot("watch_order_day")
tap("Back", exact=True)
shot("detail_day_after_back")
swipe_up(2)
shot("detail_day_scrolled")
back()
time.sleep(1)
shot("home_day_after_back")
for tab in ("My list", "Calendar"):
    tap(tab, exact=True)
    time.sleep(2)
    shot(f"tab_{tab.replace(' ', '_').lower()}_day")
tap("Home", exact=True)

# A short show from start to end: finish, rate, then remove
tap("Home", exact=True)
tap("Search", exact=True)
if type_search("erased"):
    tap("Add", exact=True)
    tap("Watching", exact=True)
    tap("Add to list", exact=True)
    time.sleep(2)
    tap("ERASED", exact=True)
    see("Mark episode 1", where="(show page of a new show)")
    for number in range(1, 13):
        if not tap("Mark episode", wait=8):
            break
    time.sleep(2)
    shot("finished_show")
    print("     on screen:", [label(n) for n in nodes() if label(n)][:40], flush=True)
    tap("Complete", exact=True)
    time.sleep(2)
    shot("rating")
    tap("Skip", wait=3, needed=False)
    time.sleep(1)
    shot("after_finish")
for _ in range(3):
    if find("Profile", exact=True, wait=2) is not None:
        break
    back()

# Other pages open and close
tap("Profile", exact=True)
if tap("Import my list"):
    shot("import_sheet")
    name = public_anilist_user()
    field = next((n for n in nodes() if n.get("class") == "android.widget.EditText"), None)
    if name and field is not None:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", field.get("bounds")))
        sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
        sh(f"input text {name}")
        time.sleep(1)
        tap("Import from AniList", exact=True)
        # No picture here: the pictures are public, and the name on this sheet is someone's own
        see("Imported", wait=60, where="(AniList import)")
        print("     import:", [label(n) for n in nodes() if "import" in label(n).lower()], flush=True)
        sh("input keyevent 111")
    back()
swipe_up(2)
shot("profile_bottom")
if tap("About", needed=False):
    shot("about")
    back()
tap("Home", exact=True)
if not scroll_to("See all"):
    shot("home_without_see_all")
    print("     Home:", [label(n) for n in nodes() if label(n)], flush=True)
if tap("See all"):
    time.sleep(3)
    shot("for_you")
    back()
for _ in range(4):
    sh("input swipe 540 700 540 1900 200")

# Closed and opened again: nothing may be lost
sh(f"am force-stop {APP}")
launch()
tap("My list", exact=True)
for _ in range(20):  # The import put many shows before it
    if find("Episode 220 of 220", wait=0) is not None:
        break
    swipe_up()
see("Episode 220 of 220", where="(Naruto after a restart)")
tap("Home", exact=True)

# Sideways
sh("settings put system accelerometer_rotation 0")
sh("settings put system user_rotation 1")
time.sleep(4)
shot("home_sideways")
for _ in range(4):
    if find("Details", wait=1) is not None:
        break
    swipe_up()
tap("Details")
time.sleep(3)
shot("detail_sideways")
scroll_to("Watch order")
opened = tap("Watch order")
time.sleep(5)
shot("watch_order_sideways")
sh("settings put system user_rotation 0")
time.sleep(3)
see("Watch order", where="(after turning the phone back)")
if opened:
    back()
back()

# Very large text
sh("settings put system font_scale 1.8")
time.sleep(4)
shot("home_large_text")
scroll_to("Details")
tap("Details")
time.sleep(3)
shot("detail_large_text")
back()
sh("settings put system font_scale 1.0")
time.sleep(3)

# No internet, from a cold start
sh("svc wifi disable")
sh("svc data disable")
sh(f"am force-stop {APP}")
launch()
see("Mark watched", where="(offline)")
shot("home_offline")
tap("Details")
time.sleep(4)
shot("detail_offline")
see("No internet", wait=3, where="(show page offline)")
see("Watch order", wait=3, where="(show page offline still opens)")
sh("svc wifi enable")
sh("svc data enable")

print(f"\n{count} pictures, {len(problems)} problems", flush=True)
for item in problems:
    print("::error::" + item)
sys.exit(1 if problems else 0)
