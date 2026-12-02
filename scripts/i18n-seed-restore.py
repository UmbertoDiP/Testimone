"""Traduzioni del ripristino da codice in tutte le lingue del progetto.

Un solo blocco: i tasti sono nove e i segnaposto (%1$d, %2$d, %3$d) restano
identici in ogni lingua, altrimenti la build fallisce e la frase si rompe.
"""
from pathlib import Path

KEYS = [
    "cloud_restore",
    "cloud_restore_title",
    "cloud_restore_body",
    "cloud_restore_action",
    "cloud_restore_running",
    "cloud_restore_done",
    "cloud_restore_none",
    "cloud_restore_wrong_code",
    "cloud_restore_corrupt",
]

T = {}

T["en"] = [
    "Restore from code",
    "Restore a backup",
    "Enter the recovery code you saved. Use the same Google account you used to turn on backup.",
    "Restore",
    "Restoring: %1$d of %2$d",
    "Restored %1$d entries, %2$d messages and %3$d case files.",
    "No backup found for this account.",
    "Wrong recovery code.",
    "The backup is damaged: nothing was written.",
]

T["de"] = [
    "Aus Code wiederherstellen",
    "Ein Backup wiederherstellen",
    "Gib den gespeicherten Wiederherstellungscode ein. Nutze dasselbe Google-Konto wie beim Aktivieren des Backups.",
    "Wiederherstellen",
    "Wiederherstellung: %1$d von %2$d",
    "%1$d Einträge, %2$d Nachrichten und %3$d Akten wiederhergestellt.",
    "Für dieses Konto wurde kein Backup gefunden.",
    "Falscher Wiederherstellungscode.",
    "Das Backup ist beschädigt: es wurde nichts geschrieben.",
]

T["fr"] = [
    "Restaurer par code",
    "Restaurer une sauvegarde",
    "Saisis le code de récupération que tu as conservé. Utilise le même compte Google que pour activer la sauvegarde.",
    "Restaurer",
    "Restauration : %1$d sur %2$d",
    "%1$d entrées, %2$d messages et %3$d dossiers restaurés.",
    "Aucune sauvegarde trouvée pour ce compte.",
    "Code de récupération incorrect.",
    "La sauvegarde est endommagée : rien n'a été écrit.",
]

T["es"] = [
    "Restaurar con código",
    "Restaurar una copia",
    "Escribe el código de recuperación que guardaste. Usa la misma cuenta de Google con la que activaste la copia.",
    "Restaurar",
    "Restaurando: %1$d de %2$d",
    "Restauradas %1$d entradas, %2$d mensajes y %3$d expedientes.",
    "No hay ninguna copia para esta cuenta.",
    "Código de recuperación incorrecto.",
    "La copia está dañada: no se escribió nada.",
]

T["pt"] = [
    "Restaurar por código",
    "Restaurar uma cópia",
    "Introduz o código de recuperação que guardaste. Usa a mesma conta Google com que ativaste a cópia.",
    "Restaurar",
    "A restaurar: %1$d de %2$d",
    "Restauradas %1$d entradas, %2$d mensagens e %3$d processos.",
    "Nenhuma cópia encontrada para esta conta.",
    "Código de recuperação errado.",
    "A cópia está danificada: nada foi escrito.",
]

T["nl"] = [
    "Herstellen met code",
    "Een back-up herstellen",
    "Voer de bewaarde herstelcode in. Gebruik hetzelfde Google-account als waarmee je de back-up hebt aangezet.",
    "Herstellen",
    "Bezig met herstellen: %1$d van %2$d",
    "%1$d items, %2$d berichten en %3$d dossiers hersteld.",
    "Geen back-up gevonden voor dit account.",
    "Onjuiste herstelcode.",
    "De back-up is beschadigd: er is niets geschreven.",
]

T["pl"] = [
    "Przywróć z kodu",
    "Przywróć kopię",
    "Wpisz zapisany kod odzyskiwania. Użyj tego samego konta Google, na którym włączono kopię.",
    "Przywróć",
    "Przywracanie: %1$d z %2$d",
    "Przywrócono %1$d wpisów, %2$d wiadomości i %3$d teczek.",
    "Nie znaleziono kopii dla tego konta.",
    "Nieprawidłowy kod odzyskiwania.",
    "Kopia jest uszkodzona: nic nie zapisano.",
]

T["sv"] = [
    "Återställ med kod",
    "Återställ en säkerhetskopia",
    "Ange återställningskoden du sparade. Använd samma Google-konto som när du slog på säkerhetskopian.",
    "Återställ",
    "Återställer: %1$d av %2$d",
    "%1$d poster, %2$d meddelanden och %3$d akter återställda.",
    "Ingen säkerhetskopia hittades för det här kontot.",
    "Fel återställningskod.",
    "Säkerhetskopian är skadad: inget skrevs.",
]

T["nb"] = [
    "Gjenopprett med kode",
    "Gjenopprett en sikkerhetskopi",
    "Skriv inn gjenopprettingskoden du lagret. Bruk samme Google-konto som da du slo på sikkerhetskopien.",
    "Gjenopprett",
    "Gjenoppretter: %1$d av %2$d",
    "%1$d oppføringer, %2$d meldinger og %3$d saksmapper gjenopprettet.",
    "Fant ingen sikkerhetskopi for denne kontoen.",
    "Feil gjenopprettingskode.",
    "Sikkerhetskopien er skadet: ingenting ble skrevet.",
]

T["da"] = [
    "Gendan med kode",
    "Gendan en sikkerhedskopi",
    "Indtast den gendannelseskode, du gemte. Brug den samme Google-konto, som da du slog sikkerhedskopien til.",
    "Gendan",
    "Gendanner: %1$d af %2$d",
    "%1$d poster, %2$d beskeder og %3$d sagsmapper gendannet.",
    "Der blev ikke fundet nogen sikkerhedskopi til denne konto.",
    "Forkert gendannelseskode.",
    "Sikkerhedskopien er beskadiget: der blev ikke skrevet noget.",
]

T["fi"] = [
    "Palauta koodilla",
    "Palauta varmuuskopio",
    "Syötä tallentamasi palautuskoodi. Käytä samaa Google-tiliä, jolla varmuuskopio otettiin käyttöön.",
    "Palauta",
    "Palautetaan: %1$d / %2$d",
    "Palautettiin %1$d merkintää, %2$d viestiä ja %3$d kansiota.",
    "Tälle tilille ei löytynyt varmuuskopiota.",
    "Väärä palautuskoodi.",
    "Varmuuskopio on vioittunut: mitään ei kirjoitettu.",
]

T["cs"] = [
    "Obnovit z kódu",
    "Obnovit zálohu",
    "Zadej uložený kód pro obnovení. Použij stejný účet Google jako při zapnutí zálohy.",
    "Obnovit",
    "Obnovování: %1$d z %2$d",
    "Obnoveno %1$d záznamů, %2$d zpráv a %3$d spisů.",
    "Pro tento účet nebyla nalezena žádná záloha.",
    "Nesprávný kód pro obnovení.",
    "Záloha je poškozená: nic nebylo zapsáno.",
]

T["el"] = [
    "Επαναφορά με κωδικό",
    "Επαναφορά αντιγράφου",
    "Γράψε τον κωδικό ανάκτησης που φύλαξες. Χρησιμοποίησε τον ίδιο λογαριασμό Google με τον οποίο ενεργοποίησες το αντίγραφο.",
    "Επαναφορά",
    "Επαναφορά: %1$d από %2$d",
    "Επαναφέρθηκαν %1$d εγγραφές, %2$d μηνύματα και %3$d φάκελοι.",
    "Δεν βρέθηκε αντίγραφο για αυτόν τον λογαριασμό.",
    "Λάθος κωδικός ανάκτησης.",
    "Το αντίγραφο είναι κατεστραμμένο: δεν γράφτηκε τίποτα.",
]

T["ro"] = [
    "Restaurează cu cod",
    "Restaurează o copie",
    "Scrie codul de recuperare pe care l-ai păstrat. Folosește același cont Google cu care ai activat copia.",
    "Restaurează",
    "Se restaurează: %1$d din %2$d",
    "Restaurate %1$d intrări, %2$d mesaje și %3$d dosare.",
    "Nu s-a găsit nicio copie pentru acest cont.",
    "Cod de recuperare greșit.",
    "Copia este deteriorată: nu s-a scris nimic.",
]

T["hu"] = [
    "Visszaállítás kóddal",
    "Mentés visszaállítása",
    "Írd be a megőrzött helyreállítási kódot. Ugyanazt a Google-fiókot használd, amellyel a mentést bekapcsoltad.",
    "Visszaállítás",
    "Visszaállítás: %1$d / %2$d",
    "%1$d bejegyzés, %2$d üzenet és %3$d ügyirat visszaállítva.",
    "Ehhez a fiókhoz nem található mentés.",
    "Hibás helyreállítási kód.",
    "A mentés sérült: semmi nem íródott ki.",
]

T["bg"] = [
    "Възстанови с код",
    "Възстанови архив",
    "Въведи запазения код за възстановяване. Използвай същия Google профил, с който включи архива.",
    "Възстанови",
    "Възстановяване: %1$d от %2$d",
    "Възстановени %1$d записа, %2$d съобщения и %3$d дела.",
    "Не е намерен архив за този профил.",
    "Грешен код за възстановяване.",
    "Архивът е повреден: нищо не е записано.",
]

T["hr"] = [
    "Vrati iz koda",
    "Vrati sigurnosnu kopiju",
    "Upiši spremljeni kod za oporavak. Koristi isti Google račun s kojim si uključio kopiju.",
    "Vrati",
    "Vraćanje: %1$d od %2$d",
    "Vraćeno %1$d zapisa, %2$d poruka i %3$d spisa.",
    "Za ovaj račun nema pronađene kopije.",
    "Pogrešan kod za oporavak.",
    "Kopija je oštećena: ništa nije zapisano.",
]

T["sk"] = [
    "Obnoviť z kódu",
    "Obnoviť zálohu",
    "Zadaj uložený kód na obnovenie. Použi rovnaký účet Google ako pri zapnutí zálohy.",
    "Obnoviť",
    "Obnovuje sa: %1$d z %2$d",
    "Obnovených %1$d záznamov, %2$d správ a %3$d spisov.",
    "Pre tento účet sa nenašla žiadna záloha.",
    "Nesprávny kód na obnovenie.",
    "Záloha je poškodená: nič sa nezapísalo.",
]

T["sr"] = [
    "Vrati sa koda",
    "Vrati rezervnu kopiju",
    "Unesi sačuvani kod za oporavak. Koristi isti Google nalog sa kojim si uključio kopiju.",
    "Vrati",
    "Vraćanje: %1$d od %2$d",
    "Vraćeno %1$d unosa, %2$d poruka i %3$d predmeta.",
    "Za ovaj nalog nema pronađene kopije.",
    "Pogrešan kod za oporavak.",
    "Kopija je oštećena: ništa nije zapisano.",
]

T["lt"] = [
    "Atkurti pagal kodą",
    "Atkurti atsarginę kopiją",
    "Įvesk išsaugotą atkūrimo kodą. Naudok tą pačią Google paskyrą, su kuria įjungėi kopiją.",
    "Atkurti",
    "Atkuriama: %1$d iš %2$d",
    "Atkurta %1$d įrašų, %2$d žinučių ir %3$d bylų.",
    "Šiai paskyrai atsarginė kopija nerasta.",
    "Neteisingas atkūrimo kodas.",
    "Kopija pažeista: nieko neįrašyta.",
]

T["lv"] = [
    "Atjaunot ar kodu",
    "Atjaunot dublējumu",
    "Ievadi saglabāto atjaunošanas kodu. Izmanto to pašu Google kontu, ar kuru ieslēdzi dublējumu.",
    "Atjaunot",
    "Atjauno: %1$d no %2$d",
    "Atjaunoti %1$d ieraksti, %2$d ziņas un %3$d lietas.",
    "Šim kontam dublējums nav atrasts.",
    "Nepareizs atjaunošanas kods.",
    "Dublējums ir bojāts: nekas netika ierakstīts.",
]

T["et"] = [
    "Taasta koodiga",
    "Taasta varukoopia",
    "Sisesta salvestatud taastamiskood. Kasuta sama Google'i kontot, millega varukoopia sisse lülitasid.",
    "Taasta",
    "Taastamine: %1$d / %2$d",
    "Taastati %1$d kirjet, %2$d sõnumit ja %3$d toimikut.",
    "Sellele kontole ei leitud varukoopiat.",
    "Vale taastamiskood.",
    "Varukoopia on kahjustatud: midagi ei kirjutatud.",
]

T["sl"] = [
    "Obnovi s kodo",
    "Obnovi varnostno kopijo",
    "Vnesi shranjeno kodo za obnovitev. Uporabi isti račun Google kot pri vklopu kopije.",
    "Obnovi",
    "Obnavljanje: %1$d od %2$d",
    "Obnovljenih %1$d vnosov, %2$d sporočil in %3$d spisov.",
    "Za ta račun ni najdene varnostne kopije.",
    "Napačna koda za obnovitev.",
    "Kopija je poškodovana: nič ni bilo zapisano.",
]

T["uk"] = [
    "Відновити за кодом",
    "Відновити резервну копію",
    "Введи збережений код відновлення. Використай той самий обліковий запис Google, з яким увімкнув копію.",
    "Відновити",
    "Відновлення: %1$d з %2$d",
    "Відновлено %1$d записів, %2$d повідомлень і %3$d справ.",
    "Для цього облікового запису копію не знайдено.",
    "Неправильний код відновлення.",
    "Копія пошкоджена: нічого не записано.",
]

T["ru"] = [
    "Восстановить по коду",
    "Восстановить резервную копию",
    "Введи сохранённый код восстановления. Используй тот же аккаунт Google, с которым включил копию.",
    "Восстановить",
    "Восстановление: %1$d из %2$d",
    "Восстановлено %1$d записей, %2$d сообщений и %3$d дел.",
    "Для этого аккаунта копия не найдена.",
    "Неверный код восстановления.",
    "Копия повреждена: ничего не записано.",
]

T["tr"] = [
    "Kodla geri yükle",
    "Yedeği geri yükle",
    "Sakladığın kurtarma kodunu gir. Yedeği açarken kullandığın Google hesabını kullan.",
    "Geri yükle",
    "Geri yükleniyor: %1$d / %2$d",
    "%1$d kayıt, %2$d mesaj ve %3$d dosya geri yüklendi.",
    "Bu hesap için yedek bulunamadı.",
    "Kurtarma kodu yanlış.",
    "Yedek hasarlı: hiçbir şey yazılmadı.",
]

T["ar"] = [
    "الاستعادة بالرمز",
    "استعادة نسخة احتياطية",
    "أدخل رمز الاستعادة الذي احتفظت به. استخدم نفس حساب Google الذي فعّلت به النسخة الاحتياطية.",
    "استعادة",
    "جارٍ الاستعادة: %1$d من %2$d",
    "تمت استعادة %1$d مدخلاً و%2$d رسالة و%3$d ملف قضية.",
    "لا توجد نسخة احتياطية لهذا الحساب.",
    "رمز الاستعادة غير صحيح.",
    "النسخة الاحتياطية تالفة: لم يُكتب أي ملف.",
]

T["he"] = [
    "שחזור באמצעות קוד",
    "שחזור גיבוי",
    "הזן את קוד השחזור ששמרת. השתמש באותו חשבון Google שאיתו הפעלת את הגיבוי.",
    "שחזור",
    "משחזר: %1$d מתוך %2$d",
    "שוחזרו %1$d רשומות, %2$d הודעות ו-%3$d תיקים.",
    "לא נמצא גיבוי לחשבון הזה.",
    "קוד שחזור שגוי.",
    "הגיבוי פגום: שום דבר לא נכתב.",
]

T["hi"] = [
    "कोड से पुनर्स्थापित करें",
    "बैकअप पुनर्स्थापित करें",
    "अपना सहेजा हुआ रिकवरी कोड डालें। वही Google खाता इस्तेमाल करें जिससे बैकअप चालू किया था।",
    "पुनर्स्थापित करें",
    "पुनर्स्थापित हो रहा है: %2$d में से %1$d",
    "%1$d प्रविष्टियाँ, %2$d संदेश और %3$d फ़ाइलें पुनर्स्थापित हुईं।",
    "इस खाते के लिए कोई बैकअप नहीं मिला।",
    "रिकवरी कोड गलत है।",
    "बैकअप क्षतिग्रस्त है: कुछ भी नहीं लिखा गया।",
]

T["th"] = [
    "กู้คืนด้วยรหัส",
    "กู้คืนข้อมูลสำรอง",
    "ใส่รหัสกู้คืนที่คุณเก็บไว้ ใช้บัญชี Google เดียวกับที่ใช้เปิดสำรองข้อมูล",
    "กู้คืน",
    "กำลังกู้คืน: %1$d จาก %2$d",
    "กู้คืนแล้ว %1$d รายการ, %2$d ข้อความ และ %3$d แฟ้มคดี",
    "ไม่พบข้อมูลสำรองสำหรับบัญชีนี้",
    "รหัสกู้คืนไม่ถูกต้อง",
    "ข้อมูลสำรองเสียหาย: ไม่ได้เขียนไฟล์ใดเลย",
]

T["vi"] = [
    "Khôi phục bằng mã",
    "Khôi phục bản sao lưu",
    "Nhập mã khôi phục bạn đã lưu. Dùng cùng tài khoản Google đã bật sao lưu.",
    "Khôi phục",
    "Đang khôi phục: %1$d trên %2$d",
    "Đã khôi phục %1$d mục, %2$d tin nhắn và %3$d hồ sơ.",
    "Không tìm thấy bản sao lưu cho tài khoản này.",
    "Mã khôi phục không đúng.",
    "Bản sao lưu bị hỏng: không có gì được ghi.",
]

T["id"] = [
    "Pulihkan dengan kode",
    "Pulihkan cadangan",
    "Masukkan kode pemulihan yang kamu simpan. Gunakan akun Google yang sama saat mengaktifkan cadangan.",
    "Pulihkan",
    "Memulihkan: %1$d dari %2$d",
    "%1$d entri, %2$d pesan, dan %3$d berkas perkara dipulihkan.",
    "Tidak ada cadangan untuk akun ini.",
    "Kode pemulihan salah.",
    "Cadangan rusak: tidak ada yang ditulis.",
]

T["zh-rCN"] = [
    "用代码恢复",
    "恢复备份",
    "输入你保存的恢复代码。请使用开启备份时的同一个 Google 账户。",
    "恢复",
    "正在恢复：%1$d/%2$d",
    "已恢复 %1$d 条记录、%2$d 条消息和 %3$d 个案文件。",
    "此账户没有找到备份。",
    "恢复代码错误。",
    "备份已损坏：没有写入任何文件。",
]

T["ja"] = [
    "コードで復元",
    "バックアップを復元",
    "保存した復元コードを入力してください。バックアップを有効にしたのと同じ Google アカウントを使います。",
    "復元",
    "復元中: %1$d / %2$d",
    "%1$d 件の記録、%2$d 件のメッセージ、%3$d 件の案件を復元しました。",
    "このアカウントのバックアップは見つかりません。",
    "復元コードが違います。",
    "バックアップが壊れています: 何も書き込みませんでした。",
]

T["ko"] = [
    "코드로 복원",
    "백업 복원",
    "저장해 둔 복구 코드를 입력하세요. 백업을 켤 때 쓴 것과 같은 Google 계정을 사용합니다.",
    "복원",
    "복원 중: %1$d / %2$d",
    "기록 %1$d개, 메시지 %2$d개, 사건 파일 %3$d개를 복원했습니다.",
    "이 계정의 백업을 찾지 못했습니다.",
    "복구 코드가 틀렸습니다.",
    "백업이 손상되었습니다: 아무것도 쓰지 않았습니다.",
]

missing = [lang for lang, values in T.items() if len(values) != len(KEYS)]
if missing:
    raise SystemExit("lingue con numero di voci sbagliato: " + ", ".join(missing))

base = Path("app/src/main/res")
written = 0
for lang, values in T.items():
    path = base / f"values-{lang}" / "strings.xml"
    text = path.read_text(encoding="utf-8")
    additions = []
    for key, value in zip(KEYS, values):
        if f'name="{key}"' in text:
            continue
        safe = value.replace("'", "\u2019")
        additions.append(f'    <string name="{key}">{safe}</string>')
    if not additions:
        continue
    block = "\n" + "\n".join(additions) + "\n</resources>"
    text = text.replace("</resources>", block, 1)
    path.write_text(text, encoding="utf-8")
    written += 1

print(f"locales aggiornate: {written}")
