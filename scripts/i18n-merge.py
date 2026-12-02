#!/usr/bin/env python3
"""Unisce e valida le traduzioni arrivate dagli agenti (app/src/main/res/i18n-incoming/<lang>.json).

Regole bloccanti (niente batch a meta'):
- ogni lingua deve avere ESATTAMENTE le chiavi della sorgente (i18n-source.json);
- i segnaposto devono essere identici in numero e nome (`%1$d`, `%2$s`);
- niente apici ASCII (si usa ’), niente XML grezzo (&, <, >) nel testo;
- il testo non puo' essere identico alla sorgente tranne per i termini in glossario.

Scrive solo con --write. Senza, e' un dry-run che stampa il verdetto per lingua.
"""
import json
import re
import sys
import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
SOURCE = json.loads((RES / "i18n-source.json").read_text(encoding="utf-8"))
INCOMING = RES / "i18n-incoming"
GLOSSARY_SAME = {"Testimone", "PIN", "SHA-256", "ZIP", "CSV", "JSON", "Shizuku", "Android", "OK"}
# Parole che in piu' lingue di arrivo sono identiche all'italiano: non sono un debito di traduzione.
LOANWORDS = {"Audio", "Pronto", "Pausa", "Turno", "Data", "Ora", "Tempo", "Fatto"}

PH = re.compile(r"%(\d+)\$[sd]|%[sd]")


def placeholders(text: str):
    return sorted(PH.findall(text))


def normalize(value: str) -> str:
    return unicodedata.normalize("NFC", value).strip()


def xml_escape(value: str) -> str:
    return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def check(lang: str, data: dict):
    problems = []
    missing = [k for k in SOURCE if k not in data]
    extra = [k for k in data if k not in SOURCE]
    if missing:
        problems.append(f"mancano {len(missing)} chiavi: {missing[:4]}")
    if extra:
        problems.append(f"chiavi estranee: {extra[:4]}")
    for key, src in SOURCE.items():
        value = data.get(key)
        if value is None:
            continue
        value = normalize(str(value))
        if not value:
            problems.append(f"{key}: vuoto")
            continue
        if "'" in value:
            problems.append(f"{key}: apice ASCII (usare ’)")
        if re.search(r"&(?!amp;|lt;|gt;)", value) or "<" in value or ">" in value:
            problems.append(f"{key}: XML non escapato")
        if placeholders(src) != placeholders(value):
            problems.append(f"{key}: segnaposto {placeholders(src)} -> {placeholders(value)}")
        # Una stringa fatta solo di segnaposto e separatori non ha testo da tradurre.
        stripped = PH.sub(" ", src)
        has_words = bool(re.search(r"[A-Za-zÀ-ÿ\u0400-\u04ff\u0590-\u05ff\u0600-\u06ff\u0370-\u03ff\u4e00-\u9fff\u3040-\u30ff\uac00-\ud7af\u0900-\u097f\u0e00-\u0e7f]", stripped))
        # Parole corte o prestiti identici nella lingua di arrivo (Audio, Turno, Pausa, Pronto) sono leciti:
        # il gate serve a scoprire un paragrafo rimasto in italiano, non un'etichetta di due sillabe.
        short_or_loan = len(src) <= 12 or all(
            w in GLOSSARY_SAME or w in LOANWORDS for w in re.findall(r"[A-Za-zÀ-ÿ]{2,}", stripped)
        )
        if value == src and src not in GLOSSARY_SAME and has_words and not short_or_loan:
            problems.append(f"{key}: identico alla sorgente")
    return problems


# Android non usa il codice lingua nudo per norvegese e cinese: la cartella ha il qualificatore.
FOLDER = {"no": "values-nb", "nb": "values-nb", "zh": "values-zh-rCN"}


def check_partial(lang: str, data: dict):
    """Seconda ondata: valida solo le chiavi presenti, senza pretendere l'intero file."""
    problems = []
    for key, value in data.items():
        if key not in SOURCE:
            problems.append(f"{key}: chiave non presente in italiano")
            continue
        value = normalize(str(value))
        if not value:
            problems.append(f"{key}: vuoto")
        elif "'" in value:
            problems.append(f"{key}: apice ASCII")
        elif placeholders(SOURCE[key]) != placeholders(value):
            problems.append(f"{key}: segnaposto")
    return problems


def write_locale(lang: str, data: dict, apply: bool, keys=None):
    keys = keys or list(SOURCE)
    path = RES / FOLDER.get(lang, f"values-{lang}") / "strings.xml"
    text = path.read_text(encoding="utf-8")
    existing = text.rstrip()
    assert existing.endswith("</resources>"), path
    body = existing[: -len("</resources>")].rstrip("\n")
    # Idempotenza: dedup per nome (tiene la prima occorrenza) e le chiavi della sorgente si
    # riscrivono in coda con il valore nuovo, invece di accumulare copie a ogni giro.
    seen = set()
    keep = []
    for line in body.splitlines():
        m = re.search(r'<string name="([^"]+)"', line)
        if m:
            key = m.group(1)
            if key in seen or key in keys:
                continue
            seen.add(key)
        keep.append(line)
    body = "\n".join(keep)
    lines = []
    for key in keys:
        value = xml_escape(normalize(data[key]))
        attrs = ""
        if "%" in value and not PH.search(value):
            attrs = ' formatted="false"'
        lines.append(f'    <string name="{key}"{attrs}>{value}</string>')
    out = body + "\n" + "\n".join(lines) + "\n</resources>\n"
    if apply:
        path.write_text(out, encoding="utf-8")
    return len(lines)


def load_italian():
    """Fonte viva: le chiavi italiane di oggi, non un file di appoggio che puo' essere vecchio."""
    text = (RES / "values" / "strings.xml").read_text(encoding="utf-8")
    return dict(re.findall(r'<string name="([^"]+)"[^>]*>(.*?)</string>', text, re.S))


def main():
    global SOURCE
    apply = "--write" in sys.argv
    partial = "--partial" in sys.argv
    if partial:
        SOURCE = load_italian()
    incoming = INCOMING
    dir_value = None
    if "--dir" in sys.argv:
        dir_value = sys.argv[sys.argv.index("--dir") + 1]
        incoming = Path(dir_value)
    # Il valore di --dir non e' un filtro di lingua.
    only = [a for a in sys.argv[1:] if not a.startswith("--") and a != dir_value]
    files = sorted(incoming.glob("*.json")) if incoming.exists() else []
    if not files:
        print("nessun file in", INCOMING)
        return 1
    bad = 0
    for f in files:
        lang = f.stem
        if only and lang not in only:
            continue
        try:
            data = json.loads(f.read_text(encoding="utf-8"))
        except Exception as exc:  # JSON rotto = batch non valido
            print(f"{lang}: JSON non valido ({exc})")
            bad += 1
            continue
        problems = check_partial(lang, data) if partial else check(lang, data)
        if problems:
            bad += 1
            print(f"{lang}: {len(problems)} problemi")
            for p in problems[:6]:
                print("   ", p)
            continue
        n = write_locale(lang, data, apply, keys=list(data) if partial else None)
        print(f"{lang}: OK ({n} chiavi)" + ("" if apply else " [dry]"))
    print("lingue con problemi:", bad)
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
