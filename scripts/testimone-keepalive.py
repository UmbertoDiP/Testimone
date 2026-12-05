# -*- coding: utf-8 -*-
"""Tiene attivi turno, registrazione ambientale e Shizuku sul telefono Testimone.

Idempotente: fa solo cio' che manca. Non avvia mai chiamate in uscita (regola 191).
Uso: python testimone-keepalive.py [--dry]
"""
import os
import re
import subprocess
import sys
import threading
import time

ADB = r"C:\Users\umber\AppData\Local\Android\Sdk\platform-tools\adb.exe"
SERIALS = ["0014515BE000241", "192.168.1.53:5555"]
PIN_FILE = r"C:\Users\umber\Documents\MyProjects\02-ai-dev-tools\RMY_GENOME\.secrets\testimone-turno-pin.txt"
LOG = os.path.join(os.environ.get("TEMP", "."), "opencode", "testimone-keepalive.log")
PKG = "com.genoma.shiftrecorder"
DRY = "--dry" in sys.argv


def log(msg):
    line = time.strftime("%Y-%m-%d %H:%M:%S ") + msg
    print(line, flush=True)
    try:
        os.makedirs(os.path.dirname(LOG), exist_ok=True)
        with open(LOG, "a", encoding="utf-8") as fh:
            fh.write(line + "\n")
    except OSError:
        pass


def adb(serial, *args, timeout=30):
    return subprocess.run(
        [ADB, "-s", serial, "shell", *args],
        capture_output=True, text=True, encoding="utf-8", errors="ignore", timeout=timeout,
    ).stdout


def connect():
    subprocess.run([ADB, "connect", SERIALS[1]], capture_output=True, timeout=20)
    out = subprocess.run([ADB, "devices"], capture_output=True, text=True, encoding="utf-8",
                         errors="ignore", timeout=20).stdout
    for serial in SERIALS:
        for line in out.splitlines():
            parts = line.split()
            if len(parts) >= 2 and parts[0] == serial and parts[1] == "device":
                return serial
    return None


def dump(serial):
    adb(serial, "uiautomator", "dump", "/sdcard/ui.xml")
    res = subprocess.run([ADB, "-s", serial, "exec-out", "cat", "/sdcard/ui.xml"],
                         capture_output=True, text=True, encoding="utf-8", errors="ignore")
    return res.stdout


def nodes(xml):
    return [(m.group(1), (int(m.group(2)) + int(m.group(4))) // 2,
             (int(m.group(3)) + int(m.group(5))) // 2)
            for m in re.finditer(
                r'(?:text|content-desc)="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)]


def find(xml, needle):
    for text, x, y in nodes(xml):
        if needle.lower() in text.lower():
            return x, y
    return None


def tap(serial, x, y):
    if not DRY:
        adb(serial, "input", "tap", str(x), str(y))


def shizuku_lib(serial):
    path = adb(serial, "pm", "path", "moe.shizuku.privileged.api").strip()
    if not path.startswith("package:"):
        return None
    apk = path.split("package:", 1)[1].strip()
    lib = apk.replace("/base.apk", "/lib/arm64/libshizuku.so")
    return lib


def ensure_shizuku(serial):
    ps = adb(serial, "ps", "-A")
    if "shizuku_server" in ps:
        return True
    lib = shizuku_lib(serial)
    if not lib:
        log("shizuku: non installato")
        return False
    if DRY:
        log("shizuku: avvierei " + lib)
        return False
    adb(serial, lib, timeout=60)
    time.sleep(3)
    ok = "shizuku_server" in adb(serial, "ps", "-A")
    log("shizuku: riavviato" if ok else "shizuku: avvio fallito")
    return ok


def ensure_turno(serial):
    xml = dump(serial)
    if "Sblocca il turno" in xml:
        pin = ""
        try:
            with open(PIN_FILE, encoding="utf-8") as fh:
                m = re.search(r"pin_turno=(\d+)", fh.read())
                pin = m.group(1) if m else ""
        except OSError:
            pass
        hit = find(xml, "PIN (4-8 cifre)")
        if pin and hit:
            tap(serial, *hit)
            time.sleep(1)
            if not DRY:
                adb(serial, "input", "text", pin)
            time.sleep(1)
            sblocca = find(xml, "Sblocca") or (540, 1068)
            tap(serial, *sblocca)
            time.sleep(3)
            xml = dump(serial)
            log("turno: PIN inserito")
    if "Turno fermo" in xml:
        hit = find(xml, "Avvia turno")
        if hit:
            tap(serial, *hit)
            time.sleep(4)
            xml = dump(serial)
            log("turno: avviato" if "Turno in corso" in xml else "turno: avvio non confermato")
    if "Turno in corso" in xml and "Ferma registrazione" not in xml:
        hit = find(xml, "Registrazione ambientale")
        if hit:
            tap(serial, *hit)
            time.sleep(3)
            log("ambient: avviata")


def main():
    # Il task pianificato non deve mai restare appeso: dopo 3 minuti esce comunque.
    threading.Timer(180, lambda: os._exit(2)).start()
    serial = connect()
    if not serial:
        log("telefono non raggiungibile")
        return 1
    log("keepalive su " + serial)
    ensure_shizuku(serial)
    # La schermata del turno si raggiunge dal calendario con il pulsante "Turno".
    adb(serial, "am", "start", "-W", "-n", PKG + "/.MainActivity")
    time.sleep(2)
    xml = dump(serial)
    if "Turno" in xml and "Registrazione ambientale" not in xml:
        hit = find(xml, "Turno")
        if hit:
            tap(serial, *hit)
            time.sleep(3)
            xml = dump(serial)
            if "Registrazione ambientale" not in xml:
                tap(serial, *(900, 237))
                time.sleep(1)
                tap(serial, *(927, 237))
                time.sleep(3)
    ensure_turno(serial)
    # Se il permesso Shizuku e' ancora da dare, il dialog va confermato (e' un'autorizzazione tecnica).
    xml = dump(serial)
    if "Richiedi permesso Shizuku" in xml:
        hit = find(xml, "Richiedi permesso Shizuku")
        if hit:
            tap(serial, *hit)
            time.sleep(2)
            xml = dump(serial)
            allow = find(xml, "Consenti") or find(xml, "Allow")
            if allow:
                tap(serial, *allow)
                log("shizuku: permesso concesso")
    log("keepalive completato")
    return 0


if __name__ == "__main__":
    sys.exit(main())
