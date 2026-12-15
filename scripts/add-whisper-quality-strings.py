"""Aggiunge la chiave della qualita' massima in TUTTE le lingue, cosi' il gate check-i18n resta
in parita'. Un file per lingua, inserimento prima di </resources>; idempotente.
"""
import io
import re
from pathlib import Path

ROOT = Path("app/src/main/res")

TITLE = {
    "values": "Qualità massima (più lento)",
    "values-en": "Maximum quality (slower)",
    "values-de": "Höchste Qualität (langsamer)",
    "values-fr": "Qualité maximale (plus lent)",
    "values-es": "Calidad máxima (más lento)",
    "values-pt": "Qualidade máxima (mais lento)",
    "values-nl": "Maximale kwaliteit (langzamer)",
    "values-pl": "Maksymalna jakość (wolniej)",
    "values-sv": "Högsta kvalitet (långsammare)",
    "values-no": "Maksimal kvalitet (tregere)",
    "values-da": "Maksimal kvalitet (langsommere)",
    "values-fi": "Paras laatu (hitaampi)",
    "values-cs": "Maximální kvalita (pomalejší)",
    "values-el": "Μέγιστη ποιότητα (πιο αργό)",
    "values-ro": "Calitate maximă (mai lent)",
    "values-hu": "Maximális minőség (lassabb)",
    "values-bg": "Максимално качество (по-бавно)",
    "values-hr": "Najveća kvaliteta (sporije)",
    "values-sk": "Maximálna kvalita (pomalšie)",
    "values-sr": "Maksimalan kvalitet (sporije)",
    "values-lt": "Didžiausia kokybė (lėčiau)",
    "values-lv": "Maksimālā kvalitāte (lēnāk)",
    "values-et": "Maksimaalne kvaliteet (aeglasem)",
    "values-sl": "Najvišja kakovost (počasneje)",
    "values-uk": "Максимальна якість (повільніше)",
    "values-ru": "Максимальное качество (медленнее)",
    "values-tr": "Maksimum kalite (daha yavaş)",
    "values-ar": "أقصى جودة (أبطأ)",
    "values-he": "איכות מקסימלית (איטי יותר)",
    "values-hi": "अधिकतम गुणवत्ता (धीमा)",
    "values-id": "Kualitas maksimal (lebih lambat)",
    "values-vi": "Chất lượng tối đa (chậm hơn)",
    "values-th": "คุณภาพสูงสุด (ช้ากว่า)",
    "values-ja": "最高品質（低速）",
    "values-ko": "최고 품질(느림)",
    "values-zh": "最高质量（较慢）",
}

HINT = {
    "values": "Usa il modello grande: più preciso, circa il doppio del tempo.",
    "values-en": "Uses the large model: more accurate, about twice the time.",
    "values-de": "Nutzt das große Modell: genauer, etwa doppelte Zeit.",
    "values-fr": "Utilise le grand modèle : plus précis, environ deux fois plus long.",
    "values-es": "Usa el modelo grande: más preciso, el doble de tiempo.",
    "values-pt": "Usa o modelo grande: mais preciso, cerca do dobro do tempo.",
    "values-nl": "Gebruikt het grote model: nauwkeuriger, ongeveer twee keer zo lang.",
    "values-pl": "Używa dużego modelu: dokładniej, około dwa razy dłużej.",
    "values-sv": "Använder den stora modellen: mer exakt, ungefär dubbelt så lång tid.",
    "values-no": "Bruker den store modellen: mer nøyaktig, omtrent dobbelt så lang tid.",
    "values-da": "Bruger den store model: mere præcis, cirka dobbelt så lang tid.",
    "values-fi": "Käyttää suurta mallia: tarkempi, noin kaksi kertaa kauemmin.",
    "values-cs": "Používá velký model: přesnější, přibližně dvakrát déle.",
    "values-el": "Χρησιμοποιεί το μεγάλο μοντέλο: πιο ακριβές, περίπου διπλάσιος χρόνος.",
    "values-ro": "Folosește modelul mare: mai precis, aproximativ dublu timp.",
    "values-hu": "A nagy modellt használja: pontosabb, körülbelül kétszer annyi idő.",
    "values-bg": "Използва големия модел: по-точно, около два пъти повече време.",
    "values-hr": "Koristi veliki model: točnije, otprilike dvostruko vrijeme.",
    "values-sk": "Používa veľký model: presnejšie, približne dvakrát dlhšie.",
    "values-sr": "Koristi veliki model: tačnije, otprilike duplo vreme.",
    "values-lt": "Naudoja didelį modelį: tiksliau, maždaug dvigubai ilgiau.",
    "values-lv": "Izmanto lielo modeli: precīzāk, apmēram divreiz ilgāk.",
    "values-et": "Kasutab suurt mudelit: täpsem, umbes kaks korda kauem.",
    "values-sl": "Uporablja velik model: natančneje, približno dvakrat dlje.",
    "values-uk": "Використовує велику модель: точніше, приблизно вдвічі довше.",
    "values-ru": "Использует большую модель: точнее, примерно вдвое дольше.",
    "values-tr": "Büyük modeli kullanır: daha doğru, yaklaşık iki kat süre.",
    "values-ar": "يستخدم النموذج الكبير: أدق، نحو ضعف الوقت.",
    "values-he": "משתמש במודל הגדול: מדויק יותר, בערך פי שניים זמן.",
    "values-hi": "बड़े मॉडल का उपयोग करता है: अधिक सटीक, लगभग दोगुना समय।",
    "values-id": "Memakai model besar: lebih akurat, sekitar dua kali waktu.",
    "values-vi": "Dùng mô hình lớn: chính xác hơn, khoảng gấp đôi thời gian.",
    "values-th": "ใช้โมเดลใหญ่: แม่นยำกว่า ใช้เวลาราวสองเท่า",
    "values-ja": "大きなモデルを使用: より正確、約2倍の時間。",
    "values-ko": "큰 모델 사용: 더 정확하지만 약 두 배의 시간.",
    "values-zh": "使用大模型：更准确，约两倍时间。",
}

BLOCK = (
    '    <string name="settings_transcribe_quality">%s</string>\n'
    '    <string name="settings_transcribe_quality_hint">%s</string>\n'
)

missing = []
for folder in sorted(TITLE):
    path = ROOT / folder / "strings.xml"
    if not path.exists():
        missing.append(folder)
        continue
    text = io.open(path, encoding="utf-8").read()
    if "settings_transcribe_quality" in text:
        continue
    if "</resources>" not in text:
        missing.append(folder + " (senza </resources>)")
        continue
    text = text.replace("</resources>", BLOCK % (TITLE[folder], HINT[folder]) + "</resources>", 1)
    io.open(path, "w", encoding="utf-8", newline="\n").write(text)

print("lingue aggiornate:", len(TITLE) - len(missing))
if missing:
    print("mancanti:", missing)
