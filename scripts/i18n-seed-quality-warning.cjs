// Traduzioni della stringa del verdetto di qualita' (T-213): recording_quality_warning, %1$s = codice.
// Inserimento: subito dopo `save_failed` in ogni locale.

const fs = require('fs');
const path = require('path');

const RES = path.join(__dirname, '..', 'app', 'src', 'main', 'res');

const T = {
  ar: 'الجودة تحتاج مراجعة (%1$s)',
  bg: 'Качеството иска проверка (%1$s)',
  cs: 'Kvalita vyžaduje kontrolu (%1$s)',
  da: 'Kvaliteten skal tjekkes (%1$s)',
  de: 'Qualität prüfen (%1$s)',
  el: 'Η ποιότητα χρειάζεται έλεγχο (%1$s)',
  en: 'Check the recording (%1$s)',
  es: 'Calidad por revisar (%1$s)',
  et: 'Kvaliteet vajab kontrolli (%1$s)',
  fi: 'Laatu tarkistettava (%1$s)',
  fr: 'Qualité à vérifier (%1$s)',
  he: 'האיכות דורשת בדיקה (%1$s)',
  hi: 'गुणवत्ता जाँचें (%1$s)',
  hr: 'Kvalitetu treba provjeriti (%1$s)',
  hu: 'A minőséget ellenőrizni kell (%1$s)',
  id: 'Kualitas perlu diperiksa (%1$s)',
  ja: '品質を確認してください（%1$s）',
  ko: '품질을 확인하세요(%1$s)',
  lt: 'Kokybę reikia patikrinti (%1$s)',
  lv: 'Kvalitāte jāpārbauda (%1$s)',
  nb: 'Kvaliteten må sjekkes (%1$s)',
  nl: 'Kwaliteit controleren (%1$s)',
  pl: 'Jakość do sprawdzenia (%1$s)',
  pt: 'Qualidade a verificar (%1$s)',
  ro: 'Calitate de verificat (%1$s)',
  ru: 'Качество требует проверки (%1$s)',
  sk: 'Kvalitu treba skontrolovať (%1$s)',
  sl: 'Kakovost je treba preveriti (%1$s)',
  sr: 'Квалитет треба проверити (%1$s)',
  sv: 'Kvaliteten bör kontrolleras (%1$s)',
  th: 'คุณภาพต้องตรวจสอบ (%1$s)',
  tr: 'Kalite kontrol edilmeli (%1$s)',
  uk: 'Якість потребує перевірки (%1$s)',
  vi: 'Chất lượng cần kiểm tra (%1$s)',
  'zh-rCN': '质量需要检查（%1$s）',
};

const esc = (v) => v.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/'/g, "\\'");

let written = 0;
const skipped = [];
for (const [locale, text] of Object.entries(T)) {
  const file = path.join(RES, `values-${locale}`, 'strings.xml');
  if (!fs.existsSync(file)) { skipped.push(locale); continue; }
  let body = fs.readFileSync(file, 'utf8');
  if (body.includes('name="recording_quality_warning"')) { skipped.push(locale + '(presente)'); continue; }
  const anchor = body.match(/\s*<string name="save_failed">[\s\S]*?<\/string>/);
  if (!anchor) { skipped.push(locale + '(senza save_failed)'); continue; }
  body = body.replace(anchor[0], anchor[0] + `\n    <string name="recording_quality_warning">${esc(text)}</string>`);
  fs.writeFileSync(file, body, 'utf8');
  written += 1;
}
console.log('locale scritte:', written, '| saltate:', skipped.length ? skipped.join(', ') : 'nessuna');
