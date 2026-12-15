// Traduzioni della card di riassunto e del file .txt scaricato (20 chiavi).
// Perche': ogni stringa nuova deve esistere in tutte le lingue (regola 88), altrimenti il gate
// scripts/check-i18n.cjs blocca la release. Lo script aggiunge solo le chiavi mancanti.
const fs = require("node:fs");
const path = require("node:path");

const RES = path.join(__dirname, "..", "app", "src", "main", "res");

const KEYS = [
  "transcribe_summary_title",
  "transcribe_summary_source_ai",
  "transcribe_summary_source_local",
  "transcribe_summary_missing",
  "transcribe_summary_preparing",
  "transcribe_summary_copy",
  "transcribe_summary_copied",
  "transcribe_toggle_full",
  "transcribe_toggle_hide",
  "transcribe_download",
  "transcribe_download_done",
  "transcribe_download_failed",
  "transcribe_regenerate",
  "transcribe_export_title",
  "transcribe_export_datetime",
  "transcribe_export_duration",
  "transcribe_export_engine",
  "transcribe_export_confidence",
  "transcribe_export_summary",
  "transcribe_export_fulltext",
];

const T = {
  ar: ["ملخص", "ملخص الذكاء الاصطناعي", "ملخص محلي", "الملخص غير متاح", "جارٍ إعداد الملخص…",
    "نسخ الملخص", "تم نسخ الملخص", "النص الكامل", "إخفاء النص", "تنزيل",
    "حُفظ في التنزيلات/Testimone: %1$s", "فشل الحفظ", "إعادة الإنشاء",
    "العنوان", "التاريخ والوقت", "المدة", "المحرك", "الثقة", "الملخص", "النص الكامل"],
  bg: ["Резюме", "резюме AI", "местно резюме", "Резюмето не е налично", "Подготвя се резюме…",
    "Копирай резюмето", "Резюмето е копирано", "Пълен текст", "Скрий текста", "Изтегли",
    "Запазено в Изтегляния/Testimone: %1$s", "Запазването не успя", "Създай отново",
    "Заглавие", "Дата и час", "Продължителност", "Двигател", "Надеждност", "РЕЗЮМЕ", "ПЪЛЕН ТЕКСТ"],
  cs: ["Shrnutí", "shrnutí AI", "místní shrnutí", "Shrnutí není k dispozici", "Připravuje se shrnutí…",
    "Kopírovat shrnutí", "Shrnutí zkopírováno", "Plný text", "Skrýt text", "Stáhnout",
    "Uloženo do Stažených/Testimone: %1$s", "Uložení se nezdařilo", "Vytvořit znovu",
    "Název", "Datum a čas", "Délka", "Engine", "Spolehlivost", "SHRNUTÍ", "PLNÝ TEXT"],
  da: ["Resumé", "AI-resumé", "lokalt resumé", "Resumé ikke tilgængeligt", "Resuméet forberedes…",
    "Kopier resumé", "Resumé kopieret", "Fuld tekst", "Skjul tekst", "Hent",
    "Gemt i Downloads/Testimone: %1$s", "Lagring mislykkedes", "Genskab",
    "Titel", "Dato og tid", "Varighed", "Motor", "Sikkerhed", "RESUMÉ", "FULD TEKST"],
  de: ["Zusammenfassung", "KI-Zusammenfassung", "lokale Zusammenfassung",
    "Zusammenfassung nicht verfügbar", "Zusammenfassung wird erstellt…", "Zusammenfassung kopieren",
    "Zusammenfassung kopiert", "Volltext", "Text ausblenden", "Herunterladen",
    "In Downloads/Testimone gespeichert: %1$s", "Speichern fehlgeschlagen", "Neu erstellen",
    "Titel", "Datum und Uhrzeit", "Dauer", "Motor", "Konfidenz", "ZUSAMMENFASSUNG", "VOLLTEXT"],
  el: ["Σύνοψη", "σύνοψη AI", "τοπική σύνοψη", "Η σύνοψη δεν είναι διαθέσιμη",
    "Προετοιμασία σύνοψης…", "Αντιγραφή σύνοψης", "Η σύνοψη αντιγράφηκε", "Πλήρες κείμενο",
    "Απόκρυψη κειμένου", "Λήψη", "Αποθηκεύτηκε στη Λήψεις/Testimone: %1$s",
    "Η αποθήκευση απέτυχε", "Δημιουργία ξανά", "Τίτλος", "Ημερομηνία και ώρα", "Διάρκεια",
    "Μηχανή", "Βεβαιότητα", "ΣΥΝΟΨΗ", "ΠΛΗΡΕΣ ΚΕΙΜΕΝΟ"],
  en: ["Summary", "AI summary", "local summary", "Summary not available", "Preparing summary…",
    "Copy summary", "Summary copied", "Full text", "Hide text", "Download",
    "Saved to Downloads/Testimone: %1$s", "Save failed", "Regenerate",
    "Title", "Date and time", "Duration", "Engine", "Confidence", "SUMMARY", "FULL TEXT"],
  es: ["Resumen", "resumen AI", "resumen local", "Resumen no disponible", "Preparando el resumen…",
    "Copiar resumen", "Resumen copiado", "Texto completo", "Ocultar texto", "Descargar",
    "Guardado en Descargas/Testimone: %1$s", "No se pudo guardar", "Regenerar",
    "Título", "Fecha y hora", "Duración", "Motor", "Confianza", "RESUMEN", "TEXTO COMPLETO"],
  et: ["Kokkuvõte", "AI kokkuvõte", "kohalik kokkuvõte", "Kokkuvõte pole saadaval",
    "Kokkuvõtet koostatakse…", "Kopeeri kokkuvõte", "Kokkuvõte kopeeritud", "Täistekst",
    "Peida tekst", "Laadi alla", "Salvestatud kausta Allalaadimised/Testimone: %1$s",
    "Salvestamine ebaõnnestus", "Loo uuesti", "Pealkiri", "Kuupäev ja kellaaeg", "Kestus",
    "Mootor", "Usaldusväärsus", "KOKKUVÕTE", "TÄISTEKST"],
  fi: ["Yhteenveto", "AI-yhteenveto", "paikallinen yhteenveto", "Yhteenveto ei saatavilla",
    "Yhteenvetoa valmistellaan…", "Kopioi yhteenveto", "Yhteenveto kopioitu", "Koko teksti",
    "Piilota teksti", "Lataa", "Tallennettu kansioon Lataukset/Testimone: %1$s",
    "Tallennus epäonnistui", "Luo uudelleen", "Otsikko", "Päivä ja kello", "Kesto",
    "Moottori", "Luotettavuus", "YHTEENVETO", "KOKO TEKSTI"],
  fr: ["Résumé", "résumé IA", "résumé local", "Résumé indisponible", "Préparation du résumé…",
    "Copier le résumé", "Résumé copié", "Texte intégral", "Masquer le texte", "Télécharger",
    "Enregistré dans Téléchargements/Testimone : %1$s", "Échec de l’enregistrement", "Régénérer",
    "Titre", "Date et heure", "Durée", "Moteur", "Confiance", "RÉSUMÉ", "TEXTE INTÉGRAL"],
  he: ["סיכום", "סיכום AI", "סיכום מקומי", "הסיכום אינו זמין", "מכין סיכום…",
    "העתק סיכום", "הסיכום הועתק", "טקסט מלא", "הסתר טקסט", "הורדה",
    "נשמר בהורדות/Testimone: %1$s", "השמירה נכשלה", "צור מחדש",
    "כותרת", "תאריך ושעה", "משך", "מנוע", "מהימנות", "סיכום", "טקסט מלא"],
  hi: ["सारांश", "AI सारांश", "स्थानीय सारांश", "सारांश उपलब्ध नहीं", "सारांश तैयार हो रहा है…",
    "सारांश कॉपी करें", "सारांश कॉपी हो गया", "पूरा पाठ", "पाठ छिपाएँ", "डाउनलोड करें",
    "डाउनलोड/Testimone में सहेजा गया: %1$s", "सहेजना विफल रहा", "फिर से बनाएँ",
    "शीर्षक", "दिनांक और समय", "अवधि", "इंजन", "विश्वास", "सारांश", "पूरा पाठ"],
  hr: ["Sažetak", "sažetak AI", "lokalni sažetak", "Sažetak nije dostupan", "Priprema sažetka…",
    "Kopiraj sažetak", "Sažetak kopiran", "Cijeli tekst", "Sakrij tekst", "Preuzmi",
    "Spremljeno u Preuzimanja/Testimone: %1$s", "Spremanje nije uspjelo", "Ponovno izradi",
    "Naslov", "Datum i vrijeme", "Trajanje", "Motor", "Pouzdanost", "SAŽETAK", "CIJELI TEKST"],
  hu: ["Összefoglaló", "AI-összefoglaló", "helyi összefoglaló", "Az összefoglaló nem érhető el",
    "Összefoglaló készítése…", "Összefoglaló másolása", "Összefoglaló másolva", "Teljes szöveg",
    "Szöveg elrejtése", "Letöltés", "Mentve: Letöltések/Testimone: %1$s",
    "A mentés nem sikerült", "Újragenerálás", "Cím", "Dátum és idő", "Hossz",
    "Motor", "Megbízhatóság", "ÖSSZEFOGLALÓ", "TELJES SZÖVEG"],
  id: ["Ringkasan", "ringkasan AI", "ringkasan lokal", "Ringkasan tidak tersedia",
    "Menyiapkan ringkasan…", "Salin ringkasan", "Ringkasan disalin", "Teks lengkap",
    "Sembunyikan teks", "Unduh", "Disimpan ke Unduhan/Testimone: %1$s",
    "Gagal menyimpan", "Buat ulang", "Judul", "Tanggal dan waktu", "Durasi",
    "Mesin", "Keyakinan", "RINGKASAN", "TEKS LENGKAP"],
  ja: ["要約", "AI要約", "ローカル要約", "要約は利用できません", "要約を準備中…",
    "要約をコピー", "要約をコピーしました", "全文", "テキストを隠す", "ダウンロード",
    "ダウンロード/Testimone に保存しました: %1$s", "保存に失敗しました", "再生成",
    "タイトル", "日時", "長さ", "エンジン", "信頼度", "要約", "全文"],
  ko: ["요약", "AI 요약", "로컬 요약", "요약을 사용할 수 없음", "요약 준비 중…",
    "요약 복사", "요약이 복사됨", "전체 텍스트", "텍스트 숨기기", "다운로드",
    "다운로드/Testimone에 저장했습니다: %1$s", "저장하지 못했습니다", "다시 생성",
    "제목", "날짜 및 시간", "길이", "엔진", "신뢰도", "요약", "전체 텍스트"],
  lt: ["Santrauka", "AI santrauka", "vietinė santrauka", "Santrauka nepasiekiama",
    "Rengiama santrauka…", "Kopijuoti santrauką", "Santrauka nukopijuota", "Visas tekstas",
    "Slėpti tekstą", "Atsisiųsti", "Įrašyta į Atsisiuntimai/Testimone: %1$s",
    "Įrašyti nepavyko", "Sukurti iš naujo", "Pavadinimas", "Data ir laikas", "Trukmė",
    "Variklis", "Patikimumas", "SANTRAUKA", "VISAS TEKSTAS"],
  lv: ["Kopsavilkums", "AI kopsavilkums", "vietējais kopsavilkums", "Kopsavilkums nav pieejams",
    "Sagatavo kopsavilkumu…", "Kopēt kopsavilkumu", "Kopsavilkums nokopēts", "Pilns teksts",
    "Slēpt tekstu", "Lejupielādēt", "Saglabāts mapē Lejupielādes/Testimone: %1$s",
    "Saglabāšana neizdevās", "Izveidot no jauna", "Nosaukums", "Datums un laiks", "Ilgums",
    "Dzinējs", "Uzticamība", "KOPSAVILKUMS", "PILNS TEKSTS"],
  nb: ["Sammendrag", "AI-sammendrag", "lokalt sammendrag", "Sammendrag ikke tilgjengelig",
    "Sammendraget forberedes…", "Kopier sammendrag", "Sammendrag kopiert", "Full tekst",
    "Skjul tekst", "Last ned", "Lagret i Nedlastinger/Testimone: %1$s",
    "Lagring mislyktes", "Lag på nytt", "Tittel", "Dato og klokkeslett", "Varighet",
    "Motor", "Sikkerhet", "SAMMENDRAG", "FULL TEKST"],
  nl: ["Samenvatting", "AI-samenvatting", "lokale samenvatting", "Samenvatting niet beschikbaar",
    "Samenvatting wordt gemaakt…", "Samenvatting kopiëren", "Samenvatting gekopieerd",
    "Volledige tekst", "Tekst verbergen", "Downloaden", "Opgeslagen in Downloads/Testimone: %1$s",
    "Opslaan mislukt", "Opnieuw maken", "Titel", "Datum en tijd", "Duur",
    "Motor", "Betrouwbaarheid", "SAMENVATTING", "VOLLEDIGE TEKST"],
  pl: ["Podsumowanie", "podsumowanie AI", "podsumowanie lokalne", "Podsumowanie niedostępne",
    "Przygotowywanie podsumowania…", "Kopiuj podsumowanie", "Podsumowanie skopiowane",
    "Pełny tekst", "Ukryj tekst", "Pobierz", "Zapisano w Pobrane/Testimone: %1$s",
    "Zapisanie nie powiodło się", "Wygeneruj ponownie", "Tytuł", "Data i godzina", "Czas trwania",
    "Silnik", "Pewność", "PODSUMOWANIE", "PEŁNY TEKST"],
  pt: ["Resumo", "resumo AI", "resumo local", "Resumo indisponível", "A preparar o resumo…",
    "Copiar resumo", "Resumo copiado", "Texto completo", "Ocultar texto", "Transferir",
    "Guardado em Transferências/Testimone: %1$s", "Não foi possível guardar", "Regenerar",
    "Título", "Data e hora", "Duração", "Motor", "Confiança", "RESUMO", "TEXTO COMPLETO"],
  ro: ["Rezumat", "rezumat AI", "rezumat local", "Rezumatul nu este disponibil",
    "Se pregătește rezumatul…", "Copiază rezumatul", "Rezumat copiat", "Text complet",
    "Ascunde textul", "Descarcă", "Salvat în Descărcări/Testimone: %1$s",
    "Salvarea a eșuat", "Regenerează", "Titlu", "Data și ora", "Durată",
    "Motor", "Încredere", "REZUMAT", "TEXT COMPLET"],
  ru: ["Сводка", "сводка AI", "локальная сводка", "Сводка недоступна", "Подготовка сводки…",
    "Копировать сводку", "Сводка скопирована", "Полный текст", "Скрыть текст", "Скачать",
    "Сохранено в Загрузки/Testimone: %1$s", "Не удалось сохранить", "Создать заново",
    "Название", "Дата и время", "Длительность", "Движок", "Уверенность", "СВОДКА", "ПОЛНЫЙ ТЕКСТ"],
  sk: ["Zhrnutie", "zhrnutie AI", "lokálne zhrnutie", "Zhrnutie nie je k dispozícii",
    "Pripravuje sa zhrnutie…", "Kopírovať zhrnutie", "Zhrnutie skopírované", "Celý text",
    "Skryť text", "Stiahnuť", "Uložené do Stiahnuté/Testimone: %1$s",
    "Uloženie zlyhalo", "Vytvoriť znova", "Názov", "Dátum a čas", "Trvanie",
    "Engine", "Spoľahlivosť", "ZHRNUTIE", "CELÝ TEXT"],
  sl: ["Povzetek", "povzetek AI", "krajevni povzetek", "Povzetek ni na voljo",
    "Povzetek se pripravlja…", "Kopiraj povzetek", "Povzetek kopiran", "Celotno besedilo",
    "Skrij besedilo", "Prenesi", "Shranjeno v Prenosi/Testimone: %1$s",
    "Shranjevanje ni uspelo", "Ustvari znova", "Naslov", "Datum in ura", "Trajanje",
    "Motor", "Zanesljivost", "POVZETEK", "CELOTNO BESEDILO"],
  sr: ["Сажетак", "сажетак AI", "локални сажетак", "Сажетак није доступан", "Припрема сажетка…",
    "Копирај сажетак", "Сажетак копиран", "Цео текст", "Сакриј текст", "Преузми",
    "Сачувано у Preuzimanja/Testimone: %1$s", "Чување није успело", "Поново изради",
    "Наслов", "Датум и време", "Трајање", "Мотор", "Поузданост", "САЖЕТАК", "ЦЕО ТЕКСТ"],
  sv: ["Sammanfattning", "AI-sammanfattning", "lokal sammanfattning", "Sammanfattning saknas",
    "Sammanfattningen förbereds…", "Kopiera sammanfattning", "Sammanfattning kopierad",
    "Full text", "Dölj text", "Ladda ner", "Sparat i Nedladdningar/Testimone: %1$s",
    "Det gick inte att spara", "Skapa igen", "Titel", "Datum och tid", "Längd",
    "Motor", "Tillförlitlighet", "SAMMANFATTNING", "FULL TEXT"],
  th: ["สรุป", "สรุป AI", "สรุปในเครื่อง", "ไม่มีสรุป", "กำลังเตรียมสรุป…",
    "คัดลอกสรุป", "คัดลอกสรุปแล้ว", "ข้อความเต็ม", "ซ่อนข้อความ", "ดาวน์โหลด",
    "บันทึกใน ดาวน์โหลด/Testimone: %1$s", "บันทึกไม่สำเร็จ", "สร้างใหม่",
    "ชื่อเรื่อง", "วันที่และเวลา", "ระยะเวลา", "เอนจิน", "ความเชื่อมั่น", "สรุป", "ข้อความเต็ม"],
  tr: ["Özet", "AI özeti", "yerel özet", "Özet yok", "Özet hazırlanıyor…",
    "Özeti kopyala", "Özet kopyalandı", "Tam metin", "Metni gizle", "İndir",
    "İndirilenler/Testimone konumuna kaydedildi: %1$s", "Kaydetme başarısız", "Yeniden oluştur",
    "Başlık", "Tarih ve saat", "Süre", "Motor", "Güven", "ÖZET", "TAM METİN"],
  uk: ["Підсумок", "підсумок AI", "локальний підсумок", "Підсумок недоступний", "Готуємо підсумок…",
    "Копіювати підсумок", "Підсумок скопійовано", "Повний текст", "Сховати текст", "Завантажити",
    "Збережено в Завантаження/Testimone: %1$s", "Не вдалося зберегти", "Створити заново",
    "Назва", "Дата й час", "Тривалість", "Рушій", "Упевненість", "ПІДСУМОК", "ПОВНИЙ ТЕКСТ"],
  vi: ["Tóm tắt", "tóm tắt AI", "tóm tắt cục bộ", "Tóm tắt không khả dụng", "Đang chuẩn bị tóm tắt…",
    "Sao chép tóm tắt", "Đã sao chép tóm tắt", "Toàn văn", "Ẩn văn bản", "Tải xuống",
    "Đã lưu vào Tải xuống/Testimone: %1$s", "Lưu không thành công", "Tạo lại",
    "Tiêu đề", "Ngày và giờ", "Thời lượng", "Bộ máy", "Độ tin cậy", "TÓM TẮT", "TOÀN VĂN"],
  "zh-rCN": ["摘要", "AI 摘要", "本地摘要", "摘要不可用", "正在准备摘要…",
    "复制摘要", "已复制摘要", "完整文本", "隐藏文本", "下载",
    "已保存到 下载/Testimone：%1$s", "保存失败", "重新生成",
    "标题", "日期和时间", "时长", "引擎", "置信度", "摘要", "完整文本"],
};

function xmlEscape(value) {
  return value.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
}

let wrote = 0;
let skipped = 0;
for (const locale of Object.keys(T)) {
  const values = T[locale];
  if (values.length !== KEYS.length) {
    throw new Error(`${locale}: ${values.length} valori per ${KEYS.length} chiavi`);
  }
  const file = path.join(RES, `values-${locale}`, "strings.xml");
  if (!fs.existsSync(file)) {
    throw new Error(`${locale}: manca ${file}`);
  }
  const text = fs.readFileSync(file, "utf8");
  const lines = [];
  KEYS.forEach((key, index) => {
    if (text.includes(`<string name="${key}"`)) {
      skipped++;
      return;
    }
    lines.push(`    <string name="${key}">${xmlEscape(values[index])}</string>`);
  });
  if (lines.length === 0) continue;
  const close = text.lastIndexOf("</resources>");
  if (close < 0) throw new Error(`${locale}: manca </resources>`);
  fs.writeFileSync(file, text.slice(0, close) + lines.join("\n") + "\n" + text.slice(close), "utf8");
  wrote += lines.length;
}

console.log(`summary i18n: ${wrote} stringhe scritte, ${skipped} gia' presenti, ${Object.keys(T).length} locale`);
