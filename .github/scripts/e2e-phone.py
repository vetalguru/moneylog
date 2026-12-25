#!/usr/bin/env python3
"""The app on an emulator, driven by what is written on its screen.

A made-up person starts with no server, records a purchase, connects a
server, records another with no network, and sees what "a computer" (the
same model the desktop app runs, lib/screens ComputerSideTest) recorded.

  e2e-phone.py <the .apk> <folder for pictures>
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APK, SHOTS = sys.argv[1], sys.argv[2]
APP = "org.vetalguru.moneylog.debug"
# The machine that runs the emulator, as the emulator sees it.
SERVER = "http://10.0.2.2:8090"


def adb(*args, check=True):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=120)
    if check and r.returncode:
        raise SystemExit(f"adb {' '.join(args)}: {r.stderr.decode()}")
    return r.stdout


def nodes():
    """Everything on the screen: (what it says, its middle)."""
    for _ in range(10):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
        raw = adb("exec-out", "cat", "/sdcard/ui.xml", check=False)
        adb("shell", "rm", "-f", "/sdcard/ui.xml")
        try:
            root = ET.fromstring(raw)
        except ET.ParseError:
            time.sleep(1)
            continue
        out = []
        for n in root.iter("node"):
            x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
            for said in {n.get("text"), n.get("content-desc")} - {"", None}:
                out.append((said.replace("\u00a0", " "), ((x1 + x2) // 2, (y1 + y2) // 2)))
        return out
    raise SystemExit("the screen cannot be read")


def find(text, last=False, wait=20):
    end = time.time() + wait
    while True:
        hits = [p for said, p in nodes() if said == text]
        if hits:
            return hits[-1 if last else 0]
        if time.time() > end:
            shot("failed")
            raise SystemExit(f"no «{text}» on the screen, only: {sorted({s for s, _ in nodes()})}")
        time.sleep(1)


def tap(text, **how):
    x, y = find(text, **how)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(0.7)


def write(label, text):
    # The words above the field, then the field itself, which says the same.
    tap(label, last=True)
    adb("shell", "input", "text", text)
    time.sleep(0.5)


def scroll():
    adb("shell", "input", "swipe", "500", "1500", "500", "700", "300")
    time.sleep(1)


def shot(name):
    os.makedirs(SHOTS, exist_ok=True)
    with open(f"{SHOTS}/{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p"))


def network(on):
    for kind in ("wifi", "data"):
        adb("shell", "svc", kind, "enable" if on else "disable")
    time.sleep(8 if on else 3)


def buy(keys, category, whose, button):
    for k in keys:
        tap(k)
    tap(category)
    tap(whose)
    tap(button)
    find("Введи сумму")


def start():
    adb("shell", "am", "start", "-W", "-n", f"{APP}/org.vetalguru.moneylog.MainActivity")


adb("install", "-r", APK)
adb("logcat", "-c")
start()

# The first start: a name, no server.
find("Начнём", wait=60)
shot("1-welcome")
write("Как тебя зовут", "Alex")
adb("shell", "input", "keyevent", "KEYCODE_BACK")  # the keyboard
time.sleep(1)
tap("Начать")
find("Введи сумму")
buy("450", "Продукты", "Семейное", "Записать, семья вернёт 450 ₴")
shot("2-entry")

# The records are there after the process died.
adb("shell", "am", "force-stop", APP)
start()
tap("Операции", wait=60)
find("450 ₴")
shot("3-operations")

# A server, connected later.
tap("Настройки")
write("Адрес", SERVER)
adb("shell", "input", "keyevent", "KEYCODE_BACK")
time.sleep(1)
write("Логин", "alex")
adb("shell", "input", "keyevent", "KEYCODE_BACK")
time.sleep(1)
write("Пароль", "ci-password-1")
adb("shell", "input", "keyevent", "KEYCODE_BACK")
time.sleep(1)
tap("Подключить")
find("Отключить", wait=40)
shot("4-connected")

# A purchase with no network.
network(False)
tap("Ввод")
buy("95", "Кафе", "Моё", "Записать")
tap("Настройки")
shot("5-offline")
network(True)
tap("Синхронизировать")
end = time.time() + 60
while not any(s.startswith("Синхронизировано") for s, _ in nodes()):
    if time.time() > end:
        shot("failed")
        raise SystemExit(f"not synced: {sorted({s for s, _ in nodes()})}")
    tap("Синхронизировать")
    time.sleep(3)

# The computer sees both and records its own.
subprocess.run(
    ["./gradlew", "-p", "lib", ":screens:test", "--tests", "*ComputerSideTest*", "--rerun"],
    check=True,
    env={**os.environ, "MONEYLOG_E2E_URL": "http://127.0.0.1:8090"},
)
tap("Синхронизировать")
time.sleep(3)
tap("Операции")
find("Computer")
shot("6-both")

crash = adb("logcat", "-d", "-b", "crash").decode(errors="replace")
if APP in crash:
    raise SystemExit(crash)
print("the phone and the computer have the same records")
