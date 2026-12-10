// Traduzioni delle 3 stringhe nuove ("Salva in Download"). Chiavi: save_to_downloads,
// save_done_downloads (%1$s = nome file), save_failed.
// Inserimento: per ogni locale scrive le stringhe subito dopo `export_share`.

const fs = require('fs');
const path = require('path');

const RES = path.join(__dirname, '..', 'app', 'src', 'main', 'res');

const T = {
  ar: ['حفظ في التنزيلات', 'تم الحفظ في التنزيلات/Testimone: %1$s', 'فشل الحفظ'],
  bg: ['Запази в Изтегляния', 'Запазено в Изтегляния/Testimone: %1$s', 'Запазването не успя'],
  cs: ['Uložit do Stažených', 'Uloženo do Stažených/Testimone: %1$s', 'Uložení se nezdařilo'],
  da: ['Gem i Downloads', 'Gemt i Downloads/Testimone: %1$s', 'Lagring mislykkedes'],
  de: ['In Downloads speichern', 'In Downloads/Testimone gespeichert: %1$s', 'Speichern fehlgeschlagen'],
  el: ['Αποθήκευση στη Λήψεις', 'Αποθηκεύτηκε στη Λήψεις/Testimone: %1$s', 'Η αποθήκευση απέτυχε'],
  en: ['Save to Downloads', 'Saved to Downloads/Testimone: %1$s', 'Save failed'],
  es: ['Guardar en Descargas', 'Guardado en Descargas/Testimone: %1$s', 'No se pudo guardar'],
  et: ['Salvesta Allalaadimistesse', 'Salvestatud kausta Allalaadimised/Testimone: %1$s', 'Salvestamine ebaõnnestus'],
  fi: ['Tallenna Lataukset-kansioon', 'Tallennettu kansioon Lataukset/Testimone: %1$s', 'Tallennus epäonnistui'],
  fr: ['Enregistrer dans Téléchargements', 'Enregistré dans Téléchargements/Testimone : %1$s', 'Échec de l’enregistrement'],
  he: ['שמור בהורדות', 'נשמר בהורדות/Testimone: %1$s', 'השמירה נכשלה'],
  hi: ['डाउनलोड में सहेजें', 'डाउनलोड/Testimone में सहेजा गया: %1$s', 'सहेजना विफल रहा'],
  hr: ['Spremi u Preuzimanja', 'Spremljeno u Preuzimanja/Testimone: %1$s', 'Spremanje nije uspjelo'],
  hu: ['Mentés a Letöltések közé', 'Mentve: Letöltések/Testimone: %1$s', 'A mentés nem sikerült'],
  id: ['Simpan ke Unduhan', 'Disimpan ke Unduhan/Testimone: %1$s', 'Gagal menyimpan'],
  ja: ['ダウンロードに保存', 'ダウンロード/Testimone に保存しました: %1$s', '保存に失敗しました'],
  ko: ['다운로드에 저장', '다운로드/Testimone에 저장했습니다: %1$s', '저장하지 못했습니다'],
  lt: ['Įrašyti į Atsisiuntimai', 'Įrašyta į Atsisiuntimai/Testimone: %1$s', 'Įrašyti nepavyko'],
  lv: ['Saglabāt lejupielādēs', 'Saglabāts Lejupielādes/Testimone: %1$s', 'Saglabāšana neizdevās'],
  nb: ['Lagre i Nedlastinger', 'Lagret i Nedlastinger/Testimone: %1$s', 'Lagring mislyktes'],
  nl: ['Opslaan in Downloads', 'Opgeslagen in Downloads/Testimone: %1$s', 'Opslaan mislukt'],
  pl: ['Zapisz w Pobrane', 'Zapisano w Pobrane/Testimone: %1$s', 'Zapisanie nie powiodło się'],
  pt: ['Guardar em Transferências', 'Guardado em Transferências/Testimone: %1$s', 'Não foi possível guardar'],
  ro: ['Salvează în Descărcări', 'Salvat în Descărcări/Testimone: %1$s', 'Salvarea a eșuat'],
  ru: ['Сохранить в Загрузки', 'Сохранено в Загрузки/Testimone: %1$s', 'Не удалось сохранить'],
  sk: ['Uložiť do Stiahnuté', 'Uložené do Stiahnuté/Testimone: %1$s', 'Uloženie zlyhalo'],
  sl: ['Shrani v Prenosi', 'Shranjeno v Prenosi/Testimone: %1$s', 'Shranjevanje ni uspelo'],
  sr: ['Сачувај у Преузимања', 'Сачувано у Преузимања/Testimone: %1$s', 'Чување није успело'],
  sv: ['Spara i Nedladdningar', 'Sparat i Nedladdningar/Testimone: %1$s', 'Det gick inte att spara'],
  th: ['บันทึกลงดาวน์โหลด', 'บันทึกไว้ใน ดาวน์โหลด/Testimone: %1$s', 'บันทึกไม่สำเร็จ'],
  tr: ['İndirilenler’e kaydet', 'İndirilenler/Testimone konumuna kaydedildi: %1$s', 'Kaydetme başarısız'],
  uk: ['Зберегти в Завантаження', 'Збережено в Завантаження/Testimone: %1$s', 'Не вдалося зберегти'],
  vi: ['Lưu vào Tải xuống', 'Đã lưu vào Tải xuống/Testimone: %1$s', 'Lưu không thành công'],
  'zh-rCN': ['保存到下载', '已保存到 下载/Testimone：%1$s', '保存失败'],
};

const esc = (v) => v.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/'/g, "\\'");

let written = 0;
let skipped = [];
for (const [locale, [save, done, fail]] of Object.entries(T)) {
  const dir = path.join(RES, `values-${locale}`);
  const file = path.join(dir, 'strings.xml');
  if (!fs.existsSync(file)) { skipped.push(locale); continue; }
  let text = fs.readFileSync(file, 'utf8');
  if (text.includes('name="save_to_downloads"')) { skipped.push(locale + '(presente)'); continue; }
  const anchor = text.match(/\s*<string name="export_share">[\s\S]*?<\/string>/);
  if (!anchor) { skipped.push(locale + '(senza export_share)'); continue; }
  const block = anchor[0] + '\n'
    + `    <string name="save_to_downloads">${esc(save)}</string>\n`
    + `    <string name="save_done_downloads">${esc(done)}</string>\n`
    + `    <string name="save_failed">${esc(fail)}</string>`;
  text = text.replace(anchor[0], block);
  fs.writeFileSync(file, text, 'utf8');
  written += 1;
}

console.log('locale scritte:', written, '| saltate:', skipped.length ? skipped.join(', ') : 'nessuna');
