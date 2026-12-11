// Traduzioni del filtro "Solo non letti" nel lettore WhatsApp.

const fs = require('fs');
const path = require('path');

const RES = path.join(__dirname, '..', 'app', 'src', 'main', 'res');

const K = [
  'messages_unread_only',
  'messages_unread_badge',
  'messages_unread_empty_title',
  'messages_unread_empty_hint',
];

const T = {
  it: [
    'Solo non letti', 'Non letto', 'Nessun messaggio non letto',
    'Apri un messaggio per segnarlo come letto: qui restano solo quelli che non hai ancora letto.',
  ],
  en: [
    'Unread only', 'Unread', 'No unread messages',
    'Open a message to mark it as read: only the messages you have not read yet stay here.',
  ],
  de: [
    'Nur ungelesen', 'Ungelesen', 'Keine ungelesenen Nachrichten',
    'Öffne eine Nachricht, um sie als gelesen zu markieren: hier bleiben nur die noch ungelesenen.',
  ],
  fr: [
    'Non lus seulement', 'Non lu', 'Aucun message non lu',
    'Ouvrez un message pour le marquer comme lu : seuls ceux que vous n’avez pas encore lus restent ici.',
  ],
  es: [
    'Solo no leídos', 'No leído', 'Ningún mensaje no leído',
    'Abre un mensaje para marcarlo como leído: aquí solo quedan los que aún no has leído.',
  ],
  pt: [
    'Apenas não lidos', 'Não lido', 'Nenhuma mensagem não lida',
    'Abra uma mensagem para a marcar como lida: aqui ficam apenas as que ainda não leu.',
  ],
  nl: [
    'Alleen ongelezen', 'Ongelezen', 'Geen ongelezen berichten',
    'Open een bericht om het als gelezen te markeren: hier blijven alleen berichten die je nog niet hebt gelezen.',
  ],
  da: [
    'Kun ulæste', 'Ulæst', 'Ingen ulæste beskeder',
    'Åbn en besked for at markere den som læst: her bliver kun dem, du endnu ikke har læst.',
  ],
  sv: [
    'Endast olästa', 'Oläst', 'Inga olästa meddelanden',
    'Öppna ett meddelande för att markera det som läst: här finns bara de du ännu inte har läst.',
  ],
  nb: [
    'Kun uleste', 'Ulest', 'Ingen uleste meldinger',
    'Åpne en melding for å merke den som lest: her blir bare de du ennå ikke har lest.',
  ],
  fi: [
    'Vain lukemattomat', 'Lukematon', 'Ei lukemattomia viestejä',
    'Avaa viesti merkitäksesi sen luetuksi: täällä näkyvät vain vielä lukemattomat.',
  ],
  et: [
    'Ainult lugemata', 'Lugemata', 'Lugemata sõnumeid pole',
    'Ava sõnum, et see loetuks märkida: siia jäävad ainult veel lugemata sõnumid.',
  ],
  pl: [
    'Tylko nieprzeczytane', 'Nieprzeczytane', 'Brak nieprzeczytanych wiadomości',
    'Otwórz wiadomość, aby oznaczyć ją jako przeczytaną: zostaną tu tylko te, których jeszcze nie przeczytałeś.',
  ],
  cs: [
    'Pouze nepřečtené', 'Nepřečtené', 'Žádné nepřečtené zprávy',
    'Otevřete zprávu a označte ji jako přečtenou: zůstanou zde jen ty, které jste ještě neotevřeli.',
  ],
  sk: [
    'Iba neprečítané', 'Neprečítané', 'Žiadne neprečítané správy',
    'Otvorte správu a označte ju ako prečítanú: zostanú tu len tie, ktoré ste ešte neotvorili.',
  ],
  sl: [
    'Samo neprebrano', 'Neprebrano', 'Ni neprebranih sporočil',
    'Odprite sporočilo in ga označite kot prebrano: tu ostanejo le še neprebrana.',
  ],
  hr: [
    'Samo nepročitano', 'Nepročitano', 'Nema nepročitanih poruka',
    'Otvorite poruku da je označite kao pročitanu: ovdje ostaju samo još nepročitane.',
  ],
  ro: [
    'Doar necitite', 'Necitit', 'Niciun mesaj necitit',
    'Deschide un mesaj pentru a-l marca drept citit: aici rămân doar cele pe care nu le-ai citit încă.',
  ],
  hu: [
    'Csak olvasatlan', 'Olvasatlan', 'Nincs olvasatlan üzenet',
    'Nyiss meg egy üzenetet az olvasottként jelöléshez: itt csak az olvasatlanok maradnak.',
  ],
  el: [
    'Μόνο μη αναγνωσμένα', 'Μη αναγνωσμένο', 'Κανένα μη αναγνωσμένο μήνυμα',
    'Άνοιξε ένα μήνυμα για να το σημειώσεις ως αναγνωσμένο: εδώ μένουν μόνο όσα δεν έχεις διαβάσει ακόμη.',
  ],
  bg: [
    'Само непрочетени', 'Непрочетено', 'Няма непрочетени съобщения',
    'Отворете съобщение, за да го отбележите като прочетено: тук остават само непрочетените.',
  ],
  ru: [
    'Только непрочитанные', 'Непрочитано', 'Нет непрочитанных сообщений',
    'Откройте сообщение, чтобы отметить его прочитанным: здесь останутся только непрочитанные.',
  ],
  uk: [
    'Лише непрочитані', 'Непрочитане', 'Немає непрочитаних повідомлень',
    'Відкрийте повідомлення, щоб позначити його прочитаним: тут залишаться лише непрочитані.',
  ],
  sr: [
    'Само непрочитано', 'Непрочитано', 'Нема непрочитаних порука',
    'Отворите поруку да је означите као прочитану: овде остају само још непрочитане.',
  ],
  tr: [
    'Yalnızca okunmamış', 'Okunmadı', 'Okunmamış mesaj yok',
    'Okundu olarak işaretlemek için bir mesaj açın: burada yalnızca henüz okumadıklarınız kalır.',
  ],
  ar: [
    'غير المقروءة فقط', 'غير مقروء', 'لا توجد رسائل غير مقروءة',
    'افتح رسالة لوضع علامة مقروءة عليها: تبقى هنا الرسائل التي لم تقرأها بعد فقط.',
  ],
  he: [
    'רק שלא נקראו', 'לא נקרא', 'אין הודעות שלא נקראו',
    'פתח הודעה כדי לסמן אותה כנקראה: כאן נשארות רק ההודעות שעוד לא קראת.',
  ],
  hi: [
    'केवल अपठित', 'अपठित', 'कोई अपठित संदेश नहीं',
    'संदेश को पढ़ा हुआ चिह्नित करने के लिए उसे खोलें: यहाँ केवल वे संदेश रहते हैं जिन्हें आपने अभी तक नहीं पढ़ा।',
  ],
  th: [
    'เฉพาะที่ยังไม่อ่าน', 'ยังไม่อ่าน', 'ไม่มีข้อความที่ยังไม่อ่าน',
    'เปิดข้อความเพื่อทำเครื่องหมายว่าอ่านแล้ว: ที่นี่จะเหลือเฉพาะข้อความที่คุณยังไม่ได้อ่าน',
  ],
  vi: [
    'Chỉ chưa đọc', 'Chưa đọc', 'Không có tin nhắn chưa đọc',
    'Mở một tin nhắn để đánh dấu là đã đọc: ở đây chỉ còn những tin nhắn bạn chưa đọc.',
  ],
  id: [
    'Hanya belum dibaca', 'Belum dibaca', 'Tidak ada pesan yang belum dibaca',
    'Buka pesan untuk menandainya sudah dibaca: di sini hanya tersisa pesan yang belum Anda baca.',
  ],
  ja: [
    '未読のみ', '未読', '未読メッセージはありません',
    'メッセージを開くと既読になります。ここにはまだ読んでいないメッセージだけが残ります。',
  ],
  ko: [
    '읽지 않음만', '읽지 않음', '읽지 않은 메시지가 없습니다',
    '메시지를 열면 읽음으로 표시됩니다. 여기에는 아직 읽지 않은 메시지만 남습니다.',
  ],
  'zh-rCN': [
    '仅未读', '未读', '没有未读消息',
    '打开消息即可标记为已读：这里只保留尚未阅读的消息。',
  ],
  lt: [
    'Tik neskaityti', 'Neskaityta', 'Nėra neskaitytų žinučių',
    'Atidarykite žinutę, kad pažymėtumėte ją skaityta: čia liks tik dar neskaitytos.',
  ],
  lv: [
    'Tikai nelasītie', 'Nelasīts', 'Nav nelasītu ziņu',
    'Atveriet ziņu, lai atzīmētu to kā lasītu: šeit paliks tikai vēl nelasītās.',
  ],
};

const esc = (v) => v
  .replace(/&/g, '&amp;')
  .replace(/</g, '&lt;')
  .replace(/>/g, '&gt;')
  .replace(/'/g, "\\'");

let written = 0;
const skipped = [];
for (const [locale, values] of Object.entries(T)) {
  if (values.length !== K.length) {
    throw new Error(`${locale}: ${values.length} valori per ${K.length} chiavi`);
  }
  const dir = locale === 'it' ? path.join(RES, 'values') : path.join(RES, `values-${locale}`);
  const file = path.join(dir, 'strings.xml');
  if (!fs.existsSync(file)) { skipped.push(locale + '(file assente)'); continue; }
  let text = fs.readFileSync(file, 'utf8');
  if (text.includes('name="messages_unread_only"')) { skipped.push(locale + '(presente)'); continue; }
  const anchor = text.match(/\s*<string name="messages_media_only">[\s\S]*?<\/string>/);
  if (!anchor) { skipped.push(locale + '(senza ancora)'); continue; }
  const block = anchor[0] + '\n' + K.map((key, i) => `    <string name="${key}">${esc(values[i])}</string>`).join('\n');
  text = text.replace(anchor[0], block);
  fs.writeFileSync(file, text, 'utf8');
  written += 1;
}

console.log('locale scritte:', written, '| saltate:', skipped.length ? skipped.join(', ') : 'nessuna');