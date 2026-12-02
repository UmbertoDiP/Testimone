# -*- coding: utf-8 -*-
"""Aggiunge le 40 chiavi `folders_*` a tutte le locale (regola 88: traduzioni autonome).

Scrive in coda a ogni values-*/strings.xml solo le chiavi mancanti, senza toccare le esistenti.
Il gate `node scripts/check-i18n.cjs` verifica parita' e segnaposto.
"""
import re
from pathlib import Path

RES = Path(__file__).resolve().parents[1] / "app/src/main/res"

KEYS = [
    "folders_title", "folders_subtitle", "folders_entry_hint", "folders_create", "folders_back",
    "folders_contacts_count", "folders_reserved_badge", "folders_actions", "folders_rename",
    "folders_archive", "folders_archive_title", "folders_archive_body", "folders_archive_confirm",
    "folders_empty_title", "folders_empty_body", "folders_hint", "folders_detail_empty_title",
    "folders_detail_empty_body", "folders_assign", "folders_assign_title", "folders_assign_body",
    "folders_assign_empty", "folders_unlink", "folders_close", "folders_create_title",
    "folders_edit_title", "folders_name_label", "folders_name_hint", "folders_name_counter",
    "folders_name_error", "folders_name_taken", "folders_color_label", "folders_color_description",
    "folders_save", "folders_cancel", "folders_filter_all", "folders_contact_label",
    "folders_contact_change", "folders_pick_title", "folders_default_name",
]

T = {}

T["en"] = [
    "Folders", "One folder per client: the entries of their contacts go there.",
    "Create, rename and archive folders; link contacts.", "New folder", "Back",
    "%1$d contacts", "Reserved", "Folder actions", "Rename", "Archive",
    "Archive the folder?", 'The folder "%1$s" will no longer appear in the list. Entries and contacts are not deleted.',
    "Archive", "No folders", "Create a folder to keep the contacts of the same job together.",
    "The default folder collects the entries of unassigned contacts and cannot be archived.",
    "No linked contacts", "Assign the client's contacts: their entries stay recognizable afterwards.",
    "Assign contacts", "Contacts to link", 'Tap a contact to link it to "%1$s".',
    "No known contacts: record a call or pick a contact of the shift.", "Remove from folder",
    "Close", "New folder", "Rename folder", "Folder name", "E.g. North site", "%1$d/%2$d",
    "Write a name for the folder.", "A folder with this name already exists.", "Colour",
    "Colour %1$d", "Save", "Cancel", "All", "Folder", "Change", "Pick the folder", "Main job",
]

T["de"] = [
    "Ordner", "Ein Ordner pro Auftraggeber: die Einträge seiner Kontakte landen dort.",
    "Ordner anlegen, umbenennen und archivieren; Kontakte verknüpfen.", "Neuer Ordner", "Zurück",
    "%1$d Kontakte", "Geschützt", "Ordneraktionen", "Umbenennen", "Archivieren",
    "Ordner archivieren?", 'Der Ordner "%1$s" erscheint nicht mehr in der Liste. Einträge und Kontakte werden nicht gelöscht.',
    "Archivieren", "Keine Ordner", "Lege einen Ordner an, um die Kontakte derselben Arbeit zusammenzuhalten.",
    "Der Standardordner sammelt die Einträge nicht zugeordneter Kontakte und kann nicht archiviert werden.",
    "Keine verknüpften Kontakte", "Ordne die Kontakte des Auftraggebers zu: ihre Einträge bleiben danach erkennbar.",
    "Kontakte zuordnen", "Zu verknüpfende Kontakte", 'Tippe einen Kontakt an, um ihn mit "%1$s" zu verknüpfen.',
    "Keine bekannten Kontakte: nimm einen Anruf auf oder wähle einen Kontakt der Schicht.",
    "Aus dem Ordner entfernen", "Schließen", "Neuer Ordner", "Ordner umbenennen",
    "Ordnername", "Z. B. Baustelle Nord", "%1$d/%2$d", "Gib einen Namen für den Ordner ein.",
    "Ein Ordner mit diesem Namen existiert bereits.", "Farbe", "Farbe %1$d", "Speichern",
    "Abbrechen", "Alle", "Ordner", "Ändern", "Ordner wählen", "Hauptarbeit",
]

T["fr"] = [
    "Dossiers", "Un dossier par client : les entrées de ses contacts y arrivent.",
    "Créer, renommer et archiver les dossiers ; lier les contacts.", "Nouveau dossier", "Retour",
    "%1$d contacts", "Réservé", "Actions du dossier", "Renommer", "Archiver",
    "Archiver le dossier ?", 'Le dossier "%1$s" n’apparaîtra plus dans la liste. Les entrées et les contacts ne sont pas supprimés.',
    "Archiver", "Aucun dossier", "Créez un dossier pour regrouper les contacts du même travail.",
    "Le dossier par défaut rassemble les entrées des contacts non attribués et ne peut pas être archivé.",
    "Aucun contact lié", "Attribuez les contacts du client : leurs entrées restent reconnaissables ensuite.",
    "Attribuer des contacts", "Contacts à lier", 'Touchez un contact pour le lier à "%1$s".',
    "Aucun contact connu : enregistrez un appel ou choisissez un contact du service.",
    "Retirer du dossier", "Fermer", "Nouveau dossier", "Renommer le dossier", "Nom du dossier",
    "Ex. Chantier Nord", "%1$d/%2$d", "Écrivez un nom pour le dossier.",
    "Un dossier portant ce nom existe déjà.", "Couleur", "Couleur %1$d", "Enregistrer",
    "Annuler", "Tous", "Dossier", "Changer", "Choisir le dossier", "Travail principal",
]

T["es"] = [
    "Carpetas", "Una carpeta por cliente: las entradas de sus contactos van allí.",
    "Crea, renombra y archiva carpetas; vincula los contactos.", "Nueva carpeta", "Atrás",
    "%1$d contactos", "Reservado", "Acciones de la carpeta", "Renombrar", "Archivar",
    "¿Archivar la carpeta?", 'La carpeta "%1$s" ya no aparecerá en la lista. Las entradas y los contactos no se eliminan.',
    "Archivar", "Ninguna carpeta", "Crea una carpeta para reunir los contactos del mismo trabajo.",
    "La carpeta predeterminada recoge las entradas de los contactos sin asignar y no se puede archivar.",
    "Ningún contacto vinculado", "Asigna los contactos del cliente: sus entradas seguirán siendo reconocibles.",
    "Asignar contactos", "Contactos que vincular", 'Toca un contacto para vincularlo a "%1$s".',
    "Ningún contacto conocido: registra una llamada o elige un contacto del turno.",
    "Quitar de la carpeta", "Cerrar", "Nueva carpeta", "Renombrar carpeta", "Nombre de la carpeta",
    "Ej. Obra Norte", "%1$d/%2$d", "Escribe un nombre para la carpeta.",
    "Ya existe una carpeta con este nombre.", "Color", "Color %1$d", "Guardar", "Cancelar",
    "Todos", "Carpeta", "Cambiar", "Elige la carpeta", "Trabajo principal",
]

T["pt"] = [
    "Pastas", "Uma pasta por cliente: as entradas dos seus contactos vão para lá.",
    "Crie, renomeie e arquive pastas; ligue os contactos.", "Nova pasta", "Voltar",
    "%1$d contactos", "Reservado", "Ações da pasta", "Renomear", "Arquivar",
    "Arquivar a pasta?", 'A pasta "%1$s" deixa de aparecer na lista. As entradas e os contactos não são apagados.',
    "Arquivar", "Nenhuma pasta", "Crie uma pasta para juntar os contactos do mesmo trabalho.",
    "A pasta predefinida recolhe as entradas dos contactos não atribuídos e não pode ser arquivada.",
    "Nenhum contacto ligado", "Atribua os contactos do cliente: as suas entradas continuam reconhecíveis.",
    "Atribuir contactos", "Contactos a ligar", 'Toque num contacto para o ligar a "%1$s".',
    "Nenhum contacto conhecido: grave uma chamada ou escolha um contacto do turno.",
    "Remover da pasta", "Fechar", "Nova pasta", "Renomear pasta", "Nome da pasta",
    "Ex. Obra Norte", "%1$d/%2$d", "Escreva um nome para a pasta.",
    "Já existe uma pasta com este nome.", "Cor", "Cor %1$d", "Guardar", "Cancelar", "Todos",
    "Pasta", "Alterar", "Escolha a pasta", "Trabalho principal",
]

T["nl"] = [
    "Mappen", "Eén map per opdrachtgever: de items van zijn contacten komen daar terecht.",
    "Maak, hernoem en archiveer mappen; koppel contacten.", "Nieuwe map", "Terug",
    "%1$d contacten", "Beveiligd", "Mapacties", "Hernoemen", "Archiveren",
    "Map archiveren?", 'De map "%1$s" verschijnt niet meer in de lijst. Items en contacten worden niet verwijderd.',
    "Archiveren", "Geen mappen", "Maak een map om de contacten van hetzelfde werk bij elkaar te houden.",
    "De standaardmap verzamelt de items van niet-toegewezen contacten en kan niet worden gearchiveerd.",
    "Geen gekoppelde contacten", "Wijs de contacten van de opdrachtgever toe: hun items blijven herkenbaar.",
    "Contacten toewijzen", "Contacten om te koppelen", 'Tik op een contact om het aan "%1$s" te koppelen.',
    "Geen bekende contacten: neem een gesprek op of kies een contact van de dienst.",
    "Uit map verwijderen", "Sluiten", "Nieuwe map", "Map hernoemen", "Mapnaam",
    "Bijv. Bouwplaats Noord", "%1$d/%2$d", "Schrijf een naam voor de map.",
    "Er bestaat al een map met deze naam.", "Kleur", "Kleur %1$d", "Opslaan", "Annuleren",
    "Alle", "Map", "Wijzigen", "Kies de map", "Hoofdwerk",
]

T["pl"] = [
    "Teczki", "Jedna teczka na zleceniodawcę: wpisy jego kontaktów trafiają właśnie tam.",
    "Twórz, zmieniaj nazwy i archiwizuj teczki; łącz kontakty.", "Nowa teczka", "Wstecz",
    "%1$d kontaktów", "Zastrzeżona", "Działania teczki", "Zmień nazwę", "Archiwizuj",
    "Zarchiwizować teczkę?", 'Teczka "%1$s" zniknie z listy. Wpisy i kontakty nie zostaną usunięte.',
    "Archiwizuj", "Brak teczek", "Utwórz teczkę, aby trzymać razem kontakty tej samej pracy.",
    "Teczka domyślna zbiera wpisy nieprzypisanych kontaktów i nie można jej zarchiwizować.",
    "Brak powiązanych kontaktów", "Przypisz kontakty zleceniodawcy: ich wpisy pozostaną rozpoznawalne.",
    "Przypisz kontakty", "Kontakty do połączenia", 'Dotknij kontaktu, aby połączyć go z "%1$s".',
    "Brak znanych kontaktów: nagraj połączenie lub wybierz kontakt zmiany.",
    "Usuń z teczki", "Zamknij", "Nowa teczka", "Zmień nazwę teczki", "Nazwa teczki",
    "Np. Budowa Północ", "%1$d/%2$d", "Wpisz nazwę teczki.",
    "Teczka o tej nazwie już istnieje.", "Kolor", "Kolor %1$d", "Zapisz", "Anuluj", "Wszystkie",
    "Teczka", "Zmień", "Wybierz teczkę", "Praca główna",
]

T["sv"] = [
    "Mappar", "En mapp per uppdragsgivare: posterna från deras kontakter hamnar där.",
    "Skapa, byt namn på och arkivera mappar; koppla kontakter.", "Ny mapp", "Tillbaka",
    "%1$d kontakter", "Skyddad", "Mappåtgärder", "Byt namn", "Arkivera",
    "Arkivera mappen?", 'Mappen "%1$s" visas inte längre i listan. Poster och kontakter raderas inte.',
    "Arkivera", "Inga mappar", "Skapa en mapp för att hålla kontakterna för samma jobb samlade.",
    "Standardmappen samlar poster från tilldelade kontakter och kan inte arkiveras.",
    "Inga kopplade kontakter", "Tilldela uppdragsgivarens kontakter: deras poster går fortfarande att känna igen.",
    "Tilldela kontakter", "Kontakter att koppla", 'Tryck på en kontakt för att koppla den till "%1$s".',
    "Inga kända kontakter: spela in ett samtal eller välj en kontakt från skiftet.",
    "Ta bort från mappen", "Stäng", "Ny mapp", "Byt namn på mapp", "Mappnamn",
    "T.ex. Bygge Norr", "%1$d/%2$d", "Skriv ett namn för mappen.",
    "Det finns redan en mapp med det namnet.", "Färg", "Färg %1$d", "Spara", "Avbryt", "Alla",
    "Mapp", "Ändra", "Välj mappen", "Huvudjobb",
]

T["nb"] = [
    "Mapper", "Én mappe per oppdragsgiver: oppføringene til kontaktene deres havner der.",
    "Opprett, gi nytt navn til og arkiver mapper; koble kontakter.", "Ny mappe", "Tilbake",
    "%1$d kontakter", "Beskyttet", "Mappehandlinger", "Gi nytt navn", "Arkiver",
    "Arkivere mappen?", 'Mappen "%1$s" vises ikke lenger i listen. Oppføringer og kontakter slettes ikke.',
    "Arkiver", "Ingen mapper", "Opprett en mappe for å holde kontaktene til samme jobb samlet.",
    "Standardmappen samler oppføringene til kontakter som ikke er tildelt, og kan ikke arkiveres.",
    "Ingen koblede kontakter", "Tildel kontaktene til oppdragsgiveren: oppføringene deres er fortsatt gjenkjennelige.",
    "Tildel kontakter", "Kontakter som skal kobles", 'Trykk på en kontakt for å koble den til "%1$s".',
    "Ingen kjente kontakter: ta opp en samtale eller velg en kontakt fra skiftet.",
    "Fjern fra mappen", "Lukk", "Ny mappe", "Gi mappen nytt navn", "Mappenavn",
    "F.eks. Byggeplass Nord", "%1$d/%2$d", "Skriv et navn for mappen.",
    "Det finnes allerede en mappe med dette navnet.", "Farge", "Farge %1$d", "Lagre", "Avbryt",
    "Alle", "Mappe", "Endre", "Velg mappen", "Hovedjobb",
]


T["da"] = [
    "Mapper", "Én mappe pr. kunde: indtastningerne fra deres kontakter ender der.",
    "Opret, omdøb og arkivér mapper; knyt kontakter.", "Ny mappe", "Tilbage",
    "%1$d kontakter", "Beskyttet", "Mappehandlinger", "Omdøb", "Arkivér",
    "Arkivér mappen?", 'Mappen "%1$s" vises ikke længere på listen. Indtastninger og kontakter slettes ikke.',
    "Arkivér", "Ingen mapper", "Opret en mappe for at samle kontakterne fra samme arbejde.",
    "Standardmappen samler indtastningerne fra ikke-tildelte kontakter og kan ikke arkiveres.",
    "Ingen knyttede kontakter", "Tildel kundens kontakter: deres indtastninger kan stadig genkendes.",
    "Tildel kontakter", "Kontakter, der skal knyttes", 'Tryk på en kontakt for at knytte den til "%1$s".',
    "Ingen kendte kontakter: optag et opkald, eller vælg en kontakt fra vagten.",
    "Fjern fra mappen", "Luk", "Ny mappe", "Omdøb mappe", "Mappenavn", "F.eks. Byggeplads Nord",
    "%1$d/%2$d", "Skriv et navn til mappen.", "Der findes allerede en mappe med dette navn.",
    "Farve", "Farve %1$d", "Gem", "Annuller", "Alle", "Mappe", "Skift", "Vælg mappen",
    "Hovedarbejde",
]

T["fi"] = [
    "Kansiot", "Yksi kansio tilaajaa kohti: hänen yhteystietojensa merkinnät menevät sinne.",
    "Luo, nimeä uudelleen ja arkistoi kansioita; yhdistä yhteystietoja.", "Uusi kansio", "Takaisin",
    "%1$d yhteystietoa", "Suojattu", "Kansion toiminnot", "Nimeä uudelleen", "Arkistoi",
    "Arkistoidaanko kansio?", 'Kansio "%1$s" ei enää näy luettelossa. Merkintöjä ja yhteystietoja ei poisteta.',
    "Arkistoi", "Ei kansioita", "Luo kansio, jotta saman työn yhteystiedot pysyvät yhdessä.",
    "Oletuskansio kerää määrittämättömien yhteystietojen merkinnät, eikä sitä voi arkistoida.",
    "Ei yhdistettyjä yhteystietoja", "Määritä tilaajan yhteystiedot: niiden merkinnät tunnistetaan jatkossakin.",
    "Määritä yhteystiedot", "Yhdistettävät yhteystiedot", 'Napauta yhteystietoa yhdistääksesi sen kansioon "%1$s".',
    "Ei tunnettuja yhteystietoja: tallenna puhelu tai valitse vuoron yhteystieto.",
    "Poista kansiosta", "Sulje", "Uusi kansio", "Nimeä kansio uudelleen", "Kansion nimi",
    "Esim. Pohjoinen työmaa", "%1$d/%2$d", "Kirjoita kansiolle nimi.",
    "Samanniminen kansio on jo olemassa.", "Väri", "Väri %1$d", "Tallenna", "Peruuta", "Kaikki",
    "Kansio", "Vaihda", "Valitse kansio", "Päätyö",
]

T["cs"] = [
    "Složky", "Jedna složka na zadavatele: záznamy jeho kontaktů jdou tam.",
    "Vytvářejte, přejmenovávejte a archivujte složky; propojte kontakty.", "Nová složka", "Zpět",
    "%1$d kontaktů", "Chráněná", "Akce složky", "Přejmenovat", "Archivovat",
    "Archivovat složku?", 'Složka "%1$s" už nebude v seznamu. Záznamy ani kontakty se nemažou.',
    "Archivovat", "Žádné složky", "Vytvořte složku, aby kontakty ze stejné práce zůstaly pohromadě.",
    "Výchozí složka shromažďuje záznamy nepřiřazených kontaktů a nelze ji archivovat.",
    "Žádné propojené kontakty", "Přiřaďte kontakty zadavatele: jejich záznamy zůstanou rozpoznatelné.",
    "Přiřadit kontakty", "Kontakty k propojení", 'Klepněte na kontakt a propojte ho se složkou "%1$s".',
    "Žádné známé kontakty: nahrajte hovor nebo vyberte kontakt směny.",
    "Odebrat ze složky", "Zavřít", "Nová složka", "Přejmenovat složku", "Název složky",
    "Např. Stavba sever", "%1$d/%2$d", "Napište název složky.",
    "Složka s tímto názvem už existuje.", "Barva", "Barva %1$d", "Uložit", "Zrušit", "Vše",
    "Složka", "Změnit", "Vyberte složku", "Hlavní práce",
]

T["el"] = [
    "Φάκελοι", "Ένας φάκελος ανά πελάτη: οι καταχωρίσεις των επαφών του πάνε εκεί.",
    "Δημιουργήστε, μετονομάστε και αρχειοθετήστε φακέλους· συνδέστε επαφές.", "Νέος φάκελος", "Πίσω",
    "%1$d επαφές", "Προστατευμένος", "Ενέργειες φακέλου", "Μετονομασία", "Αρχειοθέτηση",
    "Αρχειοθέτηση φακέλου;", 'Ο φάκελος "%1$s" δεν θα εμφανίζεται πλέον στη λίστα. Οι καταχωρίσεις και οι επαφές δεν διαγράφονται.',
    "Αρχειοθέτηση", "Κανένας φάκελος", "Δημιουργήστε φάκελο για να κρατήσετε μαζί τις επαφές της ίδιας εργασίας.",
    "Ο προεπιλεγμένος φάκελος συγκεντρώνει τις καταχωρίσεις των μη ανατεθειμένων επαφών και δεν αρχειοθετείται.",
    "Καμία συνδεδεμένη επαφή", "Αναθέστε τις επαφές του πελάτη: οι καταχωρίσεις τους παραμένουν αναγνωρίσιμες.",
    "Ανάθεση επαφών", "Επαφές προς σύνδεση", 'Πατήστε μια επαφή για να τη συνδέσετε με "%1$s".',
    "Καμία γνωστή επαφή: ηχογραφήστε μια κλήση ή επιλέξτε επαφή της βάρδιας.",
    "Αφαίρεση από τον φάκελο", "Κλείσιμο", "Νέος φάκελος", "Μετονομασία φακέλου", "Όνομα φακέλου",
    "Π.χ. Έργο Βόρειο", "%1$d/%2$d", "Γράψτε ένα όνομα για τον φάκελο.",
    "Υπάρχει ήδη φάκελος με αυτό το όνομα.", "Χρώμα", "Χρώμα %1$d", "Αποθήκευση", "Ακύρωση",
    "Όλα", "Φάκελος", "Αλλαγή", "Επιλέξτε φάκελο", "Κύρια εργασία",
]

T["ro"] = [
    "Dosare", "Un dosar pentru fiecare client: înregistrările contactelor lui ajung acolo.",
    "Creează, redenumește și arhivează dosare; leagă contactele.", "Dosar nou", "Înapoi",
    "%1$d contacte", "Protejat", "Acțiuni dosar", "Redenumește", "Arhivează",
    "Arhivezi dosarul?", 'Dosarul "%1$s" nu va mai apărea în listă. Înregistrările și contactele nu sunt șterse.',
    "Arhivează", "Niciun dosar", "Creează un dosar ca să ții împreună contactele aceleiași lucrări.",
    "Dosarul implicit adună înregistrările contactelor neatribuite și nu poate fi arhivat.",
    "Niciun contact legat", "Atribuie contactele clientului: înregistrările lor rămân recognoscibile.",
    "Atribuie contacte", "Contacte de legat", 'Atinge un contact ca să-l legi de "%1$s".',
    "Niciun contact cunoscut: înregistrează un apel sau alege un contact din tură.",
    "Scoate din dosar", "Închide", "Dosar nou", "Redenumește dosarul", "Numele dosarului",
    "Ex. Șantierul Nord", "%1$d/%2$d", "Scrie un nume pentru dosar.",
    "Există deja un dosar cu acest nume.", "Culoare", "Culoare %1$d", "Salvează", "Anulează",
    "Toate", "Dosar", "Schimbă", "Alege dosarul", "Lucrarea principală",
]

T["hu"] = [
    "Mappák", "Egy mappa megbízónként: a kontaktjai bejegyzései oda kerülnek.",
    "Mappák létrehozása, átnevezése és archiválása; kapcsold össze a kontaktokat.", "Új mappa", "Vissza",
    "%1$d kontakt", "Védett", "Mappaműveletek", "Átnevezés", "Archiválás",
    "Archiválod a mappát?", 'A(z) "%1$s" mappa többé nem jelenik meg a listában. A bejegyzések és a kontaktok nem törlődnek.',
    "Archiválás", "Nincs mappa", "Hozz létre egy mappát, hogy együtt tartsd az ugyanahhoz a munkához tartozó kontaktokat.",
    "Az alapértelmezett mappa a hozzá nem rendelt kontaktok bejegyzéseit gyűjti, és nem archiválható.",
    "Nincs összekapcsolt kontakt", "Rendeld hozzá a megbízó kontaktjait: a bejegyzéseik később is felismerhetők.",
    "Kontaktok hozzárendelése", "Összekapcsolandó kontaktok", 'Koppints egy kontakra, hogy a(z) "%1$s" mappához kapcsold.',
    "Nincs ismert kontakt: vegyél fel egy hívást, vagy válassz egy kontaktot a műszakból.",
    "Eltávolítás a mappából", "Bezárás", "Új mappa", "Mappa átnevezése", "Mappa neve",
    "Pl. Északi építkezés", "%1$d/%2$d", "Írj nevet a mappának.",
    "Már létezik mappa ezzel a névvel.", "Szín", "%1$d. szín", "Mentés", "Mégse", "Összes",
    "Mappa", "Módosítás", "Válaszd ki a mappát", "Fő munka",
]

T["bg"] = [
    "Папки", "Една папка за всеки възложител: записите на неговите контакти отиват там.",
    "Създавайте, преименувайте и архивирайте папки; свързвайте контакти.", "Нова папка", "Назад",
    "%1$d контакта", "Защитена", "Действия с папката", "Преименуване", "Архивиране",
    "Да се архивира ли папката?", 'Папката "%1$s" повече няма да се показва в списъка. Записите и контактите не се изтриват.',
    "Архивиране", "Няма папки", "Създайте папка, за да държите контактите от една и съща работа заедно.",
    "Папката по подразбиране събира записите на неприсвоените контакти и не може да се архивира.",
    "Няма свързани контакти", "Присвоете контактите на възложителя: записите им остават разпознаваеми.",
    "Присвояване на контакти", "Контакти за свързване", 'Докоснете контакт, за да го свържете с "%1$s".',
    "Няма познати контакти: запишете разговор или изберете контакт от смяната.",
    "Премахване от папката", "Затваряне", "Нова папка", "Преименуване на папка", "Име на папката",
    "Напр. Обект Север", "%1$d/%2$d", "Напишете име за папката.",
    "Вече има папка с това име.", "Цвят", "Цвят %1$d", "Запазване", "Отказ", "Всички",
    "Папка", "Промяна", "Изберете папката", "Основна работа",
]

T["hr"] = [
    "Mape", "Jedna mapa po naručitelju: unosi njegovih kontakata idu tamo.",
    "Stvaraj, preimenuj i arhiviraj mape; poveži kontakte.", "Nova mapa", "Natrag",
    "%1$d kontakata", "Zaštićena", "Radnje mape", "Preimenuj", "Arhiviraj",
    "Arhivirati mapu?", 'Mapa "%1$s" više se neće prikazivati na popisu. Unosi i kontakti ne brišu se.',
    "Arhiviraj", "Nema mapa", "Stvori mapu da držiš kontakte istog posla zajedno.",
    "Zadana mapa skuplja unose dodijeljenih kontakata i ne može se arhivirati.",
    "Nema povezanih kontakata", "Dodijeli kontakte naručitelja: njihovi unosi ostaju prepoznatljivi.",
    "Dodijeli kontakte", "Kontakti za povezivanje", 'Dodirni kontakt da ga povežeš s "%1$s".',
    "Nema poznatih kontakata: snimi poziv ili odaberi kontakt iz smjene.",
    "Ukloni iz mape", "Zatvori", "Nova mapa", "Preimenuj mapu", "Naziv mape",
    "Npr. Gradilište Sjever", "%1$d/%2$d", "Upiši naziv mape.",
    "Mapa s tim nazivom već postoji.", "Boja", "Boja %1$d", "Spremi", "Odustani", "Sve",
    "Mapa", "Promijeni", "Odaberi mapu", "Glavni posao",
]

T["sk"] = [
    "Priečinky", "Jeden priečinok na zadávateľa: záznamy jeho kontaktov idú tam.",
    "Vytvárajte, premenúvajte a archivujte priečinky; prepájajte kontakty.", "Nový priečinok", "Späť",
    "%1$d kontaktov", "Chránený", "Akcie priečinka", "Premenovať", "Archivovať",
    "Archivovať priečinok?", 'Priečinok "%1$s" sa už nezobrazí v zozname. Záznamy ani kontakty sa neodstránia.',
    "Archivovať", "Žiadne priečinky", "Vytvorte priečinok, aby kontakty z rovnakej práce zostali spolu.",
    "Predvolený priečinok zhromažďuje záznamy nepriradených kontaktov a nedá sa archivovať.",
    "Žiadne prepojené kontakty", "Priraďte kontakty zadávateľa: ich záznamy zostanú rozpoznateľné.",
    "Priradiť kontakty", "Kontakty na prepojenie", 'Dotknite sa kontaktu a prepojte ho s "%1$s".',
    "Žiadne známe kontakty: nahrajte hovor alebo vyberte kontakt zo zmeny.",
    "Odstrániť z priečinka", "Zavrieť", "Nový priečinok", "Premenovať priečinok", "Názov priečinka",
    "Napr. Stavba sever", "%1$d/%2$d", "Napíšte názov priečinka.",
    "Priečinok s týmto názvom už existuje.", "Farba", "Farba %1$d", "Uložiť", "Zrušiť", "Všetky",
    "Priečinok", "Zmeniť", "Vyberte priečinok", "Hlavná práca",
]


T["sr"] = [
    "Fascikle", "Jedna fascikla po naručiocu: unosi njegovih kontakata idu tamo.",
    "Pravi, preimenuj i arhiviraj fascikle; poveži kontakte.", "Nova fascikla", "Nazad",
    "%1$d kontakata", "Zaštićena", "Radnje fascikle", "Preimenuj", "Arhiviraj",
    "Arhivirati fasciklu?", 'Fascikla "%1$s" se više neće prikazivati na listi. Unosi i kontakti se ne brišu.',
    "Arhiviraj", "Nema fascikli", "Napravi fasciklu da držiš kontakte istog posla zajedno.",
    "Podrazumevana fascikla skuplja unose dodeljenih kontakata i ne može se arhivirati.",
    "Nema povezanih kontakata", "Dodeli kontakte naručioca: njihovi unosi ostaju prepoznatljivi.",
    "Dodeli kontakte", "Kontakti za povezivanje", 'Dodirni kontakt da ga povežeš sa "%1$s".',
    "Nema poznatih kontakata: snimi poziv ili izaberi kontakt iz smene.",
    "Ukloni iz fascikle", "Zatvori", "Nova fascikla", "Preimenuj fasciklu", "Naziv fascikle",
    "Npr. Gradilište Sever", "%1$d/%2$d", "Upiši naziv fascikle.",
    "Fascikla sa tim nazivom već postoji.", "Boja", "Boja %1$d", "Sačuvaj", "Otkaži", "Sve",
    "Fascikla", "Promeni", "Izaberi fasciklu", "Glavni posao",
]

T["lt"] = [
    "Aplankai", "Vienas aplankas vienam užsakovui: jo kontaktų įrašai keliauja ten.",
    "Kurkite, pervadinkite ir archyvuokite aplankus; susiekite kontaktus.", "Naujas aplankas", "Atgal",
    "%1$d kontaktų", "Apsaugotas", "Aplanko veiksmai", "Pervadinti", "Archyvuoti",
    "Archyvuoti aplanką?", 'Aplankas „%1$s" nebebus rodomas sąraše. Įrašai ir kontaktai netrinami.',
    "Archyvuoti", "Nėra aplankų", "Sukurkite aplanką, kad to paties darbo kontaktai būtų kartu.",
    "Numatytasis aplankas renka nepriskirtų kontaktų įrašus ir jo archyvuoti negalima.",
    "Nėra susietų kontaktų", "Priskirkite užsakovo kontaktus: jų įrašai liks atpažįstami.",
    "Priskirti kontaktus", "Kontaktai, kuriuos susieti", 'Bakstelėkite kontaktą, kad susietumėte jį su „%1$s".',
    "Nėra žinomų kontaktų: įrašykite skambutį arba pasirinkite pamainos kontaktą.",
    "Pašalinti iš aplanko", "Uždaryti", "Naujas aplankas", "Pervadinti aplanką", "Aplanko pavadinimas",
    "Pvz. Šiaurinė statyba", "%1$d/%2$d", "Įrašykite aplanko pavadinimą.",
    "Aplankas tokiu pavadinimu jau yra.", "Spalva", "Spalva %1$d", "Išsaugoti", "Atšaukti", "Visi",
    "Aplankas", "Keisti", "Pasirinkite aplanką", "Pagrindinis darbas",
]

T["lv"] = [
    "Mapes", "Viena mape vienam pasūtītājam: viņa kontaktu ieraksti nonāk tur.",
    "Veidojiet, pārdēvējiet un arhivējiet mapes; saistiet kontaktus.", "Jauna mape", "Atpakaļ",
    "%1$d kontakti", "Aizsargāta", "Mapes darbības", "Pārdēvēt", "Arhivēt",
    "Arhivēt mapi?", 'Mape "%1$s" vairs neparādīsies sarakstā. Ieraksti un kontakti netiek dzēsti.',
    "Arhivēt", "Nav mapju", "Izveidojiet mapi, lai vienas darbavietas kontakti būtu kopā.",
    "Noklusējuma mape apkopo nepiešķirto kontaktu ierakstus, un to nevar arhivēt.",
    "Nav saistītu kontaktu", "Piešķiriet pasūtītāja kontaktus: to ieraksti paliek atpazīstami.",
    "Piešķirt kontaktus", "Kontakti, ko saistīt", 'Pieskarieties kontaktam, lai to saistītu ar "%1$s".',
    "Nav zināmu kontaktu: ierakstiet zvanu vai izvēlieties kontaktu no maiņas.",
    "Noņemt no mapes", "Aizvērt", "Jauna mape", "Pārdēvēt mapi", "Mapes nosaukums",
    "Piem. Ziemeļu būvlaukums", "%1$d/%2$d", "Ierakstiet mapes nosaukumu.",
    "Mape ar šo nosaukumu jau pastāv.", "Krāsa", "Krāsa %1$d", "Saglabāt", "Atcelt", "Visi",
    "Mape", "Mainīt", "Izvēlieties mapi", "Galvenais darbs",
]

T["et"] = [
    "Kaustad", "Üks kaust tellija kohta: tema kontaktide kanded lähevad sinna.",
    "Loo, nimeta ümber ja arhiveeri kaustu; seo kontaktid.", "Uus kaust", "Tagasi",
    "%1$d kontaktid", "Kaitstud", "Kausta toimingud", "Nimeta ümber", "Arhiveeri",
    "Kas arhiveerida kaust?", 'Kaust "%1$s" ei kuvata enam loendis. Kandeid ja kontakte ei kustutata.',
    "Arhiveeri", "Kaustu pole", "Loo kaust, et sama töö kontaktid oleksid koos.",
    "Vaikekaust kogub määramata kontaktide kanded ja seda ei saa arhiveerida.",
    "Seotud kontakte pole", "Määra tellija kontaktid: nende kanded jäävad äratuntavaks.",
    "Määra kontaktid", "Kontaktid, mille seod", 'Puuduta kontakti, et siduda see kaustaga "%1$s".',
    "Tuntud kontakte pole: salvesta kõne või vali vahetuse kontakt.",
    "Eemalda kaustast", "Sulge", "Uus kaust", "Nimeta kaust ümber", "Kausta nimi",
    "Näit. Põhjaehitus", "%1$d/%2$d", "Kirjuta kaustale nimi.",
    "Selle nimega kaust on juba olemas.", "Värv", "Värv %1$d", "Salvesta", "Tühista", "Kõik",
    "Kaust", "Muuda", "Vali kaust", "Põhitöö",
]

T["sl"] = [
    "Mape", "Ena mapa na naročnika: vnosi njegovih stikov gredo tja.",
    "Ustvari, preimenuj in arhiviraj mape; poveži stike.", "Nova mapa", "Nazaj",
    "%1$d stikov", "Zaščiteno", "Dejanja mape", "Preimenuj", "Arhiviraj",
    "Arhivirati mapo?", 'Mapa "%1$s" se ne bo več prikazala na seznamu. Vnosi in stiki se ne izbrišejo.',
    "Arhiviraj", "Ni map", "Ustvari mapo, da držiš stike istega dela skupaj.",
    "Privzeta mapa zbira vnose ne dodeljenih stikov in je ni mogoče arhivirati.",
    "Ni povezanih stikov", "Dodeli stike naročnika: njihovi vnosi ostanejo prepoznavni.",
    "Dodeli stike", "Stiki za povezavo", 'Dotakni se stika, da ga povežeš z "%1$s".',
    "Znani stiki ni: posnami klic ali izberi stik iz izmene.",
    "Odstrani iz mape", "Zapri", "Nova mapa", "Preimenuj mapo", "Ime mape",
    "Npr. Gradbišče sever", "%1$d/%2$d", "Vpiši ime mape.",
    "Mapa s tem imenom že obstaja.", "Barva", "Barva %1$d", "Shrani", "Prekliči", "Vse",
    "Mapa", "Spremeni", "Izberi mapo", "Glavno delo",
]

T["uk"] = [
    "Теки", "Одна тека на замовника: записи його контактів потрапляють туди.",
    "Створюйте, перейменовуйте й архівуйте теки; пов'язуйте контакти.", "Нова тека", "Назад",
    "%1$d контактів", "Захищена", "Дії теки", "Перейменувати", "Архівувати",
    "Архівувати теку?", 'Тека "%1$s" більше не відображатиметься у списку. Записи й контакти не видаляються.',
    "Архівувати", "Немає тек", "Створіть теку, щоб контакти з однієї роботи були разом.",
    "Типова тека збирає записи непризначених контактів, і її не можна архівувати.",
    "Немає пов'язаних контактів", "Призначте контакти замовника: їхні записи залишаться впізнаваними.",
    "Призначити контакти", "Контакти для зв'язування", 'Торкніться контакту, щоб пов\'язати його з "%1$s".',
    "Немає відомих контактів: запишіть виклик або виберіть контакт зі зміни.",
    "Прибрати з теки", "Закрити", "Нова тека", "Перейменувати теку", "Назва теки",
    "Напр. Північний об'єкт", "%1$d/%2$d", "Напишіть назву теки.",
    "Тека з такою назвою вже існує.", "Колір", "Колір %1$d", "Зберегти", "Скасувати", "Усі",
    "Тека", "Змінити", "Виберіть теку", "Основна робота",
]

T["zh-rCN"] = [
    "案卷", "每个委托方一个案卷：其联系人的记录都会归入其中。",
    "创建、重命名和归档案卷；关联联系人。", "新建案卷", "返回",
    "%1$d 个联系人", "受保护", "案卷操作", "重命名", "归档",
    "归档该案卷？", "案卷“%1$s”将不再显示在列表中。记录和联系人不会被删除。",
    "归档", "没有案卷", "创建一个案卷，把同一项工作的联系人放在一起。",
    "默认案卷收集未分配联系人的记录，且无法归档。",
    "没有关联的联系人", "分配委托方的联系人：之后他们的记录仍然可辨认。",
    "分配联系人", "要关联的联系人", "点按联系人，将其关联到“%1$s”。",
    "没有已知联系人：录制一通电话，或从班次中选择一个联系人。",
    "从案卷中移除", "关闭", "新建案卷", "重命名案卷", "案卷名称",
    "例如：北区工地", "%1$d/%2$d", "为案卷输入名称。",
    "已有同名案卷。", "颜色", "颜色 %1$d", "保存", "取消", "全部",
    "案卷", "更改", "选择案卷", "主要工作",
]

T["ja"] = [
    "フォルダー", "依頼者ごとに1つのフォルダー。その連絡先の記録がそこに入ります。",
    "フォルダーの作成・名前の変更・アーカイブ、連絡先の関連付け。", "新しいフォルダー", "戻る",
    "連絡先 %1$d 件", "保護対象", "フォルダーの操作", "名前を変更", "アーカイブ",
    "フォルダーをアーカイブしますか？", "フォルダー「%1$s」は一覧に表示されなくなります。記録と連絡先は削除されません。",
    "アーカイブ", "フォルダーなし", "同じ仕事の連絡先をまとめるフォルダーを作成します。",
    "既定のフォルダーは未割り当ての連絡先の記録を集め、アーカイブできません。",
    "関連付けられた連絡先なし", "依頼者の連絡先を割り当てます。記録はあとからも見分けられます。",
    "連絡先を割り当てる", "関連付ける連絡先", "連絡先をタップして「%1$s」に関連付けます。",
    "既知の連絡先がありません。通話を録音するか、シフトの連絡先を選びます。",
    "フォルダーから外す", "閉じる", "新しいフォルダー", "フォルダー名を変更", "フォルダー名",
    "例：北部現場", "%1$d/%2$d", "フォルダー名を入力してください。",
    "同じ名前のフォルダーが既にあります。", "色", "色 %1$d", "保存", "キャンセル", "すべて",
    "フォルダー", "変更", "フォルダーを選択", "主な仕事",
]

T["ko"] = [
    "폴더", "거래처마다 폴더 하나: 그 연락처의 기록이 그곳으로 들어갑니다.",
    "폴더를 만들고 이름을 바꾸고 보관하세요. 연락처를 연결할 수 있습니다.", "새 폴더", "뒤로",
    "연락처 %1$d개", "보호됨", "폴더 작업", "이름 바꾸기", "보관",
    "폴더를 보관할까요?", '"%1$s" 폴더는 더 이상 목록에 표시되지 않습니다. 기록과 연락처는 삭제되지 않습니다.',
    "보관", "폴더 없음", "같은 작업의 연락처를 함께 두려면 폴더를 만드세요.",
    "기본 폴더는 지정되지 않은 연락처의 기록을 모으며 보관할 수 없습니다.",
    "연결된 연락처 없음", "거래처의 연락처를 지정하세요. 기록은 나중에도 알아볼 수 있습니다.",
    "연락처 지정", "연결할 연락처", '연락처를 눌러 "%1$s" 폴더에 연결하세요.',
    "알려진 연락처가 없습니다. 통화를 녹음하거나 교대 근무의 연락처를 선택하세요.",
    "폴더에서 빼기", "닫기", "새 폴더", "폴더 이름 바꾸기", "폴더 이름",
    "예: 북부 현장", "%1$d/%2$d", "폴더 이름을 입력하세요.",
    "같은 이름의 폴더가 이미 있습니다.", "색상", "색상 %1$d", "저장", "취소", "모두",
    "폴더", "변경", "폴더 선택", "주요 작업",
]


T["hi"] = [
    "फ़ोल्डर", "हर ग्राहक के लिए एक फ़ोल्डर: उसके संपर्कों की प्रविष्टियाँ वहीं जाती हैं।",
    "फ़ोल्डर बनाएँ, नाम बदलें और संग्रह करें; संपर्क जोड़ें।", "नया फ़ोल्डर", "वापस",
    "%1$d संपर्क", "सुरक्षित", "फ़ोल्डर क्रियाएँ", "नाम बदलें", "संग्रह करें",
    "फ़ोल्डर संग्रह करें?", 'फ़ोल्डर "%1$s" अब सूची में नहीं दिखेगा। प्रविष्टियाँ और संपर्क नहीं हटाए जाते।',
    "संग्रह करें", "कोई फ़ोल्डर नहीं", "एक ही काम के संपर्कों को साथ रखने के लिए फ़ोल्डर बनाएँ।",
    "डिफ़ॉल्ट फ़ोल्डर बिना असाइन किए संपर्कों की प्रविष्टियाँ इकट्ठा करता है और संग्रह नहीं किया जा सकता।",
    "कोई जुड़ा संपर्क नहीं", "ग्राहक के संपर्क असाइन करें: उनकी प्रविष्टियाँ बाद में भी पहचानी जा सकेंगी।",
    "संपर्क असाइन करें", "जोड़ने के लिए संपर्क", 'किसी संपर्क को "%1$s" से जोड़ने के लिए उस पर टैप करें।',
    "कोई ज्ञात संपर्क नहीं: कॉल रिकॉर्ड करें या शिफ़्ट का संपर्क चुनें।",
    "फ़ोल्डर से हटाएँ", "बंद करें", "नया फ़ोल्डर", "फ़ोल्डर का नाम बदलें", "फ़ोल्डर का नाम",
    "जैसे: उत्तरी साइट", "%1$d/%2$d", "फ़ोल्डर के लिए नाम लिखें।",
    "इस नाम का फ़ोल्डर पहले से है।", "रंग", "रंग %1$d", "सहेजें", "रद्द करें", "सभी",
    "फ़ोल्डर", "बदलें", "फ़ोल्डर चुनें", "मुख्य काम",
]

T["th"] = [
    "แฟ้ม", "หนึ่งแฟ้มต่อผู้ว่าจ้าง: รายการของการติดต่อของเขาจะไปอยู่ในแฟ้มนั้น",
    "สร้าง เปลี่ยนชื่อ และเก็บแฟ้ม; เชื่อมโยงรายชื่อผู้ติดต่อ", "แฟ้มใหม่", "ย้อนกลับ",
    "%1$d รายชื่อ", "ล็อกไว้", "การกระทำของแฟ้ม", "เปลี่ยนชื่อ", "เก็บแฟ้ม",
    "เก็บแฟ้มนี้หรือไม่?", 'แฟ้ม "%1$s" จะไม่แสดงในรายการอีก รายการและรายชื่อผู้ติดต่อจะไม่ถูกลบ',
    "เก็บแฟ้ม", "ไม่มีแฟ้ม", "สร้างแฟ้มเพื่อเก็บรายชื่อผู้ติดต่อของงานเดียวกันไว้ด้วยกัน",
    "แฟ้มเริ่มต้นรวบรวมรายการของผู้ติดต่อที่ยังไม่ได้กำหนด และไม่สามารถเก็บแฟ้มได้",
    "ไม่มีรายชื่อที่เชื่อมโยง", "กำหนดรายชื่อของผู้ว่าจ้าง: รายการของพวกเขาจะยังระบุได้ภายหลัง",
    "กำหนดรายชื่อ", "รายชื่อที่จะเชื่อมโยง", 'แตะรายชื่อเพื่อเชื่อมโยงกับ "%1$s"',
    "ไม่มีรายชื่อที่รู้จัก: บันทึกการโทรหรือเลือกรายชื่อของกะ",
    "นำออกจากแฟ้ม", "ปิด", "แฟ้มใหม่", "เปลี่ยนชื่อแฟ้ม", "ชื่อแฟ้ม",
    "เช่น ไซต์เหนือ", "%1$d/%2$d", "เขียนชื่อสำหรับแฟ้ม",
    "มีแฟ้มชื่อนี้อยู่แล้ว", "สี", "สี %1$d", "บันทึก", "ยกเลิก", "ทั้งหมด",
    "แฟ้ม", "เปลี่ยน", "เลือกแฟ้ม", "งานหลัก",
]

T["vi"] = [
    "Hồ sơ", "Một hồ sơ cho mỗi khách hàng: các mục của liên hệ của họ sẽ vào đó.",
    "Tạo, đổi tên và lưu trữ hồ sơ; liên kết liên hệ.", "Hồ sơ mới", "Quay lại",
    "%1$d liên hệ", "Được bảo vệ", "Thao tác hồ sơ", "Đổi tên", "Lưu trữ",
    "Lưu trữ hồ sơ?", 'Hồ sơ "%1$s" sẽ không còn hiện trong danh sách. Các mục và liên hệ không bị xóa.',
    "Lưu trữ", "Không có hồ sơ", "Tạo hồ sơ để giữ các liên hệ của cùng một công việc lại với nhau.",
    "Hồ sơ mặc định tập hợp các mục của liên hệ chưa được gán và không thể lưu trữ.",
    "Không có liên hệ nào được liên kết", "Gán liên hệ của khách hàng: các mục của họ vẫn nhận ra được sau này.",
    "Gán liên hệ", "Liên hệ cần liên kết", 'Chạm vào một liên hệ để liên kết với "%1$s".',
    "Không có liên hệ đã biết: ghi âm cuộc gọi hoặc chọn liên hệ của ca làm.",
    "Bỏ khỏi hồ sơ", "Đóng", "Hồ sơ mới", "Đổi tên hồ sơ", "Tên hồ sơ",
    "Ví dụ: Công trường Bắc", "%1$d/%2$d", "Viết tên cho hồ sơ.",
    "Đã có hồ sơ với tên này.", "Màu", "Màu %1$d", "Lưu", "Hủy", "Tất cả",
    "Hồ sơ", "Đổi", "Chọn hồ sơ", "Công việc chính",
]

T["id"] = [
    "Folder", "Satu folder per klien: entri kontak mereka masuk ke sana.",
    "Buat, ganti nama, dan arsipkan folder; tautkan kontak.", "Folder baru", "Kembali",
    "%1$d kontak", "Terlindungi", "Tindakan folder", "Ganti nama", "Arsipkan",
    "Arsipkan folder?", 'Folder "%1$s" tidak lagi muncul di daftar. Entri dan kontak tidak dihapus.',
    "Arsipkan", "Tidak ada folder", "Buat folder agar kontak dari pekerjaan yang sama tetap bersama.",
    "Folder bawaan mengumpulkan entri kontak yang belum ditetapkan dan tidak dapat diarsipkan.",
    "Tidak ada kontak tertaut", "Tetapkan kontak klien: entri mereka tetap dikenali setelahnya.",
    "Tetapkan kontak", "Kontak yang akan ditautkan", 'Ketuk kontak untuk menautkannya ke "%1$s".',
    "Tidak ada kontak yang dikenal: rekam panggilan atau pilih kontak dari shift.",
    "Hapus dari folder", "Tutup", "Folder baru", "Ganti nama folder", "Nama folder",
    "Mis. Proyek Utara", "%1$d/%2$d", "Tulis nama untuk folder.",
    "Folder dengan nama ini sudah ada.", "Warna", "Warna %1$d", "Simpan", "Batal", "Semua",
    "Folder", "Ubah", "Pilih folder", "Pekerjaan utama",
]

T["ar"] = [
    "الملفات", "ملف واحد لكل عميل: تُحفظ فيه إدخالات جهات اتصاله.",
    "أنشئ الملفات وأعد تسميتها وأرشفها؛ واربط جهات الاتصال.", "ملف جديد", "رجوع",
    "%1$d جهة اتصال", "محمي", "إجراءات الملف", "إعادة تسمية", "أرشفة",
    "أرشفة الملف؟", 'لن يظهر الملف "%1$s" في القائمة بعد الآن. لن تُحذف الإدخالات وجهات الاتصال.',
    "أرشفة", "لا ملفات", "أنشئ ملفًا لتجميع جهات اتصال العمل نفسه.",
    "يجمع الملف الافتراضي إدخالات جهات الاتصال غير المعيّنة ولا يمكن أرشفته.",
    "لا توجد جهات اتصال مرتبطة", "عيّن جهات اتصال العميل: تبقى إدخالاتها معروفة بعد ذلك.",
    "تعيين جهات الاتصال", "جهات الاتصال المراد ربطها", 'اضغط على جهة اتصال لربطها بـ "%1$s".',
    "لا توجد جهات اتصال معروفة: سجّل مكالمة أو اختر جهة اتصال من الوردية.",
    "إزالة من الملف", "إغلاق", "ملف جديد", "إعادة تسمية الملف", "اسم الملف",
    "مثال: موقع الشمال", "%1$d/%2$d", "اكتب اسمًا للملف.",
    "يوجد ملف بهذا الاسم بالفعل.", "اللون", "اللون %1$d", "حفظ", "إلغاء", "الكل",
    "الملف", "تغيير", "اختر الملف", "العمل الرئيسي",
]

T["he"] = [
    "תיקיות", "תיקייה אחת לכל מזמין: הרשומות של אנשי הקשר שלו נכנסות לשם.",
    "צור, שנה שם והעבר לארכיון תיקיות; קשר אנשי קשר.", "תיקייה חדשה", "חזרה",
    "%1$d אנשי קשר", "מוגן", "פעולות תיקייה", "שנה שם", "העבר לארכיון",
    "להעביר את התיקייה לארכיון?", 'התיקייה "%1$s" לא תופיע יותר ברשימה. הרשומות ואנשי הקשר לא נמחקים.',
    "העבר לארכיון", "אין תיקיות", "צור תיקייה כדי לשמור יחד את אנשי הקשר של אותה עבודה.",
    "תיקיית ברירת המחדל אוספת רשומות של אנשי קשר שלא הוקצו ולא ניתן להעביר אותה לארכיון.",
    "אין אנשי קשר מקושרים", "הקצה את אנשי הקשר של המזמין: הרשומות שלהם יישארו מזוהות.",
    "הקצה אנשי קשר", "אנשי קשר לקישור", 'הקש על איש קשר כדי לקשר אותו ל-"%1$s".',
    "אין אנשי קשר מוכרים: הקלט שיחה או בחר איש קשר מהמשמרת.",
    "הסר מהתיקייה", "סגור", "תיקייה חדשה", "שנה שם תיקייה", "שם התיקייה",
    "לדוגמה: אתר צפוני", "%1$d/%2$d", "כתוב שם לתיקייה.",
    "כבר קיימת תיקייה בשם הזה.", "צבע", "צבע %1$d", "שמור", "ביטול", "הכול",
    "תיקייה", "שנה", "בחר את התיקייה", "עבודה ראשית",
]

T["tr"] = [
    "Klasörler", "Her müşteri için bir klasör: kişilerinin kayıtları oraya gider.",
    "Klasör oluştur, yeniden adlandır ve arşivle; kişileri bağla.", "Yeni klasör", "Geri",
    "%1$d kişi", "Korumalı", "Klasör işlemleri", "Yeniden adlandır", "Arşivle",
    "Klasör arşivlensin mi?", 'Klasör "%1$s" artık listede görünmeyecek. Kayıtlar ve kişiler silinmez.',
    "Arşivle", "Klasör yok", "Aynı işin kişilerini bir arada tutmak için bir klasör oluştur.",
    "Varsayılan klasör atanmamış kişilerin kayıtlarını toplar ve arşivlenemez.",
    "Bağlı kişi yok", "Müşterinin kişilerini ata: kayıtları sonradan da tanınır kalır.",
    "Kişi ata", "Bağlanacak kişiler", 'Bir kişiye dokunarak "%1$s" klasörüne bağla.',
    "Bilinen kişi yok: bir arama kaydet veya vardiyadan bir kişi seç.",
    "Klasörden çıkar", "Kapat", "Yeni klasör", "Klasörü yeniden adlandır", "Klasör adı",
    "Örn. Kuzey Şantiyesi", "%1$d/%2$d", "Klasör için bir ad yaz.",
    "Bu adda bir klasör zaten var.", "Renk", "Renk %1$d", "Kaydet", "İptal", "Tümü",
    "Klasör", "Değiştir", "Klasörü seç", "Ana iş",
]

T["ru"] = [
    "Папки", "Одна папка на заказчика: записи его контактов попадают туда.",
    "Создавайте, переименовывайте и архивируйте папки; связывайте контакты.", "Новая папка", "Назад",
    "%1$d контактов", "Защищена", "Действия папки", "Переименовать", "Архивировать",
    "Архивировать папку?", 'Папка "%1$s" больше не будет отображаться в списке. Записи и контакты не удаляются.',
    "Архивировать", "Нет папок", "Создайте папку, чтобы контакты одной работы были вместе.",
    "Папка по умолчанию собирает записи неназначенных контактов, и её нельзя архивировать.",
    "Нет связанных контактов", "Назначьте контакты заказчика: их записи останутся узнаваемыми.",
    "Назначить контакты", "Контакты для связи", 'Коснитесь контакта, чтобы связать его с "%1$s".',
    "Нет известных контактов: запишите звонок или выберите контакт смены.",
    "Убрать из папки", "Закрыть", "Новая папка", "Переименовать папку", "Название папки",
    "Напр. Северный объект", "%1$d/%2$d", "Напишите название папки.",
    "Папка с таким названием уже есть.", "Цвет", "Цвет %1$d", "Сохранить", "Отмена", "Все",
    "Папка", "Изменить", "Выберите папку", "Основная работа",
]


def xml_escape(s: str) -> str:
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "\\'")


def add_keys(path: Path, values) -> int:
    text = path.read_text(encoding="utf-8")
    existing = set(re.findall(r'<string name="([^"]+)"', text))
    block = []
    for key, value in zip(KEYS, values):
        if key in existing:
            continue
        block.append(f'    <string name="{key}">{xml_escape(value)}</string>')
    if not block:
        return 0
    text = text.replace("</resources>", "\n".join(block) + "\n</resources>")
    path.write_text(text, encoding="utf-8")
    return len(block)


def placeholder_set(text: str):
    return sorted(re.findall(r"%\d+\$[sd]", text))


def main():
    base = (RES / "values" / "strings.xml").read_text(encoding="utf-8")
    it = {m.group(1): m.group(2) for m in re.finditer(r'<string name="(folders_[^"]+)">(.*?)</string>', base, re.S)}
    total = 0
    for lang, values in T.items():
        if len(values) != len(KEYS):
            raise SystemExit(f"{lang}: {len(values)} stringhe invece di {len(KEYS)}")
        for key, value in zip(KEYS, values):
            if placeholder_set(it[key]) != placeholder_set(value):
                raise SystemExit(f"{lang}/{key}: segnaposto diversi da IT ({placeholder_set(it[key])} vs {placeholder_set(value)})")
        folder = RES / ("values" if lang == "it" else f"values-{lang}")
        target = folder / "strings.xml"
        if not target.exists():
            raise SystemExit(f"locale mancante: {target}")
        added = add_keys(target, values)
        print(f"{lang}: +{added}")
        total += added
    print(f"totale stringhe aggiunte: {total}")


if __name__ == "__main__":
    main()
