"""Verifica che nessuna schermata disegni sotto la status bar.

Legge l'altezza reale della status bar dal telefono, apre le schermate una per una
e confronta il top del primo contenuto dell'app con quella soglia. Se una schermata
non si apre (o l'app e' sul gate dei permessi), il test lo dichiara invece di
misurare la schermata sbagliata.

Uso: python scripts/screen-insets-audit.py [--package com.genoma.shiftrecorder]
"""
import argparse
import re
import subprocess
import sys
import time

DEFAULT_PKG = "com.genoma.shiftrecorder.debug"

SCREENS = [
    ("calendario", None, False, "Il registro"),
    ("archivio", "Archivio", True, "Archivio"),
    ("messaggi", "Messaggi", True, "Messaggi"),
    ("registratore", "Sessione libera", False, "Registratore"),
    ("turno", "Turno", False, "Turno"),
]


def adb(*args: str) -> str:
    return subprocess.run(["adb", *args], capture_output=True, text=True,
                          encoding="utf-8", errors="replace").stdout


def status_bar_height() -> int:
    out = adb("shell", "dumpsys", "window")
    for line in out.splitlines():
        if "statusBarHeight" in line:
            m = re.search(r"(\d+)\s*$", line.strip())
            if m:
                return int(m.group(1))
    return 90


def dump() -> str:
    # Il dump puo' fallire ("could not get idle state") e lasciare il file vecchio.
    for _ in range(3):
        adb("shell", "rm", "-f", "/sdcard/insets.xml")
        adb("shell", "uiautomator", "dump", "/sdcard/insets.xml")
        x = adb("shell", "cat", "/sdcard/insets.xml")
        if "<hierarchy" in x:
            return x
        time.sleep(1)
    return ""


def tap(label: str, by_desc: bool) -> bool:
    x = dump()
    attr = "content-desc" if by_desc else "text"
    m = re.search(r'<node[^>]*%s="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'
                  % (attr, re.escape(label)), x)
    if not m:
        return False
    cx = (int(m.group(1)) + int(m.group(3))) // 2
    cy = (int(m.group(2)) + int(m.group(4))) // 2
    adb("shell", "input", "tap", str(cx), str(cy))
    time.sleep(2)
    return True


def first_content_top(package: str) -> int:
    x = dump()
    tops = []
    for node in re.findall(r"<node[^>]*>", x):
        if f'package="{package}"' not in node:
            continue
        if 'text=""' in node and 'content-desc=""' in node:
            continue
        m = re.search(r'bounds="\[\d+,(\d+)\]', node)
        if m:
            tops.append(int(m.group(1)))
    return min(tops) if tops else 0


def launch_component(package: str) -> str:
    out = adb("shell", "cmd", "package", "resolve-activity", "--brief", package)
    for line in out.splitlines():
        if "/" in line and line.strip().startswith(package):
            return line.strip()
    return f"{package}/{package}.MainActivity"


def bring_to_front(package: str) -> bool:
    # La prova vera e' che la UI dell'app sia leggibile, non che il sistema dica "resumed".
    component = launch_component(package)
    for _ in range(4):
        adb("shell", "am", "start", "-W", "-n", component)
        time.sleep(2)
        if f'package="{package}"' in dump():
            return True
    return False


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", default=DEFAULT_PKG)
    args = ap.parse_args()
    pkg = args.package

    bar = status_bar_height()
    minimum = max(0, bar - 8)
    print(f"status bar: {bar}px -> soglia {minimum}px")

    adb("shell", "am", "force-stop", pkg)
    if not bring_to_front(pkg):
        print("FAIL  l'app non e' in primo piano")
        return 1
    time.sleep(2)

    if "Prima di iniziare" in dump():
        print("FAIL  l'app e' ferma sul gate dei permessi: concedili e ripeti")
        return 1

    # Installazione pulita: la guida iniziale va saltata per arrivare alla casa.
    if tap("Salta", by_desc=False):
        time.sleep(1)

    results = []
    for name, label, by_desc, expected in SCREENS:
        navigated = False
        if label:
            if not tap(label, by_desc):
                print(f"SKIP  {name}: comando '{label}' non trovato")
                continue
            navigated = True
        x = dump()
        if expected not in x:
            print(f"SKIP  {name}: la schermata non si e' aperta (manca '{expected}')")
            continue
        top = first_content_top(pkg)
        ok = top >= minimum
        print(f"{'PASS' if ok else 'FAIL'}  {name}: contenuto a {top}px")
        results.append(ok)
        if navigated:
            adb("shell", "input", "keyevent", "4")
            time.sleep(1)

    if not results:
        print("FAIL  nessuna schermata misurata")
        return 1
    print(f"\n{sum(results)}/{len(results)} schermate con la parte alta libera")
    return 0 if all(results) else 1


if __name__ == "__main__":
    sys.exit(main())
