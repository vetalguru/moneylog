#!/usr/bin/env python3
"""The app on an emulator, driven by what is written on its screen.

A made-up person starts with no server, records a purchase, connects a
server, records another with no network, and sees what "a computer" (the
same model the desktop app runs, lib/screens ComputerSideTest) recorded.
Then the same with a WebDAV folder in place of the server. At the end the
records of the released versions move to this one by their folder of copies.

  e2e-phone.py <the .apk> <folder for pictures> <the .apk of 0.2.0> <later released .apk>...
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APK, SHOTS, OLD, *LATER = sys.argv[1:]
APP = "org.vetalguru.moneylog.debug"
# The machine that runs the emulator, as the emulator sees it.
SERVER = "http://10.0.2.2:8090"
# offline-sync/.github/scripts/webdav.sh apache
FOLDER = "http://10.0.2.2:8088/share/sync"
STATEMENT = "lib/screens/src/test/resources/statements/privat.xlsx"


def adb(*args, check=True):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=120)
    if check and r.returncode:
        raise SystemExit(f"adb {' '.join(args)}: {r.stderr.decode()}")
    return r.stdout


def nodes():
    """Everything on the screen: (what it says, its middle)."""
    for _ in range(10):
        said = adb("shell", "uiautomator dump /sdcard/ui.xml 2>&1", check=False)
        raw = adb("exec-out", "cat", "/sdcard/ui.xml", check=False)
        adb("shell", "rm", "-f", "/sdcard/ui.xml")
        try:
            root = ET.fromstring(raw)
        except ET.ParseError:
            print("no dump:", said.decode(errors="replace").strip(), flush=True)
            time.sleep(1)
            continue
        out = []
        for n in root.iter("node"):
            x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
            for said in {n.get("text"), n.get("content-desc")} - {"", None}:
                out.append((said.replace("\u00a0", " "), ((x1 + x2) // 2, (y1 + y2) // 2)))
        return out
    shot("failed")
    raise SystemExit("the screen cannot be read")


def find(text, last=False, wait=20):
    end = time.time() + wait
    while True:
        seen = nodes()
        # The emulator's own launcher, slow on a busy machine.
        slow = [p for said, p in seen if said == "Wait"]
        if slow and any("isn't responding" in said for said, _ in seen):
            adb("shell", "input", "tap", *map(str, slow[0]))
            time.sleep(2)
            continue
        hits = [p for said, p in seen if said.lower() == text.lower()]
        if hits:
            return hits[-1 if last else 0]
        if time.time() > end:
            shot("failed")
            raise SystemExit(f"no «{text}» on the screen, only: {sorted({s for s, _ in nodes()})}")
        time.sleep(1)


def tap(text, **how):
    print("tap", text, flush=True)
    x, y = find(text, **how)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(0.7)


def keyboard(up, wait=15):
    """Waits for it: on a slow emulator "back" would come before the keyboard. The question itself fails at times there."""
    end = time.time() + wait
    while time.time() < end:
        if (b"mInputShown=true" in adb("shell", "dumpsys", "input_method", check=False)) == up:
            time.sleep(0.5)
            return True
        time.sleep(0.5)
    return False


def write(label, text):
    # The words above the field, then the field itself, which says the same.
    tap(label, last=True)
    enter(text)


def enter(text):
    if not keyboard(True):
        raise SystemExit("the keyboard is not there")
    adb("shell", "input", "text", text)
    time.sleep(0.5)
    # Closed, or the cursor blinks and the screen is never still enough to read. A "back" can be lost.
    for _ in range(3):
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        if keyboard(False, wait=6):
            return
    shot("failed")
    raise SystemExit("the keyboard is still there")


def fill(fields, button):
    """A sheet: its cursor blinks on after the first field, and a screen that is never still cannot be read. So all is found before."""
    places = [(find(label, last=True), text) for label, text in fields]
    end = find(button, last=True)
    for (x, y), text in places:
        adb("shell", "input", "tap", str(x), str(y))
        enter(text)
    adb("shell", "input", "tap", *map(str, end))


def scroll():
    adb("shell", "input", "swipe", "500", "1500", "500", "700", "300")
    time.sleep(1)


def reach(text):
    """Scrolls down until it is on the screen."""
    for _ in range(6):
        if any(said.lower() == text.lower() for said, _ in nodes()):
            return
        scroll()
    find(text, wait=0)


def shot(name):
    os.makedirs(SHOTS, exist_ok=True)
    with open(f"{SHOTS}/{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p"))


def network(on):
    for kind in ("wifi", "data"):
        adb("shell", "svc", kind, "enable" if on else "disable")
    online() if on else time.sleep(3)


def online():
    """An emulator takes its time to get a network, more so on a busy machine."""
    for _ in range(60):
        if b" 0% packet loss" in adb("shell", "ping -c 1 -W 1 10.0.2.2 2>&1", check=False):
            time.sleep(2)
            return
        time.sleep(1)
    raise SystemExit("the emulator has no network")


# The emulator's system is in English, and so is the app.
def buy(keys, category, whose, button, then="Enter the amount"):
    for k in keys:
        tap(k)
    tap(category)
    tap(whose)
    tap(button)
    find(then)


def pick_folder():
    """In the system's own picker."""
    tap("Documents")
    tap("copies")
    tap("Use this folder")
    tap("Allow")
    time.sleep(3)


def pick_file(name):
    """It opens where the folder was picked, or at the recent files."""
    time.sleep(3)
    if not any(said == name for said, _ in nodes()):
        shot("7-picker")
        tap("Show roots")
        tap("Android SDK built for x86_64" if any("built for" in said for said, _ in nodes()) else "sdk_gphone64_x86_64")
        tap("Documents")
        tap("copies")
    tap(name)
    time.sleep(2)


def start():
    adb("shell", "am", "start", "-W", "-n", f"{APP}/org.vetalguru.moneylog.MainActivity")


# The emulator's own launcher stops responding on a busy machine, and its window
# would lie over the app. A crash of the app itself is looked for in the log.
adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
adb("install", "-r", APK)
adb("logcat", "-c")
start()

# The first start: a name, no server, and what is on the card already.
find("Let's start", wait=60)
shot("1-welcome")
write("Your name", "Alex")
tap("Start")
find("What an account is")
shot("1-guide")
reach("Next")
tap("Next")
find("Your accounts")
tap("My card")
reach("Save")
fill([("How much is there now", "5000")], "Save")
shot("1-guide-account")
find("₴5,000")
reach("Next")
tap("Next")
find("What else the app can do")
shot("1-guide-more")
reach("Start using the app")
tap("Start using the app")
find("Enter the amount")
buy("450", "Groceries", "Family", "Save, family owes you ₴450")
shot("2-entry")

# The records are there after the process died.
adb("shell", "am", "force-stop", APP)
start()
tap("History", wait=60)
find("₴450")
shot("3-operations")

# What is ahead, and something to save for.
tap("Budget")
tap("Forecast")
find("No forecast yet: it takes two weeks of records or some planned payments.")
tap("Goals")
tap("New purchase")
fill([("Name", "Bike"), ("Price", "30000")], "Save")
find("₴0 of ₴30,000")
shot("3-goals")

# A server, connected later.
online()
tap("Settings")
tap("Server")
write("Address", SERVER)
write("Login", "alex")
write("Password", "ci-password-1")
tap("Connect")
find("Disconnect", wait=40)
shot("4-connected")


def settings():
    return adb("shell", f"run-as {APP} cat shared_prefs/moneylog.xml").decode()


# The server's key lies locked, and what an older version left open is locked at the next start.
time.sleep(2)
assert 'name="token.locked"' in settings() and 'name="token"' not in settings(), "the key lies open"
adb("shell", "am", "force-stop", APP)
adb("shell", f"run-as {APP} sed -i 's|</map>|<string name=\"folder_password\">left-open</string></map>|' shared_prefs/moneylog.xml")
assert "left-open" in settings()
start()
tap("History", wait=60)
tap("Settings")
time.sleep(2)
assert "left-open" not in settings() and 'name="folder_password.locked"' in settings(), "a secret of an older version lies open"
find("Disconnect")


# Only who can open the phone opens the app.
def pin():
    # The system's own screen: on some versions it tells nothing of itself.
    time.sleep(4)
    shot("4-pin")
    adb("shell", "input", "text", "1234")
    time.sleep(1)
    adb("shell", "input", "keyevent", "66")


adb("shell", "locksettings", "set-pin", "1234")
adb("shell", "am", "force-stop", APP)
start()
tap("History", wait=60)
tap("Settings")
reach("Turn on")
tap("Turn on")
pin()
find("Turn off", wait=40)
shot("4-guarded")
adb("shell", "am", "force-stop", APP)
start()
# The first step back may only close the keyboard of the question.
for _ in range(4):
    time.sleep(4)
    if any(s == "moneylog is locked" for s, _ in nodes()):
        break
    adb("shell", "input", "keyevent", "4")
find("moneylog is locked")
assert not any("\u20b4" in s for s, _ in nodes()), "sums are shown"
shot("4-locked")
tap("Open")
pin()
tap("History", wait=40)
tap("Settings")
reach("Turn off")
tap("Turn off")
pin()
find("Turn on", wait=40)
adb("shell", "locksettings", "clear", "--old", "1234")

# A purchase with no network.
network(False)
tap("Add")
buy("95", "Eating out", "Mine", "Save")
tap("History")
tap("Settings")
shot("5-offline")
network(True)
tap("Sync now")
end = time.time() + 60
while not any(s.startswith("Synced") for s, _ in nodes()):
    if time.time() > end:
        shot("failed")
        raise SystemExit(f"not synced: {sorted({s for s, _ in nodes()})}")
    tap("Sync now")
    time.sleep(3)


def computer(**env):
    subprocess.run(
        ["./gradlew", "-p", "lib", ":screens:test", "--tests", "*ComputerSideTest*", "--rerun"],
        check=True,
        env={**os.environ, **env},
    )


# The computer sees both and records its own.
computer(MONEYLOG_E2E_URL="http://127.0.0.1:8090")
tap("Sync now")
time.sleep(3)
tap("History")
find("Computer")
shot("6-both")

# No server any more: a folder on a NAS, and a computer joins it by the code.
tap("Settings")
tap("Disconnect")
write("Folder address", FOLDER)
write("NAS user", "sync")
write("Password", "sync-password")
shot("6-folder-form")
reach("Connect")
tap("Connect")
find("Disconnect", wait=60)
reach("Code for other devices")
shot("6-folder")
codes = [re.sub(r"\s+", "-", said) for said, _ in nodes()]
code = next((c for c in codes if re.fullmatch(r"([0-9A-Z]{4}-){6}[0-9A-Z]{4}", c)), None)
if not code:
    raise SystemExit(f"no code on the screen: {codes}")
computer(MONEYLOG_E2E_FOLDER=FOLDER.replace("10.0.2.2", "127.0.0.1"), MONEYLOG_E2E_CODE=code)
reach("Done")
tap("Done")
tap("History")
tap("Settings")
tap("Sync now")
time.sleep(5)
tap("History")
find("Laptop")
shot("6-folder-both")

# Copies make themselves into a folder; the app, installed anew, takes the
# newest one from it. Before Android 11 the picker hides the phone's storage.
if int(adb("shell", "getprop", "ro.build.version.sdk")) >= 30:
    adb("shell", "mkdir", "-p", "/sdcard/Documents/copies")
    tap("Settings")
    reach("Choose a folder")
    tap("Choose a folder")
    pick_folder()
    find("Documents/copies")
    shot("7-copies")
    made = adb("shell", "ls", "/sdcard/Documents/copies").decode().split()
    if len(made) != 1 or not re.fullmatch(r"moneylog-auto-\w{8}-[\d-]+-n\d+\.json\.gz", made[0]):
        raise SystemExit(f"copies: {made}")

    # A bank's Excel file with made-up purchases: read, put to an account, taken back.
    adb("push", STATEMENT, "/sdcard/Documents/copies/bank.xlsx")
    reach("Choose a file")
    tap("Choose a file")
    pick_file("bank.xlsx")
    find("It was read wrong")
    shot("7-statement")
    if not any(said.startswith("6 rows") for said, _ in nodes()):
        raise SystemExit("the statement was read wrong")
    tap("My card")
    tap("Add to Sort")
    tap("Undo")
    adb("shell", "rm", "-f", "/sdcard/Documents/copies/bank.xlsx")

    adb("uninstall", APP)
    adb("install", APK)
    start()
    tap("I have a folder with copies", wait=60)
    pick_folder()
    tap("History")
    for sum in ("₴450", "₴95", "₴120"):
        find(sum)
    shot("8-from-the-copy")

    # Later releases, in English: a copy, the old app away, this one in its place.
    for n, later in enumerate(LATER):
        adb("uninstall", APP)
        adb("shell", "rm", "-rf", "/sdcard/Documents/copies")
        adb("shell", "mkdir", "-p", "/sdcard/Documents/copies")
        adb("install", later)
        start()
        find("Let's start", wait=60)
        write("Your name", "Alex")
        tap("Start")
        find("What an account is")
        for button in ("Next", "Next", "Start using the app"):
            reach(button)
            tap(button)
            time.sleep(1)
        find("Enter the amount")
        buy("450", "Groceries", "Family", "Save, family owes you ₴450")
        buy("95", "Eating out", "Mine", "Save")
        tap("History")
        tap("Settings")
        reach("Choose a folder")
        tap("Choose a folder")
        pick_folder()
        find("Documents/copies")
        shot(f"10-release-{n}")
        adb("uninstall", APP)
        adb("install", APK)
        start()
        tap("I have a folder with copies", wait=60)
        pick_folder()
        tap("History")
        find("₴450")
        find("₴95")
        tap("Family", last=True)
        find("Family owes Alex")
        shot(f"10-from-release-{n}")

    # The released 0.2.0 spoke Russian on such a phone. Its key is another
    # one, so it is removed first, as a person has to do.
    adb("uninstall", APP)
    adb("shell", "rm", "-rf", "/sdcard/Documents/copies")
    adb("shell", "mkdir", "-p", "/sdcard/Documents/copies")
    adb("install", OLD)
    start()
    find("Начнём", wait=60)
    write("Как тебя зовут", "Alex")
    tap("Начать")
    find("Введи сумму")
    buy("450", "Продукты", "Семейное", "Записать, семья вернёт 450 ₴", then="Введи сумму")
    buy("95", "Кафе", "Моё", "Записать", then="Введи сумму")
    tap("Настройки")
    reach("Выбрать папку")
    tap("Выбрать папку")
    pick_folder()
    find("Documents/copies")
    shot("9-old-version")
    adb("uninstall", APP)
    adb("install", APK)
    start()
    tap("I have a folder with copies", wait=60)
    pick_folder()
    tap("History")
    find("₴450")
    find("₴95")
    # The tab below, not the filter above the list.
    tap("Family", last=True)
    find("Family owes Alex")
    shot("9-from-the-old-version")

crash = adb("logcat", "-d", "-b", "crash").decode(errors="replace")
if APP in crash:
    raise SystemExit(crash)
print("the phone and the computer have the same records")
