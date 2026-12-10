// Traduzioni della modalita' (9 stringhe): A turno / Sempre attivo.
// Inserimento: subito dopo pin_required_body in ogni locale.
// Perche': ogni stringa nuova deve esistere in TUTTE le lingue (gate check-i18n.cjs).

const fs = require('fs');
const path = require('path');

const RES = path.join(__dirname, '..', 'app', 'src', 'main', 'res');

// [titolo sezione, titolo "a turno", corpo "a turno", titolo "sempre attivo", corpo
//  "sempre attivo", nota riavvio, stato in pausa, pausa, riprendi]
const T = {
  ar: ['الوضع', 'بالوردية', 'تبدأ الوردية وتنهيها بالزر. المكالمات الواردة تُسجَّل على أي حال.',
    'دائم التشغيل', 'تبقى الخدمة في المقدمة وتسجّل المكالمات دون فتح وردية. يمكنك إيقافها مؤقتًا وقتما تشاء.',
    'تعود للعمل تلقائيًا بعد إعادة التشغيل حتى توقفها مؤقتًا.', 'دائم التشغيل، موقوف مؤقتًا',
    'إيقاف مؤقت', 'متابعة'],
  bg: ['Режим', 'На смяна', 'Стартираш и спираш смяната с бутона. Входящите обаждания се записват въпреки това.',
    'Винаги включено', 'Услугата остава на преден план и записва обаждания, без да отваря смяна. Можеш да я поставиш на пауза по всяко време.',
    'След рестарт стартира сама, докато не я поставиш на пауза.', 'Винаги включено, на пауза',
    'Пауза', 'Продължи'],
  cs: ['Režim', 'Na směně', 'Směnu spustíš a ukončíš tlačítkem. Příchozí hovory se nahrávají i tak.',
    'Vždy zapnuto', 'Služba zůstává v popředí a nahrává hovory, aniž by otevírala směnu. Můžeš ji kdykoli pozastavit.',
    'Po restartu se spustí sama, dokud ji nepozastavíš.', 'Vždy zapnuto, pozastaveno',
    'Pozastavit', 'Pokračovat'],
  da: ['Tilstand', 'Efter vagt', 'Du starter og stopper vagten med knappen. Indgående opkald optages alligevel.',
    'Altid aktiv', 'Tjenesten bliver i forgrunden og optager opkald uden at starte en vagt. Du kan sætte den på pause når som helst.',
    'Starter af sig selv efter en genstart, indtil du sætter den på pause.', 'Altid aktiv, på pause',
    'Sæt på pause', 'Fortsæt'],
  de: ['Modus', 'Im Dienst', 'Du startest und beendest die Schicht mit der Taste. Eingehende Anrufe werden trotzdem aufgezeichnet.',
    'Immer aktiv', 'Der Dienst bleibt im Vordergrund und zeichnet Anrufe auf, ohne eine Schicht zu starten. Du kannst ihn jederzeit pausieren.',
    'Startet nach einem Neustart von selbst neu, bis du ihn pausierst.', 'Immer aktiv, pausiert',
    'Pausieren', 'Fortsetzen'],
  el: ['Λειτουργία', 'Σε βάρδια', 'Ξεκινάς και σταματάς τη βάρδια με το κουμπί. Οι εισερχόμενες κλήσεις καταγράφονται ούτως ή άλλως.',
    'Πάντα ενεργό', 'Η υπηρεσία μένει στο προσκήνιο και καταγράφει κλήσεις χωρίς να ανοίξει βάρδια. Μπορείς να την παγώσεις όποτε θέλεις.',
    'Επανεκκινεί μόνη της μετά από επανεκκίνηση, μέχρι να την παγώσεις.', 'Πάντα ενεργό, σε παύση',
    'Παύση', 'Συνέχεια'],
  en: ['Mode', 'On shift', 'You start and stop the shift with the button. Incoming calls are recorded anyway.',
    'Always on', 'The service stays in the foreground and records calls without starting a shift. You can pause it whenever you want.',
    'It restarts by itself after a reboot until you pause it.', 'Always on, paused',
    'Pause', 'Resume'],
  es: ['Modo', 'Por turno', 'Inicias y detienes el turno con el botón. Las llamadas entrantes se registran igual.',
    'Siempre activo', 'El servicio permanece en primer plano y registra las llamadas sin abrir un turno. Puedes pausarlo cuando quieras.',
    'Se reinicia solo tras reiniciar el teléfono, hasta que lo pongas en pausa.', 'Siempre activo, en pausa',
    'Pausar', 'Reanudar'],
  et: ['Režiim', 'Vahetuses', 'Alustad ja lõpetad vahetuse nupuga. Sissetulevad kõned salvestatakse ikkagi.',
    'Alati sees', 'Teenus püsib esiplaanil ja salvestab kõnesid vahetust avamata. Saad selle igal ajal pausile panna.',
    'Käivitub pärast taaskäivitust ise uuesti, kuni paned selle pausile.', 'Alati sees, pausil',
    'Pane pausile', 'Jätka'],
  fi: ['Tila', 'Vuorossa', 'Aloitat ja lopetat vuoron painikkeella. Saapuvat puhelut tallennetaan silti.',
    'Aina päällä', 'Palvelu pysyy etualalla ja tallentaa puhelut aloittamatta vuoroa. Voit pysäyttää sen milloin haluat.',
    'Käynnistyy itsestään uudelleenkäynnistyksen jälkeen, kunnes pysäytät sen.', 'Aina päällä, tauolla',
    'Keskeytä', 'Jatka'],
  fr: ['Mode', 'Par service', 'Tu démarres et arrêtes le service avec le bouton. Les appels entrants sont enregistrés quand même.',
    'Toujours actif', 'Le service reste au premier plan et enregistre les appels sans démarrer de service. Tu peux le mettre en pause quand tu veux.',
    'Il redémarre tout seul après un redémarrage du téléphone, jusqu’à ce que tu le mettes en pause.', 'Toujours actif, en pause',
    'Mettre en pause', 'Reprendre'],
  he: ['מצב', 'במשמרת', 'מתחילים ומסיימים את המשמרת בכפתור. שיחות נכנסות מוקלטות בכל מקרה.',
    'תמיד פעיל', 'השירות נשאר בחזית ומקליט שיחות בלי לפתוח משמרת. אפשר להשהות אותו בכל רגע.',
    'מופעל מחדש לבד אחרי הפעלה מחדש, עד שמשהים אותו.', 'תמיד פעיל, מושהה',
    'השהה', 'המשך'],
  hi: ['मोड', 'शिफ्ट में', 'बटन से शिफ्ट शुरू और बंद करते हैं। आने वाली कॉल फिर भी रिकॉर्ड होती हैं।',
    'हमेशा चालू', 'सेवा फ़ोरग्राउंड में रहती है और शिफ्ट खोले बिना कॉल रिकॉर्ड करती है। आप इसे कभी भी रोक सकते हैं।',
    'फ़ोन रीस्टार्ट होने पर यह अपने आप फिर शुरू हो जाती है, जब तक आप इसे रोक न दें।', 'हमेशा चालू, रुका हुआ',
    'रोकें', 'जारी रखें'],
  hr: ['Način', 'U smjeni', 'Smjenu pokrećeš i zaustavljaš gumbom. Dolazni pozivi se snimaju svejedno.',
    'Uvijek uključeno', 'Usluga ostaje u prvom planu i snima pozive bez otvaranja smjene. Možeš je pauzirati kad god želiš.',
    'Nakon ponovnog pokretanja sama se pokreće dok je ne pauziraš.', 'Uvijek uključeno, pauzirano',
    'Pauziraj', 'Nastavi'],
  hu: ['Mód', 'Műszakban', 'A gombbal indítod és állítod le a műszakot. A bejövő hívások ettől még rögzítésre kerülnek.',
    'Mindig be', 'A szolgáltatás az előtérben marad, és műszak indítása nélkül rögzíti a hívásokat. Bármikor szüneteltetheted.',
    'Újraindítás után magától elindul, amíg szünetelteted.', 'Mindig be, szüneteltetve',
    'Szüneteltetés', 'Folytatás'],
  id: ['Mode', 'Per shift', 'Kamu memulai dan menghentikan shift dengan tombol. Panggilan masuk tetap direkam.',
    'Selalu aktif', 'Layanan tetap di latar depan dan merekam panggilan tanpa membuka shift. Kamu bisa menjedanya kapan saja.',
    'Mulai sendiri setelah ponsel dinyalakan ulang, sampai kamu menjedanya.', 'Selalu aktif, dijeda',
    'Jeda', 'Lanjutkan'],
  ja: ['モード', 'シフト制', 'ボタンでシフトを開始・終了します。着信はそのまま録音されます。',
    '常時オン', 'サービスは前面に残り、シフトを開かずに通話を録音します。いつでも一時停止できます。',
    '再起動後、一時停止するまで自動で再開します。', '常時オン、一時停止中',
    '一時停止', '再開'],
  ko: ['모드', '근무제', '버튼으로 근무를 시작하고 끝냅니다. 걸려온 전화는 그대로 녹음됩니다.',
    '항상 켜짐', '서비스가 전면에 남아 근무를 열지 않고 통화를 녹음합니다. 언제든 일시정지할 수 있습니다.',
    '재부팅 후 일시정지할 때까지 스스로 다시 시작합니다.', '항상 켜짐, 일시정지',
    '일시정지', '계속'],
  lt: ['Režimas', 'Pamainoje', 'Pamainą pradedate ir baigiate mygtuku. Įeinančius skambučius vis tiek įrašo.',
    'Visada įjungta', 'Paslauga lieka priekiniame plane ir įrašo skambučius neatidariusi pamainos. Galite pristabdyti bet kada.',
    'Po perkrovimo vėl paleidžiama pati, kol jos nesustabdysite.', 'Visada įjungta, pristabdyta',
    'Pristabdyti', 'Tęsti'],
  lv: ['Režīms', 'Maiņā', 'Jūs sākat un beidzat maiņu ar pogu. Ienākošie zvani tiek ierakstīti jebkurā gadījumā.',
    'Vienmēr ieslēgts', 'Pakalpojums paliek priekšplānā un ieraksta zvanus, neatverot maiņu. Varat to apturēt jebkurā laikā.',
    'Pēc pārstartēšanas tas sākas pats, līdz jūs to apturat.', 'Vienmēr ieslēgts, apturēts',
    'Apturēt', 'Atsākt'],
  nb: ['Modus', 'Per vakt', 'Du starter og stopper vakten med knappen. Innkommende anrop tas opp likevel.',
    'Alltid på', 'Tjenesten blir i forgrunnen og tar opp anrop uten å starte en vakt. Du kan sette den på pause når du vil.',
    'Starter av seg selv etter en omstart, til du setter den på pause.', 'Alltid på, pauset',
    'Sett på pause', 'Fortsett'],
  nl: ['Modus', 'Per dienst', 'Je start en stopt de dienst met de knop. Inkomende gesprekken worden toch opgenomen.',
    'Altijd aan', 'De dienst blijft op de voorgrond en neemt gesprekken op zonder een dienst te starten. Je kunt hem pauzeren wanneer je wilt.',
    'Start na een herstart vanzelf opnieuw, tot je hem pauzeert.', 'Altijd aan, gepauzeerd',
    'Pauzeren', 'Hervatten'],
  pl: ['Tryb', 'Na zmianie', 'Uruchamiasz i kończysz zmianę przyciskiem. Połączenia przychodzące i tak są nagrywane.',
    'Zawsze włączone', 'Usługa pozostaje na pierwszym planie i nagrywa połączenia bez otwierania zmiany. Możesz ją wstrzymać, kiedy chcesz.',
    'Po restarcie uruchamia się sama, dopóki jej nie wstrzymasz.', 'Zawsze włączone, wstrzymane',
    'Wstrzymaj', 'Wznów'],
  pt: ['Modo', 'Por turno', 'Inicias e paras o turno com o botão. As chamadas recebidas são registadas na mesma.',
    'Sempre ativo', 'O serviço fica em primeiro plano e registra chamadas sem abrir um turno. Podes pausá-lo quando quiseres.',
    'Volta a arrancar sozinho após um reinício, até o colocares em pausa.', 'Sempre ativo, em pausa',
    'Pausar', 'Retomar'],
  ro: ['Mod', 'În tură', 'Pornești și oprești tura cu butonul. Apelurile primite se înregistrează oricum.',
    'Mereu activ', 'Serviciul rămâne în prim-plan și înregistrează apeluri fără a deschide o tură. Îl poți pune pe pauză când vrei.',
    'Repornește singur după o repornire, până îl pui pe pauză.', 'Mereu activ, pe pauză',
    'Pauză', 'Reia'],
  ru: ['Режим', 'В смене', 'Смену запускаешь и останавливаешь кнопкой. Входящие звонки записываются в любом случае.',
    'Всегда включено', 'Служба остаётся на переднем плане и записывает звонки, не открывая смену. Её можно поставить на паузу в любой момент.',
    'После перезагрузки запускается сама, пока её не поставишь на паузу.', 'Всегда включено, на паузе',
    'Пауза', 'Продолжить'],
  sk: ['Režim', 'Na zmene', 'Zmenu spustíš a ukončíš tlačidlom. Prichádzajúce hovory sa nahrávajú aj tak.',
    'Vždy zapnuté', 'Služba zostáva v popredí a nahráva hovory bez otvorenia zmeny. Môžeš ju kedykoľvek pozastaviť.',
    'Po reštarte sa spustí sama, kým ju nepozastavíš.', 'Vždy zapnuté, pozastavené',
    'Pozastaviť', 'Pokračovať'],
  sl: ['Način', 'Na izmeni', 'Izmeno začneš in končaš z gumbom. Dohodni klici se posnamejo vseeno.',
    'Vedno vklopljeno', 'Storitev ostane v ospredju in snema klice, ne da bi odprla izmeno. Lahko jo kadar koli začasno ustaviš.',
    'Po ponovnem zagonu se zažene sama, dokler je ne ustaviš.', 'Vedno vklopljeno, ustavljeno',
    'Začasno ustavi', 'Nadaljuj'],
  sr: ['Режим', 'У смени', 'Смену покрећеш и заустављаш дугметом. Долазни позиви се снимају свеједно.',
    'Увек укључено', 'Услуга остаје у првом плану и снима позиве без отварања смене. Можеш је паузирати кад год желиш.',
    'После поновног покретања сама се покреће док је не паузираш.', 'Увек укључено, паузирано',
    'Паузирај', 'Настави'],
  sv: ['Läge', 'Per pass', 'Du startar och stoppar passet med knappen. Inkommande samtal spelas in ändå.',
    'Alltid på', 'Tjänsten ligger kvar i förgrunden och spelar in samtal utan att starta ett pass. Du kan pausa den när du vill.',
    'Startar av sig själv efter en omstart, tills du pausar den.', 'Alltid på, pausad',
    'Pausa', 'Återuppta'],
  th: ['โหมด', 'ตามกะ', 'คุณเริ่มและจบกะด้วยปุ่ม สายเรียกเข้าจะถูกบันทึกอยู่ดี',
    'เปิดตลอด', 'บริการอยู่ในเบื้องหน้าและบันทึกสายโดยไม่ต้องเปิดกะ หยุดชั่วคราวได้ทุกเมื่อ',
    'เริ่มเองอีกครั้งหลังรีสตาร์ท จนกว่าคุณจะหยุดชั่วคราว', 'เปิดตลอด หยุดชั่วคราว',
    'หยุดชั่วคราว', 'ทำต่อ'],
  tr: ['Mod', 'Vardiyada', 'Vardiyayı düğmeyle başlatıp durdurursun. Gelen aramalar yine de kaydedilir.',
    'Her zaman açık', 'Hizmet ön planda kalır ve vardiya açmadan aramaları kaydeder. İstediğin zaman duraklatabilirsin.',
    'Yeniden başlatmadan sonra sen duraklatana kadar kendiliğinden başlar.', 'Her zaman açık, duraklatıldı',
    'Duraklat', 'Devam et'],
  uk: ['Режим', 'У зміні', 'Зміну запускаєш і зупиняєш кнопкою. Вхідні дзвінки записуються все одно.',
    'Завжди увімкнено', 'Служба залишається на передньому плані й записує дзвінки, не відкриваючи зміну. Її можна поставити на паузу будь-коли.',
    'Після перезавантаження запускається сама, доки її не поставиш на паузу.', 'Завжди увімкнено, на паузі',
    'Пауза', 'Продовжити'],
  vi: ['Chế độ', 'Theo ca', 'Bạn bắt đầu và kết thúc ca bằng nút. Cuộc gọi đến vẫn được ghi.',
    'Luôn bật', 'Dịch vụ vẫn ở nền trước và ghi cuộc gọi mà không cần mở ca. Bạn có thể tạm dừng bất cứ lúc nào.',
    'Tự khởi động lại sau khi khởi động máy, cho đến khi bạn tạm dừng.', 'Luôn bật, đã tạm dừng',
    'Tạm dừng', 'Tiếp tục'],
  'zh-rCN': ['模式', '按班次', '用按钮开始和结束班次。来电仍会被录音。',
    '始终开启', '服务保持在前台，无需开启班次即可录制通话。你可以随时暂停。',
    '重启后会自动恢复，直到你暂停它。', '始终开启，已暂停',
    '暂停', '继续'],
};

const KEYS = [
  'mode_section_title', 'mode_shift_title', 'mode_shift_body', 'mode_always_title',
  'mode_always_body', 'mode_boot_hint', 'mode_paused', 'mode_pause', 'mode_resume',
];

const esc = (v) => v
  .replace(/&/g, '&amp;')
  .replace(/</g, '&lt;')
  .replace(/>/g, '&gt;')
  .replace(/'/g, "\\'");

let written = 0;
const skipped = [];
for (const [locale, values] of Object.entries(T)) {
  const file = path.join(RES, `values-${locale}`, 'strings.xml');
  if (!fs.existsSync(file)) { skipped.push(locale); continue; }
  if (values.length !== KEYS.length) { skipped.push(locale + '(righe ' + values.length + ')'); continue; }
  let text = fs.readFileSync(file, 'utf8');
  if (text.includes('name="mode_section_title"')) { skipped.push(locale + '(presente)'); continue; }
  const anchor = text.match(/\s*<string name="pin_required_body">[\s\S]*?<\/string>/);
  if (!anchor) { skipped.push(locale + '(senza pin_required_body)'); continue; }
  const block = KEYS.map((key, i) => `    <string name="${key}">${esc(values[i])}</string>`).join('\n');
  text = text.replace(anchor[0], anchor[0] + '\n' + block);
  fs.writeFileSync(file, text, 'utf8');
  written += 1;
}
console.log('locale scritte:', written, '| saltate:', skipped.length ? skipped.join(', ') : 'nessuna');
