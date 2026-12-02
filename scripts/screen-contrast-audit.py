#!/usr/bin/env python3
"""Contrasto reale delle schermate Android: screenshot + uiautomator, nessuna stima.

Per ogni nodo di testo visibile misura il colore del glifo e quello dello sfondo dalla
scena renderizzata e calcola il rapporto WCAG. Un testo sotto soglia e' un difetto, non
un'opinione. Uso:
    python scripts/screen-contrast-audit.py <screenshot.png> <dump.xml> [--json]
"""
import json
import re
import sys
from collections import Counter
from pathlib import Path

from PIL import Image

TEXT_RE = re.compile(r'<node[^>]*text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')
BOUNDS_RE = re.compile(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]')


def luminance(rgb):
    def ch(c):
        c = c / 255.0
        return c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4
    r, g, b = rgb
    return 0.2126 * ch(r) + 0.7152 * ch(g) + 0.0722 * ch(b)


def ratio(a, b):
    la, lb = luminance(a), luminance(b)
    hi, lo = max(la, lb), min(la, lb)
    return (hi + 0.05) / (lo + 0.05)


def analyse(png_path, xml_path, min_ratio=4.5):
    img = Image.open(png_path).convert("RGB")
    xml = Path(xml_path).read_text(encoding="utf-8", errors="replace")
    findings = []
    for m in TEXT_RE.finditer(xml):
        text = m.group(1).strip()
        if not text:
            continue
        x1, y1, x2, y2 = (int(m.group(i)) for i in range(2, 6))
        if x2 - x1 < 2 or y2 - y1 < 2:
            continue
        crop = img.crop((x1, y1, x2, y2))
        colors = Counter(crop.getdata())
        if not colors:
            continue
        bg = colors.most_common(1)[0][0]
        # il glifo e' il colore frequente piu' distante dallo sfondo (esclude l'antialiasing)
        candidates = [(c, n) for c, n in colors.items() if n >= 3]
        glyph = max(candidates, key=lambda cn: abs(luminance(cn[0]) - luminance(bg)))[0]
        r = ratio(glyph, bg)
        if r < min_ratio:
            findings.append({
                "text": text[:80],
                "ratio": round(r, 2),
                "glyph": glyph,
                "background": bg,
                "bounds": [x1, y1, x2, y2],
            })
    findings.sort(key=lambda f: f["ratio"])
    return findings


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        return 2
    findings = analyse(sys.argv[1], sys.argv[2])
    if "--json" in sys.argv:
        print(json.dumps(findings, ensure_ascii=False, indent=1))
    else:
        if not findings:
            print("OK: nessun testo sotto 4.5:1")
        for f in findings:
            print(f'{f["ratio"]:>5}:1  {f["text"]!r}  glyph={f["glyph"]} bg={f["background"]}')
    return 0 if not findings else 1


if __name__ == "__main__":
    sys.exit(main())
