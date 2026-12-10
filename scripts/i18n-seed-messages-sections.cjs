// Traduzioni delle stringhe del registro diviso per categoria e del lettore WhatsApp completo.

const fs = require('fs');
const path = require('path');

const RES = path.join(__dirname, '..', 'app', 'src', 'main', 'res');

const K = [
  'messages_calls_section',
  'messages_ambient_section',
  'messages_live_section',
  'messages_ambient_row_title',
  'messages_live_row_title',
  'messages_calls_empty_title',
  'messages_calls_empty_hint',
  'messages_search_hint',
  'messages_sort_newest',
  'messages_sort_oldest',
  'messages_sort_busiest',
  'messages_results',
  'messages_detail_title',
  'messages_detail_copy',
  'messages_detail_copied',
  'messages_detail_no_body',
  'messages_detail_open_media',
  'messages_kind_text',
];

const T = {
  it: [
    'Chiamate (%1$d)', 'Registrazioni ambientali (%1$d)', 'Sessioni libere (%1$d)',
    'Registrazione ambientale', 'Sessione libera', 'Nessun audio chiamata registrato',
    'Le chiamate e le registrazioni audio del turno appaiono qui: le chiamate nei contatti, le ambientali e le sessioni libere nelle loro sezioni.',
    'Cerca nel testo o nel contatto', 'Più recenti', 'Più vecchi', 'Thread con più messaggi',
    '%1$d risultati', 'Messaggio', 'Copia testo', 'Testo copiato', 'Nessun testo: solo allegato',
    'Apri media', 'Testo',
  ],
  en: [
    'Calls (%1$d)', 'Ambient recordings (%1$d)', 'Free sessions (%1$d)',
    'Ambient recording', 'Free session', 'No call audio recorded',
    'Calls and shift audio recordings appear here: calls under contacts, ambient recordings and free sessions in their own sections.',
    'Search text or contact', 'Newest first', 'Oldest first', 'Thread with most messages',
    '%1$d results', 'Message', 'Copy text', 'Text copied', 'No text: attachment only',
    'Open media', 'Text',
  ],
  de: [
    'Anrufe (%1$d)', 'Umgebungsaufnahmen (%1$d)', 'Freie Sitzungen (%1$d)',
    'Umgebungsaufnahme', 'Freie Sitzung', 'Keine Anrufaufnahme vorhanden',
    'Anrufe und Audioaufnahmen der Schicht erscheinen hier: Anrufe bei den Kontakten, Umgebungsaufnahmen und freie Sitzungen in eigenen Bereichen.',
    'Text oder Kontakt suchen', 'Neueste zuerst', 'Älteste zuerst', 'Thread mit den meisten Nachrichten',
    '%1$d Ergebnisse', 'Nachricht', 'Text kopieren', 'Text kopiert', 'Kein Text: nur Anhang',
    'Medium öffnen', 'Text',
  ],
  fr: [
    'Appels (%1$d)', 'Enregistrements d’ambiance (%1$d)', 'Sessions libres (%1$d)',
    'Enregistrement d’ambiance', 'Session libre', 'Aucun audio d’appel enregistré',
    'Les appels et les enregistrements audio du service apparaissent ici : les appels par contact, l’ambiance et les sessions libres dans leurs sections.',
    'Rechercher un texte ou un contact', 'Plus récents', 'Plus anciens', 'Fil avec le plus de messages',
    '%1$d résultats', 'Message', 'Copier le texte', 'Texte copié', 'Pas de texte : pièce jointe seule',
    'Ouvrir le média', 'Texte',
  ],
  es: [
    'Llamadas (%1$d)', 'Grabaciones ambientales (%1$d)', 'Sesiones libres (%1$d)',
    'Grabación ambiental', 'Sesión libre', 'Ningún audio de llamada grabado',
    'Las llamadas y las grabaciones de audio del turno aparecen aquí: las llamadas por contacto, las ambientales y las sesiones libres en sus secciones.',
    'Buscar texto o contacto', 'Más recientes', 'Más antiguos', 'Hilo con más mensajes',
    '%1$d resultados', 'Mensaje', 'Copiar texto', 'Texto copiado', 'Sin texto: solo adjunto',
    'Abrir medio', 'Texto',
  ],
  pt: [
    'Chamadas (%1$d)', 'Gravações ambientais (%1$d)', 'Sessões livres (%1$d)',
    'Gravação ambiental', 'Sessão livre', 'Nenhum áudio de chamada gravado',
    'As chamadas e as gravações de áudio do turno aparecem aqui: as chamadas por contacto, as ambientais e as sessões livres nas suas secções.',
    'Procurar texto ou contacto', 'Mais recentes', 'Mais antigos', 'Conversa com mais mensagens',
    '%1$d resultados', 'Mensagem', 'Copiar texto', 'Texto copiado', 'Sem texto: apenas anexo',
    'Abrir multimédia', 'Texto',
  ],
  nl: [
    'Oproepen (%1$d)', 'Omgevingsopnames (%1$d)', 'Vrije sessies (%1$d)',
    'Omgevingsopname', 'Vrije sessie', 'Geen oproepaudio opgenomen',
    'Oproepen en audio-opnames van de dienst staan hier: oproepen bij contacten, omgevingsopnames en vrije sessies in eigen secties.',
    'Zoek in tekst of contact', 'Nieuwste', 'Oudste', 'Thread met meeste berichten',
    '%1$d resultaten', 'Bericht', 'Tekst kopiëren', 'Tekst gekopieerd', 'Geen tekst: alleen bijlage',
    'Media openen', 'Tekst',
  ],
  da: [
    'Opkald (%1$d)', 'Omgivelsesoptagelser (%1$d)', 'Frie sessioner (%1$d)',
    'Omgivelsesoptagelse', 'Fri session', 'Ingen opkaldslyd optaget',
    'Opkald og lydoptagelser fra vagten vises her: opkald under kontakter, omgivelsesoptagelser og frie sessioner i egne afsnit.',
    'Søg i tekst eller kontakt', 'Nyeste', 'Ældste', 'Tråd med flest beskeder',
    '%1$d resultater', 'Besked', 'Kopiér tekst', 'Tekst kopieret', 'Ingen tekst: kun vedhæftning',
    'Åbn medie', 'Tekst',
  ],
  sv: [
    'Samtal (%1$d)', 'Omgivningsinspelningar (%1$d)', 'Fria sessioner (%1$d)',
    'Omgivningsinspelning', 'Fri session', 'Ingen samtalsljud inspelat',
    'Här visas samtal och ljudinspelningar från skiftet: samtal under kontakter, omgivningsinspelningar och fria sessioner i egna avsnitt.',
    'Sök i text eller kontakt', 'Nyaste först', 'Äldsta först', 'Tråd med flest meddelanden',
    '%1$d resultat', 'Meddelande', 'Kopiera text', 'Text kopierad', 'Ingen text: bara bilaga',
    'Öppna media', 'Text',
  ],
  nb: [
    'Samtaler (%1$d)', 'Omgivelsesopptak (%1$d)', 'Frie økter (%1$d)',
    'Omgivelsesopptak', 'Fri økt', 'Ingen samtaleaudio tatt opp',
    'Her vises samtaler og lydopptak fra vakten: samtaler under kontakter, omgivelsesopptak og frie økter i egne seksjoner.',
    'Søk i tekst eller kontakt', 'Nyeste', 'Eldste', 'Tråd med flest meldinger',
    '%1$d resultater', 'Melding', 'Kopier tekst', 'Tekst kopiert', 'Ingen tekst: bare vedlegg',
    'Åpne media', 'Tekst',
  ],
  fi: [
    'Puhelut (%1$d)', 'Ympäristötallenteet (%1$d)', 'Vapaat istunnot (%1$d)',
    'Ympäristötallenne', 'Vapaa istunto', 'Puhelun ääntä ei tallennettu',
    'Tässä näkyvät vuoron puhelut ja äänitallenteet: puhelut kontaktien alla, ympäristötallenteet ja vapaat istunnot omissa osioissaan.',
    'Hae tekstistä tai kontaktista', 'Uusimmat', 'Vanhimmat', 'Eniten viestejä sisältävä ketju',
    '%1$d tulosta', 'Viesti', 'Kopioi teksti', 'Teksti kopioitu', 'Ei tekstiä: vain liite',
    'Avaa media', 'Teksti',
  ],
  et: [
    'Kõned (%1$d)', 'Ümbruse salvestused (%1$d)', 'Vabad seansid (%1$d)',
    'Ümbruse salvestus', 'Vaba seanss', 'Kõneheli pole salvestatud',
    'Siin kuvatakse vahetuse kõned ja helisalvestused: kõned kontaktide all, ümbruse salvestused ja vabad seansid eraldi jaotistes.',
    'Otsi tekstist või kontaktist', 'Uusimad', 'Vanimad', 'Kõige rohkem sõnumeid sisaldav vestlus',
    '%1$d tulemust', 'Sõnum', 'Kopeeri tekst', 'Tekst kopeeritud', 'Teksti pole: ainult manus',
    'Ava meedia', 'Tekst',
  ],
  pl: [
    'Połączenia (%1$d)', 'Nagrania otoczenia (%1$d)', 'Wolne sesje (%1$d)',
    'Nagranie otoczenia', 'Wolna sesja', 'Brak nagranego dźwięku połączenia',
    'Tutaj są połączenia i nagrania audio zmiany: połączenia przy kontaktach, nagrania otoczenia i wolne sesje w osobnych sekcjach.',
    'Szukaj w tekście lub kontakcie', 'Najnowsze', 'Najstarsze', 'Wątek z największą liczbą wiadomości',
    '%1$d wyników', 'Wiadomość', 'Kopiuj tekst', 'Tekst skopiowany', 'Brak tekstu: tylko załącznik',
    'Otwórz multimedia', 'Tekst',
  ],
  cs: [
    'Hovory (%1$d)', 'Nahrávky okolí (%1$d)', 'Volné relace (%1$d)',
    'Nahrávka okolí', 'Volná relace', 'Žádný zaznamenaný zvuk hovoru',
    'Zde se zobrazují hovory a zvukové nahrávky směny: hovory u kontaktů, nahrávky okolí a volné relace ve vlastních sekcích.',
    'Hledat v textu nebo kontaktu', 'Nejnovější', 'Nejstarší', 'Vlákno s nejvíce zprávami',
    '%1$d výsledků', 'Zpráva', 'Kopírovat text', 'Text zkopírován', 'Žádný text: jen příloha',
    'Otevřít médium', 'Text',
  ],
  sk: [
    'Hovory (%1$d)', 'Nahrávky okolia (%1$d)', 'Voľné relácie (%1$d)',
    'Nahrávka okolia', 'Voľná relácia', 'Žiadny zaznamenaný zvuk hovoru',
    'Tu sa zobrazujú hovory a zvukové nahrávky zmeny: hovory pri kontaktoch, nahrávky okolia a voľné relácie vo vlastných sekciách.',
    'Hľadať v texte alebo kontakte', 'Najnovšie', 'Najstaršie', 'Vlákno s najviac správami',
    '%1$d výsledkov', 'Správa', 'Kopírovať text', 'Text skopírovaný', 'Žiadny text: iba príloha',
    'Otvoriť médium', 'Text',
  ],
  sl: [
    'Klici (%1$d)', 'Posnetki okolice (%1$d)', 'Proste seje (%1$d)',
    'Posnetek okolice', 'Prosta seja', 'Ni posnetega zvoka klica',
    'Tu so prikazani klici in zvočni posnetki izmene: klici pri stikih, posnetki okolice in proste seje v svojih razdelkih.',
    'Iskanje po besedilu ali stiku', 'Novejši', 'Starejši', 'Nit z največ sporočili',
    '%1$d rezultatov', 'Sporočilo', 'Kopiraj besedilo', 'Besedilo kopirano', 'Ni besedila: samo priloga',
    'Odpri medij', 'Besedilo',
  ],
  hr: [
    'Pozivi (%1$d)', 'Snimke okoline (%1$d)', 'Slobodne sesije (%1$d)',
    'Snimka okoline', 'Slobodna sesija', 'Nema snimljenog zvuka poziva',
    'Ovdje se prikazuju pozivi i audio snimke smjene: pozivi po kontaktu, snimke okoline i slobodne sesije u vlastitim odjeljcima.',
    'Traži u tekstu ili kontaktu', 'Najnovije', 'Najstarije', 'Nit s najviše poruka',
    '%1$d rezultata', 'Poruka', 'Kopiraj tekst', 'Tekst kopiran', 'Nema teksta: samo privitak',
    'Otvori medij', 'Tekst',
  ],
  ro: [
    'Apeluri (%1$d)', 'Înregistrări de ambient (%1$d)', 'Sesiuni libere (%1$d)',
    'Înregistrare de ambient', 'Sesiune liberă', 'Niciun audio de apel înregistrat',
    'Aici apar apelurile și înregistrările audio din tură: apelurile la contacte, înregistrările de ambient și sesiunile libere în secțiuni proprii.',
    'Caută în text sau contact', 'Cele mai noi', 'Cele mai vechi', 'Firul cu cele mai multe mesaje',
    '%1$d rezultate', 'Mesaj', 'Copiază textul', 'Text copiat', 'Fără text: doar atașament',
    'Deschide media', 'Text',
  ],
  hu: [
    'Hívások (%1$d)', 'Környezeti felvételek (%1$d)', 'Szabad munkamenetek (%1$d)',
    'Környezeti felvétel', 'Szabad munkamenet', 'Nincs rögzített hívásaudio',
    'Itt jelennek meg a műszak hívásai és hangfelvételei: a hívások a névjegyeknél, a környezeti felvételek és a szabad munkamenetek saját szakaszban.',
    'Keresés szövegben vagy névjegyben', 'Legújabbak', 'Legrégebbiek', 'Legtöbb üzenetet tartalmazó szál',
    '%1$d találat', 'Üzenet', 'Szöveg másolása', 'Szöveg másolva', 'Nincs szöveg: csak melléklet',
    'Média megnyitása', 'Szöveg',
  ],
  el: [
    'Κλήσεις (%1$d)', 'Ηχογραφήσεις περιβάλλοντος (%1$d)', 'Ελεύθερες συνεδρίες (%1$d)',
    'Ηχογράφηση περιβάλλοντος', 'Ελεύθερη συνεδρία', 'Δεν υπάρχει ηχογράφηση κλήσης',
    'Εδώ εμφανίζονται οι κλήσεις και οι ηχογραφήσεις της βάρδιας: οι κλήσεις ανά επαφή, οι ηχογραφήσεις περιβάλλοντος και οι ελεύθερες συνεδρίες σε δικές τους ενότητες.',
    'Αναζήτηση σε κείμενο ή επαφή', 'Νεότερα πρώτα', 'Παλαιότερα πρώτα', 'Νήμα με τα περισσότερα μηνύματα',
    '%1$d αποτελέσματα', 'Μήνυμα', 'Αντιγραφή κειμένου', 'Το κείμενο αντιγράφηκε', 'Χωρίς κείμενο: μόνο συνημμένο',
    'Άνοιγμα μέσου', 'Κείμενο',
  ],
  bg: [
    'Обаждания (%1$d)', 'Записи от околната среда (%1$d)', 'Свободни сесии (%1$d)',
    'Запис от околната среда', 'Свободна сесия', 'Няма записан звук от обаждане',
    'Тук се показват обажданията и аудиозаписите от смяната: обажданията по контакти, записите от околната среда и свободните сесии в отделни секции.',
    'Търси в текста или контакта', 'Най-нови', 'Най-стари', 'Тема с най-много съобщения',
    '%1$d резултата', 'Съобщение', 'Копирай текста', 'Текстът е копиран', 'Няма текст: само прикачен файл',
    'Отвори медия', 'Текст',
  ],
  ru: [
    'Звонки (%1$d)', 'Записи окружения (%1$d)', 'Свободные сессии (%1$d)',
    'Запись окружения', 'Свободная сессия', 'Нет записанного звука звонка',
    'Здесь видны звонки и аудиозаписи смены: звонки у контактов, записи окружения и свободные сессии в своих разделах.',
    'Поиск по тексту или контакту', 'Сначала новые', 'Сначала старые', 'Переписка с наибольшим числом сообщений',
    '%1$d результатов', 'Сообщение', 'Копировать текст', 'Текст скопирован', 'Нет текста: только вложение',
    'Открыть медиа', 'Текст',
  ],
  uk: [
    'Дзвінки (%1$d)', 'Записи оточення (%1$d)', 'Вільні сесії (%1$d)',
    'Запис оточення', 'Вільна сесія', 'Немає записаного звуку дзвінка',
    'Тут видно дзвінки та аудіозаписи зміни: дзвінки біля контактів, записи оточення та вільні сесії в окремих розділах.',
    'Пошук у тексті або контакті', 'Спочатку нові', 'Спочатку старі', 'Листування з найбільшою кількістю повідомлень',
    '%1$d результатів', 'Повідомлення', 'Копіювати текст', 'Текст скопійовано', 'Немає тексту: лише вкладення',
    'Відкрити медіа', 'Текст',
  ],
  sr: [
    'Позиви (%1$d)', 'Снимци окружења (%1$d)', 'Слободне сесије (%1$d)',
    'Снимак окружења', 'Слободна сесија', 'Нема снимљеног звука позива',
    'Овде се приказују позиви и аудио снимци смене: позиви код контаката, снимци окружења и слободне сесије у засебним одељцима.',
    'Тражи у тексту или контакту', 'Најновије', 'Најстарије', 'Ниска са највише порука',
    '%1$d резултата', 'Порука', 'Копирај текст', 'Текст је копиран', 'Нема текста: само прилог',
    'Отвори медиј', 'Текст',
  ],
  tr: [
    'Aramalar (%1$d)', 'Ortam kayıtları (%1$d)', 'Serbest oturumlar (%1$d)',
    'Ortam kaydı', 'Serbest oturum', 'Kayıtlı arama sesi yok',
    'Vardiyanın aramaları ve ses kayıtları burada: aramalar kişilerin altında, ortam kayıtları ve serbest oturumlar kendi bölümlerinde.',
    'Metin veya kişi ara', 'En yeni', 'En eski', 'En çok mesajlı konu',
    '%1$d sonuç', 'Mesaj', 'Metni kopyala', 'Metin kopyalandı', 'Metin yok: yalnızca ek',
    'Medyayı aç', 'Metin',
  ],
  ar: [
    'الاتصالات (%1$d)', 'التسجيلات المحيطة (%1$d)', 'الجلسات الحرة (%1$d)',
    'تسجيل محيط', 'جلسة حرة', 'لا يوجد صوت اتصال مسجل',
    'تظهر هنا الاتصالات وتسجيلات الصوت للوردية: الاتصالات مع جهات الاتصال، والتسجيلات المحيطة والجلسات الحرة في أقسامها.',
    'ابحث في النص أو جهة الاتصال', 'الأحدث أولاً', 'الأقدم أولاً', 'المحادثة الأكثر رسائل',
    '%1$d نتيجة', 'رسالة', 'نسخ النص', 'تم نسخ النص', 'لا يوجد نص: مرفق فقط',
    'فتح الوسائط', 'نص',
  ],
  he: [
    'שיחות (%1$d)', 'הקלטות סביבה (%1$d)', 'הפעלות חופשיות (%1$d)',
    'הקלטת סביבה', 'הפעלה חופשית', 'לא הוקלט שמע שיחה',
    'כאן מוצגים השיחות וההקלטות של המשמרת: שיחות לפי איש קשר, הקלטות סביבה והפעלות חופשיות במקטעים נפרדים.',
    'חיפוש בטקסט או באיש קשר', 'החדשים ביותר', 'הישנים ביותר', 'שרשור עם הכי הרבה הודעות',
    '%1$d תוצאות', 'הודעה', 'העתק טקסט', 'הטקסט הועתק', 'אין טקסט: קובץ מצורף בלבד',
    'פתח מדיה', 'טקסט',
  ],
  hi: [
    'कॉल (%1$d)', 'परिवेश रिकॉर्डिंग (%1$d)', 'मुक्त सत्र (%1$d)',
    'परिवेश रिकॉर्डिंग', 'मुक्त सत्र', 'कोई कॉल ऑडियो रिकॉर्ड नहीं',
    'यहाँ शिफ्ट की कॉल और ऑडियो रिकॉर्डिंग दिखती हैं: कॉल संपर्कों के अंतर्गत, परिवेश रिकॉर्डिंग और मुक्त सत्र अपने अलग हिस्सों में।',
    'टेक्स्ट या संपर्क खोजें', 'नवीनतम', 'पुराने', 'सबसे अधिक संदेश वाला थ्रेड',
    '%1$d परिणाम', 'संदेश', 'टेक्स्ट कॉपी करें', 'टेक्स्ट कॉपी हो गया', 'कोई टेक्स्ट नहीं: केवल अटैचमेंट',
    'मीडिया खोलें', 'टेक्स्ट',
  ],
  th: [
    'สายเรียก (%1$d)', 'การบันทึกรอบข้าง (%1$d)', 'เซสชันอิสระ (%1$d)',
    'การบันทึกรอบข้าง', 'เซสชันอิสระ', 'ไม่มีเสียงสายเรียกที่บันทึกไว้',
    'การโทรและไฟล์เสียงของกะจะแสดงที่นี่: การโทรตามรายชื่อติดต่อ การบันทึกรอบข้างและเซสชันอิสระอยู่ในส่วนของตัวเอง',
    'ค้นหาในข้อความหรือรายชื่อติดต่อ', 'ใหม่สุด', 'เก่าสุด', 'เธรดที่มีข้อความมากที่สุด',
    '%1$d รายการ', 'ข้อความ', 'คัดลอกข้อความ', 'คัดลอกข้อความแล้ว', 'ไม่มีข้อความ: มีเฉพาะไฟล์แนบ',
    'เปิดสื่อ', 'ข้อความ',
  ],
  vi: [
    'Cuộc gọi (%1$d)', 'Bản ghi môi trường (%1$d)', 'Phiên tự do (%1$d)',
    'Bản ghi môi trường', 'Phiên tự do', 'Không có âm thanh cuộc gọi được ghi',
    'Cuộc gọi và bản ghi âm của ca hiển thị ở đây: cuộc gọi theo liên hệ, bản ghi môi trường và phiên tự do trong mục riêng.',
    'Tìm trong văn bản hoặc liên hệ', 'Mới nhất', 'Cũ nhất', 'Chuỗi có nhiều tin nhắn nhất',
    '%1$d kết quả', 'Tin nhắn', 'Sao chép văn bản', 'Đã sao chép văn bản', 'Không có văn bản: chỉ tệp đính kèm',
    'Mở phương tiện', 'Văn bản',
  ],
  id: [
    'Panggilan (%1$d)', 'Rekaman sekitar (%1$d)', 'Sesi bebas (%1$d)',
    'Rekaman sekitar', 'Sesi bebas', 'Tidak ada audio panggilan terekam',
    'Panggilan dan rekaman audio shift tampil di sini: panggilan per kontak, rekaman sekitar dan sesi bebas di bagiannya sendiri.',
    'Cari di teks atau kontak', 'Terbaru', 'Terlama', 'Utas dengan pesan terbanyak',
    '%1$d hasil', 'Pesan', 'Salin teks', 'Teks disalin', 'Tidak ada teks: hanya lampiran',
    'Buka media', 'Teks',
  ],
  ja: [
    '通話 (%1$d)', '環境録音 (%1$d)', 'フリーセッション (%1$d)',
    '環境録音', 'フリーセッション', '通話音声の録音はありません',
    'シフトの通話と音声録音がここに表示されます：通話は連絡先ごと、環境録音とフリーセッションはそれぞれのセクションに表示されます。',
    'テキストか連絡先を検索', '新しい順', '古い順', 'メッセージが多いスレッド',
    '%1$d 件', 'メッセージ', 'テキストをコピー', 'テキストをコピーしました', 'テキストなし：添付のみ',
    'メディアを開く', 'テキスト',
  ],
  ko: [
    '통화 (%1$d)', '주변 녹음 (%1$d)', '자유 세션 (%1$d)',
    '주변 녹음', '자유 세션', '녹음된 통화 오디오가 없습니다',
    '근무 중 통화와 오디오 녹음이 여기에 표시됩니다: 통화는 연락처별로, 주변 녹음과 자유 세션은 각자의 섹션에 표시됩니다.',
    '텍스트 또는 연락처 검색', '최신순', '오래된순', '메시지가 가장 많은 스레드',
    '%1$d 결과', '메시지', '텍스트 복사', '텍스트 복사됨', '텍스트 없음: 첨부만',
    '미디어 열기', '텍스트',
  ],
  'zh-rCN': [
    '通话 (%1$d)', '环境录音 (%1$d)', '自由会话 (%1$d)',
    '环境录音', '自由会话', '没有录到通话音频',
    '这里显示班次的通话和录音：通话按联系人显示，环境录音和自由会话各自独立分区。',
    '搜索文本或联系人', '最新', '最旧', '消息最多的会话',
    '%1$d 条结果', '消息', '复制文本', '已复制文本', '没有文本：仅附件',
    '打开媒体', '文本',
  ],
  lt: [
    'Skambučiai (%1$d)', 'Aplinkos įrašai (%1$d)', 'Laisvos sesijos (%1$d)',
    'Aplinkos įrašas', 'Laisva sesija', 'Nėra įrašyto skambučio garso',
    'Čia rodomi pamainos skambučiai ir garso įrašai: skambučiai prie kontaktų, aplinkos įrašai ir laisvos sesijos atskiruose skyriuose.',
    'Ieškoti tekste ar kontakte', 'Naujausi', 'Seniausi', 'Daugiausia žinučių turintis pokalbis',
    '%1$d rezultatų', 'Žinutė', 'Kopijuoti tekstą', 'Tekstas nukopijuotas', 'Nėra teksto: tik priedas',
    'Atidaryti mediją', 'Tekstas',
  ],
  lv: [
    'Zvani (%1$d)', 'Apkārtnes ieraksti (%1$d)', 'Brīvās sesijas (%1$d)',
    'Apkārtnes ieraksts', 'Brīvā sesija', 'Nav ierakstīta zvana audio',
    'Šeit redzami maiņas zvani un audio ieraksti: zvani pie kontaktiem, apkārtnes ieraksti un brīvās sesijas atsevišķās sadaļās.',
    'Meklēt tekstā vai kontaktā', 'Jaunākie', 'Vecākie', 'Saruna ar visvairāk ziņām',
    '%1$d rezultāti', 'Ziņa', 'Kopēt tekstu', 'Teksts nokopēts', 'Nav teksta: tikai pielikums',
    'Atvērt mediju', 'Teksts',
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
  if (text.includes('name="messages_calls_section"')) { skipped.push(locale + '(presente)'); continue; }
  const anchor = text.match(/\s*<string name="messages_media_only">[\s\S]*?<\/string>/);
  if (!anchor) { skipped.push(locale + '(senza ancora)'); continue; }
  const block = anchor[0] + '\n' + K.map((key, i) => `    <string name="${key}">${esc(values[i])}</string>`).join('\n');
  text = text.replace(anchor[0], block);
  fs.writeFileSync(file, text, 'utf8');
  written += 1;
}

console.log('locale scritte:', written, '| saltate:', skipped.length ? skipped.join(', ') : 'nessuna');