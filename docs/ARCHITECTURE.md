# Architettura — Testimone

## 1. Obiettivo

Registrare il turno lavorativo su Android con una traccia verificabile: ogni file audio ha
data, ora, durata, numero, contatto, motore usato e hash SHA-256 calcolato sul file consegnato.
L'app funziona subito dopo l'installazione (Engine A) e migliora se il dispositivo ha Shizuku
(Engine B), senza mai perdere la chiamata in corso.

## 2. Moduli

```
:app                 UI Compose, permessi, avvio servizi, export/share
  └─ :service:shift  turno, PIN, segnali di chiamata, orchestratore
       ├─ :engine:audio   contratto motori, Engine A, Engine B, failover, AIDL
       └─ :data:vault     Room, hash forense, export ZIP/CSV/JSON
```

| Modulo | Classi chiave |
|---|---|
| `:engine:audio` | `CallAudioEngine`, `StandaloneAccessibilityEngine`, `ShizukuShellEngine`, `HybridAudioEngine`, `ShizukuShellAudioService`, `IShellAudioService`, `WavWriter`, `EngineFileNames` |
| `:service:shift` | `ShiftForegroundService`, `ShiftPinGate`, `RecordingCoordinator`, `CallStateMonitor`, `ShiftAccessibilityService`, `WhatsAppNotificationListener`, `CallSignals`, `ShiftRuntime` |
| `:data:vault` | `RecordingEntity`, `RecordingDao`, `VaultDatabase`, `VaultRepository`, `ForensicHasher`, `ExportPackager`, `CsvEncoder` |
| `:app` | `MainActivity`, `ShiftRoot`, `ShiftViewModel`, `ShiftRecorderTheme` |

## 3. Scelta del motore e failover

```
start(sessione)
   │
   ├─ Engine B disponibile? (Shizuku + permesso + CAPTURE_AUDIO_OUTPUT)
   │      ├─ sì → bind user service (UID 2000) → AudioRecord VOICE_CALL → PCM → WAV
   │      └─ no → Engine A → MediaRecorder VOICE_RECOGNITION/UNPROCESSED → AAC .m4a
   │
   └─ se il motore preferito non parte → si tenta subito l'altro (stesso turno, nuovo segmento)
```

Durante la cattura:

```
binder Shizuku morto / servizio disconnesso / motore in errore
   → HybridAudioEngine chiude il segmento corrente (interrupted = true)
   → apre il segmento successivo con l'altro motore
   → la stessa sessionId resta, il vault salva N righe (una per segmento)
```

La chiamata non viene mai interrotta da un guasto del motore: cambia solo il file che continua.

## 4. Segnali di chiamata

| Ingresso | Cosa dà | Note |
|---|---|---|
| `TelephonyCallback.CallStateListener` | IDLE / RINGING / OFFHOOK in tempo reale | richiede `READ_PHONE_STATE` |
| `CallLog` + `PhoneLookup` | numero e nome contatto | richiede `READ_CALL_LOG` + `READ_CONTACTS` |
| `NotificationListenerService` | chiamata VoIP (WhatsApp/Telegram) da notifica di categoria CALL | richiede accesso notifiche |
| `AccessibilityService` | solo pacchetto in primo piano (Telefono/WhatsApp) | non legge contenuti |

L'orchestratore registra solo con turno attivo **e** PIN sbloccato; il PIN si sblocca per 30 minuti.

## 5. Modello dati

`recordings`:

| Campo | Tipo | Note |
|---|---|---|
| `sessionId` | TEXT | lega i segmenti della stessa chiamata |
| `shiftId` | TEXT | turno di lavoro |
| `startedAtEpochMs` / `endedAtEpochMs` | INTEGER | data e ora reali |
| `durationMs` | INTEGER | durata del segmento |
| `phoneNumber` / `contactName` / `contactSource` | TEXT | numero, nome, origine (`call-log`/`rubrica`/`notifica`) |
| `engine` / `source` | TEXT | `STANDALONE`/`SHIZUKU_SHELL`, sorgente audio |
| `filePath` / `fileSizeBytes` | TEXT/INTEGER | file consegnato |
| `sha256` | TEXT | hash calcolato alla scrittura, non dal chiamante |
| `segmentIndex` / `interrupted` / `notes` | INTEGER/TEXT | failover e motivo |

Export: `shift-vault-<timestamp>.zip` con `recordings.csv`, `recordings.json`,
`manifest.json` (hash per file) e la cartella `audio/`.

## 6. Sicurezza

- **PIN**: HMAC-SHA256(salt || pin) con chiave generata in Android Keystore
  (non esportabile); confronto constant-time; nessun PIN in chiaro su disco.
- **File audio**: restano in `filesDir/recordings` (storage privato dell'app).
- **Export**: passa da `FileProvider` con `FLAG_GRANT_READ_URI_PERMISSION`, nessun path pubblico.
- **Permessi**: runtime concessi dall'utente; accessibilità e notifiche sono opt-in di sistema.
- **Nessuna rete**: il modulo di export produce un archivio locale; l'invio è una scelta dell'utente.

## 7. Limiti reali (Android 14-17)

1. Engine A non può usare `VOICE_CALL`: registra il parlato ambientale, che durante una
   chiamata può essere silenziato dal sistema. È la rete di sicurezza.
2. Engine B con `VOICE_CALL` cattura la telefonata perché gira con UID 2000 e
   `CAPTURE_AUDIO_OUTPUT`.
3. Il **downlink VoIP** richiede playback capture con `AudioPolicy` (`AudioMixingRule`):
   struttura predisposta, implementazione nel prossimo passo (vedi `forge/`).
4. Su Android 14+ il servizio in primo piano con microfono può partire solo mentre l'app è
   visibile: il turno parte dall'interfaccia, non da un broadcast in background.

## 8. Prossimi passi

- Release firmata: `scripts/create-release-keystore.ps1` genera il keystore nel vault e stampa i
  4 secret per GitHub Actions; poi tag `v*` e il workflow pubblica l'APK per Obtainium.
- Test E2E per la chiamata SIM (richiede un secondo numero o un simulatore di chiamata).
- R8 attivo con regole per Room/Shizuku dopo la stabilizzazione.

## 9. Playback capture VoIP (implementata)

`PlaybackAudioCapture` (nel modulo `:engine:audio`, package `shizuku`) usa la tecnica di scrcpy
(Apache-2.0) per il downlink applicativo:

```
AudioMixingRule.Builder
  .setTargetMixRole(MIX_ROLE_PLAYERS)
  .addMixRule(RULE_MATCH_ATTRIBUTE_USAGE, USAGE_VOICE_COMMUNICATION)
  .setVoiceCommunicationCaptureAllowed(true)
  .allowPrivilegedPlaybackCapture(true)
        ↓
AudioMix.Builder(rule).setFormat(PCM16, sampleRate, CHANNEL_IN_*).setRouteFlags(ROUTE_FLAG_LOOP_BACK_RENDER)
        ↓
AudioPolicy.Builder(null).addMix(mix).build()
        ↓
AudioManager.registerAudioPolicyStatic(policy)   # richiede UID 2000
        ↓
AudioPolicy.createAudioRecordSink(mix) → AudioRecord
```

Vincoli verificati: `AudioPolicy.Builder` vuole `Context` **null** (altrimenti `EX_SECURITY`);
`createAudioRecordSink` è l'unico modo corretto di ottenere l'`AudioRecord` (il `Builder` non ha
`setAudioAttributes`); serve API 33+ e il permesso shell `CAPTURE_VOICE_COMMUNICATION_OUTPUT`.
Se la policy non si registra, il servizio risponde `-4` e il failover passa allo Standalone
senza interrompere il turno (`PlaybackCapturePolicy` + test unitario sul gate).

