# Testimone

App Android open source (Kotlin + Jetpack Compose) per la registrazione del turno di lavoro,
distribuita fuori dal Play Store via GitHub Releases e aggiornabile con Obtainium.

- `minSdk = 31`, `targetSdk = 35`, `compileSdk = 35`
- Firma release in CI, APK universale installabile su Nothing Phone (3a) via ADB
- Doppio motore audio: **Standalone** (nessuna dipendenza) e **Enhanced** (Shizuku, UID 2000)

## Moduli

| Modulo Gradle | Ruolo |
|---|---|
| `:engine:audio` | Contratto `CallAudioEngine`, i due motori, failover, AIDL del processo shell |
| `:service:shift` | `ShiftForegroundService`, PIN (Android Keystore), segnali di chiamata, orchestratore |
| `:data:vault` | Room (Data, Ora, Durata, Numero, Nome, Engine, SHA-256), export ZIP/CSV/JSON |
| `:app` | UI Compose, permessi, avvio dei servizi |

## Build

```bash
# JDK 17 e Android SDK 35
./gradlew :app:assembleDebug
./gradlew testDebugUnitTest

# APK di release firmato (le chiavi arrivano da variabili d'ambiente)
export KEYSTORE_FILE=/percorso/release.keystore
export KEYSTORE_PASSWORD=...
export KEY_ALIAS=...
export KEY_PASSWORD=...
./gradlew :app:assembleRelease
```

Senza variabili di firma la build `release` usa la chiave di debug: l'APK si installa ma non e'
adatto alla distribuzione (aggiornamenti Obtainium non validi se la chiave cambia).

## Installazione su dispositivo (USB ADB)

```bash
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -s ShiftShellEngine ShiftShellAudio AndroidRuntime
```

Dopo l'installazione servono questi passaggi, una volta sola:

1. Permessi runtime dall'app (microfono, telefono, registro chiamate, contatti, notifiche).
2. Accessibilita': Impostazioni -> Accessibilita' -> Testimone.
3. Accesso notifiche: Impostazioni -> Notifiche -> Accesso notifiche -> Testimone.
4. (Opzionale, per l'Engine B) Shizuku installato e permesso concesso dall'app.

## Obtainium

Aggiungi in Obtainium l'URL del repository GitHub: l'app prende l'APK dall'ultima release.
La pipeline `.github/workflows/release.yml` pubblica APK + `SHA256SUMS.txt` a ogni tag `v*`.

- Repository: `https://github.com/UmbertoDiP/Testimone` (pubblico)
- Sito: `https://shiftrecorder.pages.dev`
- Ultima release verificata: `v0.2.0`

## Limiti dichiarati (Android 14-16)

- L'Engine A **non** puo' usare `VOICE_CALL` (permesso riservato) e durante una chiamata il
  sistema puo' silenziare la cattura concorrente: registra il parlato ambientale/uplink quando
  il dispositivo lo consente. E' la rete di sicurezza, non il percorso di qualita'.
- L'Engine B cattura `VOICE_CALL` perche' gira con UID 2000 e `CAPTURE_AUDIO_OUTPUT`. Per il
  downlink VoIP (WhatsApp) il passo successivo e' la playback capture con `AudioPolicy`
  (tecnica usata da scrcpy e da ShizuCallRecorder): nel progetto e' predisposta la struttura,
  non ancora implementata.
- La registrazione delle chiamate ha vincoli legali che dipendono dal Paese: l'app non aggira
  il consenso degli interlocutori.

## Documentazione

- `docs/ARCHITECTURE.md` — flusso, failover, modello dati, sicurezza
- `docs/GITHUB-RESEARCH.md` — classi chiave trovate nei repository di riferimento
