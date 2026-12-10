// Traduzioni dell'interruttore PIN (2 stringhe): pin_required_title, pin_required_body.
// Inserimento: subito dopo recording_quality_warning in ogni locale.

const fs = require('fs');
const path = require('path');

const RES = path.join(__dirname, '..', 'app', 'src', 'main', 'res');

const T = {
  ar: ['رمز PIN للوردية', 'مطفأ: يعمل التطبيق بدون رموز. مشتعل: يلزم رمز PIN لبدء وإيقاف الوردية.'],
  bg: ['PIN на смяната', 'Изключено: приложението работи без код. Включено: нужен е PIN за старт и стоп на смяната.'],
  cs: ['PIN směny', 'Vypnuto: aplikace funguje bez kódu. Zapnuto: PIN je potřeba ke spuštění a zastavení směny.'],
  da: ['PIN til vagten', 'Fra: appen virker uden kode. Til: der kræves PIN for at starte og stoppe vagten.'],
  de: ['PIN der Schicht', 'Aus: die App läuft ohne Code. An: zum Starten und Beenden der Schicht ist ein PIN nötig.'],
  el: ['PIN βάρδιας', 'Ανενεργό: η εφαρμογή λειτουργεί χωρίς κωδικό. Ενεργό: χρειάζεται PIN για έναρξη και λήξη βάρδιας.'],
  en: ['Shift PIN', 'Off: the app works without codes. On: a PIN is required to start and stop the shift.'],
  es: ['PIN del turno', 'Apagado: la app funciona sin códigos. Encendido: hace falta un PIN para iniciar y detener el turno.'],
  et: ['Vahetuse PIN', 'Väljas: rakendus töötab ilma koodita. Sees: vahetuse alustamiseks ja lõpetamiseks on PIN vajalik.'],
  fi: ['Vuoron PIN', 'Pois: sovellus toimii ilman koodia. Päällä: vuoron aloitus ja lopetus vaativat PINin.'],
  fr: ['PIN du service', 'Désactivé : l’app fonctionne sans code. Activé : un PIN est nécessaire pour démarrer et arrêter le service.'],
  he: ['PIN למשמרת', 'כבוי: האפליקציה פועלת בלי קוד. פועל: נדרש PIN להתחלה ולסיום המשמרת.'],
  hi: ['शिफ्ट पिन', 'बंद: ऐप बिना कोड काम करता है। चालू: शिफ्ट शुरू और बंद करने के लिए पिन चाहिए।'],
  hr: ['PIN smjene', 'Isključeno: aplikacija radi bez koda. Uključeno: PIN je potreban za početak i kraj smjene.'],
  hu: ['Műszak PIN', 'Ki: az app kód nélkül működik. Be: a műszak indításához és leállításához PIN kell.'],
  id: ['PIN shift', 'Mati: aplikasi berjalan tanpa kode. Nyala: PIN diperlukan untuk memulai dan menghentikan shift.'],
  ja: ['シフトのPIN', 'オフ: アプリはコードなしで動作します。オン: シフトの開始と終了にPINが必要です。'],
  ko: ['근무 PIN', '꺼짐: 앱이 코드 없이 작동합니다. 켜짐: 근무 시작과 종료에 PIN이 필요합니다.'],
  lt: ['Pamainos PIN', 'Išjungta: programa veikia be kodo. Įjungta: norint pradėti ir baigti pamainą reikia PIN.'],
  lv: ['Maiņas PIN', 'Izslēgts: lietotne darbojas bez koda. Ieslēgts: lai sāktu un beigtu maiņu, nepieciešams PIN.'],
  nb: ['PIN for vakten', 'Av: appen virker uten kode. På: PIN kreves for å starte og stoppe vakten.'],
  nl: ['PIN van de dienst', 'Uit: de app werkt zonder code. Aan: een PIN is nodig om de dienst te starten en te stoppen.'],
  pl: ['PIN zmiany', 'Wyłączone: aplikacja działa bez kodu. Włączone: PIN jest potrzebny do rozpoczęcia i zakończenia zmiany.'],
  pt: ['PIN do turno', 'Desligado: a app funciona sem códigos. Ligado: é preciso um PIN para iniciar e parar o turno.'],
  ro: ['PIN pentru tură', 'Oprit: aplicația funcționează fără cod. Pornit: este nevoie de PIN pentru a începe și opri tura.'],
  ru: ['PIN смены', 'Выкл.: приложение работает без кода. Вкл.: для старта и остановки смены нужен PIN.'],
  sk: ['PIN zmeny', 'Vypnuté: aplikácia funguje bez kódu. Zapnuté: na spustenie a zastavenie zmeny je potrebný PIN.'],
  sl: ['PIN izmene', 'Izklopljeno: aplikacija deluje brez kode. Vklopljeno: za začetek in konec izmene je potreben PIN.'],
  sr: ['PIN смене', 'Искључено: апликација ради без кода. Укључено: PIN је потребан за почетак и крај смене.'],
  sv: ['PIN för passet', 'Av: appen fungerar utan kod. På: en PIN krävs för att starta och stoppa passet.'],
  th: ['PIN ของกะ', 'ปิด: แอปทำงานได้โดยไม่ต้องใช้รหัส เปิด: ต้องใช้ PIN เพื่อเริ่มและหยุดกะ'],
  tr: ['Vardiya PIN', 'Kapalı: uygulama kod olmadan çalışır. Açık: vardiyayı başlatmak ve durdurmak için PIN gerekir.'],
  uk: ['PIN зміни', 'Вимк.: застосунок працює без коду. Увімк.: для старту й зупинки зміни потрібен PIN.'],
  vi: ['PIN ca làm việc', 'Tắt: ứng dụng chạy không cần mã. Bật: cần PIN để bắt đầu và dừng ca.'],
  'zh-rCN': ['班次 PIN', '关闭：应用无需验证码即可使用。开启：开始和结束班次需要 PIN。'],
};

const esc = (v) => v.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/'/g, "\\'");

let written = 0;
const skipped = [];
for (const [locale, [title, body]] of Object.entries(T)) {
  const file = path.join(RES, `values-${locale}`, 'strings.xml');
  if (!fs.existsSync(file)) { skipped.push(locale); continue; }
  let text = fs.readFileSync(file, 'utf8');
  if (text.includes('name="pin_required_title"')) { skipped.push(locale + '(presente)'); continue; }
  const anchor = text.match(/\s*<string name="recording_quality_warning">[\s\S]*?<\/string>/);
  if (!anchor) { skipped.push(locale + '(senza quality)'); continue; }
  text = text.replace(anchor[0], anchor[0] + '\n'
    + `    <string name="pin_required_title">${esc(title)}</string>\n`
    + `    <string name="pin_required_body">${esc(body)}</string>`);
  fs.writeFileSync(file, text, 'utf8');
  written += 1;
}
console.log('locale scritte:', written, '| saltate:', skipped.length ? skipped.join(', ') : 'nessuna');
