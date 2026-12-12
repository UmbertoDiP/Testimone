package com.genoma.shiftrecorder.service.shift

import android.content.Context
import com.genoma.shiftrecorder.data.vault.ContactLabels
import com.genoma.shiftrecorder.data.vault.ForensicHasher
import com.genoma.shiftrecorder.data.vault.RecordingDraft
import com.genoma.shiftrecorder.data.vault.RecordingRenamer
import com.genoma.shiftrecorder.data.vault.VaultRepository
import com.genoma.shiftrecorder.engine.audio.AudioLevelProbe
import com.genoma.shiftrecorder.engine.audio.CaptureOutcome
import com.genoma.shiftrecorder.engine.audio.CaptureRequest
import com.genoma.shiftrecorder.engine.audio.CaptureSource
import com.genoma.shiftrecorder.engine.audio.EngineStart
import com.genoma.shiftrecorder.engine.audio.HybridAudioEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ActiveKind { SIM, VOIP, AMBIENT }

/**
 * Orchestratore del turno: decide quando registrare, con quale motore, e scrive nel vault.
 *
 * Regole:
 *  - si registra solo con turno attivo e PIN sbloccato (o chiamata in entrata per R-888);
 *  - Regola 191: la cattura SIM e' consentita ESCLUSIVAMENTE per chiamate in entrata;
 *  - la chiamata SIM prevale su tutto, il VoIP e' un ingresso separato, l'ambientale e' manuale;
 *  - se il motore cambia a meta' (failover) i segmenti restano legati alla stessa sessione.
 */
class RecordingCoordinator(
    private val appContext: Context,
    private val engines: HybridAudioEngine,
    private val vault: VaultRepository,
    private val signals: CallSignals,
    private val pinGate: ShiftPinGate,
    private val scope: CoroutineScope,
    private val settings: ShiftSettings,
    private val targets: com.genoma.shiftrecorder.data.vault.RecordingTargetRepository,
    private val directory: ContactDirectory,
    private val callLog: CallStateMonitor,
) {

    private val _state = MutableStateFlow(ShiftState(pinConfigured = pinGate.isActive()))
    val state: StateFlow<ShiftState> = _state.asStateFlow()

    private var shiftId: String? = null
    private var shiftRunning: Boolean = false

    private var activeSessionId: String? = null
    private var activeKind: ActiveKind? = null
    private var activeStartedAt: Long = 0L
    private var activeNumber: String? = null
    private var activeContact: String? = null
    private var activeContactSource: String? = null

    /** La cattura in corso e' mutata dal sistema (audio silenzioso): resta scritto nel vault. */
    private var activeSilenced: Boolean = false
    private var silenceWatchdog: Job? = null

    private var lastEvent: String? = null

    // Traccia se la chiamata SIM corrente e' transitata da RINGING (Regola 191).
    @Volatile
    private var simRingingObserved: Boolean = false

    // Ora dello squillo: e' l'ancora con cui si riconosce la riga di CallLog della stessa chiamata.
    @Volatile
    private var simRingingAt: Long = 0L

    // Registratore libero: un gruppo lega le parti della stessa conversazione.
    private var liveGroupId: String? = null
    private var liveTitle: String? = null
    private var liveStartedAt: Long = 0L
    private var liveParts: Int = 0
    @Volatile
    private var liveRunning: Boolean = false
    private var liveToken: String? = null

    /** Fase dell'avvio live: [LivePhase.STARTING] non e' mai pubblicata come attiva. */
    @Volatile
    private var livePhase: LivePhase = LivePhase.IDLE

    /** Ambient chiuso per far posto a una chiamata: si riprende quando la chiamata finisce. */
    @Volatile
    private var ambientWasOn: Boolean = false

    /** Identifica la parte ambientale in corso: se cambia, il giro di rotazione e' vecchio. */
    @Volatile
    private var ambientToken: String? = null

    /** Bordo di salita della chiamata VoIP: una riga di registro per chiamata, non una per update. */
    @Volatile
    private var voipSeen: Boolean = false

    /**
     * Avvio e chiusura di una sessione passano da qui: uno stop richiesto mentre
     * l'avvio e' ancora in volo non si perde (prima veniva scartato e la cattura
     * restava appesa, con il microfono impegnato fino alla chiusura dell'app).
     */
    private val sessionLock = Mutex()

    init {
        scope.launch {
            signals.phase.collect { phase -> onSimPhase(phase) }
        }
        scope.launch {
            signals.voip.collect { active -> onVoipChanged(active) }
        }
        scope.launch {
            engines.state.collect { refreshState() }
        }
    }

    fun refresh() = refreshState()

    fun startShift(restore: Boolean = false): Boolean {
        // `restore` = turno che l'utente aveva gia' avviato: al riavvio riparte senza PIN.
        if (!restore && !pinGate.isOpen()) {
            lastEvent = "PIN richiesto: turno non avviato"
            refreshState()
            return false
        }
        shiftId = "shift-" + System.currentTimeMillis()
        shiftRunning = true
        lastEvent = "Turno avviato"
        refreshState()
        return true
    }

    fun stopShift() {
        if (livePhase != LivePhase.IDLE || liveRunning) {
            // La sessione libera (anche solo in avvio) non e' il turno: si chiude solo dal registratore.
            lastEvent = "Sessione libera in corso: turno non fermato"
            refreshState()
            return
        }
        val endingShift = shiftId ?: "manual"
        shiftRunning = false
        shiftId = null
        ambientToken = null
        lastEvent = "Turno terminato"
        refreshState()
        scope.launch { sessionLock.withLock { finish("Turno terminato", endingShift) } }
    }

    /**
     * Avvio dell'ambient da shell con PIN: verifica il PIN e poi usa lo stesso percorso
     * di [startAmbient]. Non apre l'interfaccia e non richiede il device sbloccato.
     */
    fun startAmbientWithPin(pin: String): Boolean {
        if (!pinGate.unlock(pin)) {
            lastEvent = "PIN errato: ambient non avviato"
            refreshState()
            return false
        }
        return startAmbient()
    }

    fun startAmbient(): Boolean {
        if (!pinGate.isOpen()) {
            lastEvent = "PIN richiesto: registrazione ambientale non avviata"
            refreshState()
            return false
        }
        if (livePhase != LivePhase.IDLE || activeSessionId != null || liveGroupId != null) {
            lastEvent = "Registrazione gia' attiva"
            refreshState()
            return false
        }
        scope.launch {
            sessionLock.withLock {
                begin(ActiveKind.AMBIENT, null, "Registrazione ambientale", "manuale")
            }
        }
        return true
    }

    /**
     * Avvia il registratore libero: una conversazione dal vivo, senza chiamata.
     * Le parti vengono salvate ogni [LIVE_CHUNK_MS] cosi' un crash non porta via tutto.
     */
    fun startLive(title: String): Boolean {
        if (!pinGate.isOpen()) {
            lastEvent = "PIN richiesto: sessione libera non avviata"
            refreshState()
            return false
        }
        if (livePhase != LivePhase.IDLE || activeSessionId != null || liveGroupId != null) {
            lastEvent = "Registrazione gia' attiva"
            refreshState()
            return false
        }
        val cleanTitle = title.trim().ifBlank { "Sessione libera" }.take(80)
        val group = UUID.randomUUID().toString()
        // Avvio in corso: lo stato live resta NON attivo finche' il motore non risponde Started.
        livePhase = LivePhase.STARTING
        liveToken = group
        refreshState()
        scope.launch {
            sessionLock.withLock {
                val started = begin(ActiveKind.AMBIENT, null, cleanTitle, "live")
                if (started == null) {
                    // Il microfono non ha risposto: non si mostra una registrazione che non esiste.
                    if (liveToken == group) liveToken = null
                    livePhase = LivePhase.IDLE
                    lastEvent = "Sessione libera non avviata: microfono non disponibile"
                    refreshState()
                } else if (liveToken == group) {
                    // Motore confermato Started: solo ora lo stato live e' vero.
                    liveGroupId = group
                    liveTitle = cleanTitle
                    liveStartedAt = started.startedAtMs
                    liveParts = 0
                    liveRunning = true
                    livePhase = LivePhase.RUNNING
                    ShiftForegroundService.update("Sessione libera in corso")
                    refreshState()
                    launchLiveChunks(group)
                } else {
                    // Stop richiesto durante l'avvio: si chiude subito la cattura appena partita.
                    finishChunk("Interruzione manuale", shiftId ?: "manual")
                    livePhase = LivePhase.IDLE
                    refreshState()
                }
            }
        }
        return true
    }

    /** Le parti da dieci minuti partono solo dopo l'avvio confermato del motore. */
    private fun launchLiveChunks(group: String) {
        scope.launch {
            while (liveToken == group) {
                delay(LIVE_CHUNK_MS)
                if (liveToken != group) break
                sessionLock.withLock {
                    if (liveToken == group && activeSessionId != null) {
                        finishChunk("Parte completata", shiftId ?: "manual")
                        if (liveToken == group) begin(ActiveKind.AMBIENT, null, liveTitle, "live")
                    }
                }
            }
        }
    }

    /**
     * Una parte ambientale dura [AmbientChunking.CHUNK_MS]: alla scadenza il file si chiude e se ne
     * apre subito uno nuovo. Cosi' non si arriva piu' a un singolo file da 44 MB che va in
     * OutOfMemory in cifratura (misurato il 2026-12-11).
     */
    private fun launchAmbientChunks(token: String) {
        scope.launch {
            delay(AmbientChunking.CHUNK_MS)
            if (ambientToken != token) return@launch
            var restarted = false
            sessionLock.withLock {
                val mine = ambientToken == token && activeSessionId != null &&
                    AmbientChunking.shouldRotate(activeKind, liveGroupId, AmbientChunking.CHUNK_MS)
                if (mine) {
                    appendCaptureLog("rotazione ambientale: parte da 30 minuti completata")
                    finishChunk("Parte ambientale completata", shiftId ?: "manual")
                    if (ambientToken == token) {
                        // Il nuovo begin prende un token nuovo e lancia il suo giro di rotazione.
                        restarted = begin(
                            ActiveKind.AMBIENT,
                            null,
                            "Registrazione ambientale",
                            "manuale",
                        ) != null
                    }
                }
            }
            // Avvio non riuscito (microfono occupato): si smette di girare a vuoto.
            if (!restarted && ambientToken == token) ambientToken = null
        }
    }

    fun stopActive() {
        val shift = shiftId ?: "manual"
        val hadLiveSession = livePhase == LivePhase.RUNNING && liveGroupId != null
        val cancelPendingStart = livePhase == LivePhase.STARTING
        liveRunning = false
        liveToken = null
        ambientToken = null
        // Uno stop durante l'avvio annulla l'avvio: nulla di live viene pubblicato, e la
        // cattura che dovesse comunque partire viene chiusa subito (niente microfono appeso).
        if (cancelPendingStart) livePhase = LivePhase.IDLE
        scope.launch {
            sessionLock.withLock {
                if (activeSessionId != null) finishChunk("Interruzione manuale", shift)
                if (hadLiveSession) {
                    livePhase = LivePhase.IDLE
                    clearLiveFields()
                    lastEvent = "Sessione libera salvata nel registro"
                    refreshState()
                } else if (cancelPendingStart) {
                    refreshState()
                }
            }
        }
    }

    fun onVoipChanged(active: Boolean) {
        refreshState()
        if (active && !voipSeen) {
            // Bordo di salita: una riga per chiamata, con il nome che l'app ha gia' in mano.
            appendCaptureLog("squillo voip caller=${signals.voipCaller.value ?: "-"} live=$livePhase")
        }
        voipSeen = active
        if (active && canAutoRecord()) {
            val caller = signals.voipCaller.value
            scope.launch { sessionLock.withLock { begin(ActiveKind.VOIP, null, caller, "notifica") } }
        } else if (active) {
            // Anche una chiamata VoIP merita il posto dell'ambient: si registra e poi si riprende.
            handleBusyIncoming(kind = ActiveKind.VOIP, source = "notifica")
        } else if (activeKind == ActiveKind.VOIP) {
            scope.launch {
                sessionLock.withLock {
                    finish("Chiamata VoIP terminata", shiftId ?: "manual")
                    resumeAmbientIfNeeded()
                }
            }
        }
    }

    private fun onSimPhase(phase: SimCallPhase) {
        if (phase == SimCallPhase.RINGING) {
            simRingingObserved = true
            simRingingAt = System.currentTimeMillis()
            // Riga durevole: se una chiamata squilla e non parte nulla, qui resta la prova
            // che il segnale e' arrivato (il logcat si azzera, questo file no).
            appendCaptureLog("squillo sim")
            refreshState()
            return
        }
        refreshState()
        if (phase == SimCallPhase.OFFHOOK) {
            val meta = signals.meta.value
            val isInbound = InboundOnlyGuard.isInboundCallAllowed(
                sawRinging = simRingingObserved,
                callLogType = null,
                callTypeLabel = meta.callType,
            )
            if (!isInbound) {
                android.util.Log.w(
                    "ShiftCoordinator",
                    "Regola 191: chiamata non in entrata rifiutata (sawRinging=$simRingingObserved callType=${meta.callType})",
                )
                lastEvent = "Chiamata in uscita ignorata (solo entrata)"
                refreshState()
                return
            }
            if (!canAutoRecord()) {
                // Una registrazione ambientale in corso non deve far perdere la chiamata:
                // si chiude l'ambient, si registra la chiamata e si riprende l'ambient dopo.
                // Con il PIN spento (default) questo ramo prima non girava affatto.
                handleBusyIncoming(kind = ActiveKind.SIM, source = "call-log")
                return
            }
            scope.launch {
                val number = signals.number.value
                if (policyAllows(number)) {
                    sessionLock.withLock {
                        begin(ActiveKind.SIM, number, signals.contact.value, "call-log")
                    }
                } else {
                    lastEvent = "Chiamata esclusa dalla policy (${settings.policy().name})"
                    refreshState()
                }
            }
        } else if (phase == SimCallPhase.IDLE) {
            simRingingObserved = false
            if (activeKind == ActiveKind.SIM) {
                scope.launch {
                    sessionLock.withLock {
                        finish("Chiamata terminata", shiftId ?: "manual")
                        resumeAmbientIfNeeded()
                    }
                }
            }
        }
    }

    /**
     * Chiamata in entrata con il motore gia' occupato: si libera il posto dell'ambient, altrimenti
     * si dichiara il motivo (log durevole + riga in interfaccia). Una chiamata persa non deve mai
     * essere silenziosa: senza questa riga il difetto del 2026-12-10 e' stato invisibile per ore.
     */
    private fun handleBusyIncoming(kind: ActiveKind, source: String) {
        val decision = IncomingCallPolicy.decide(
            canStart = canAutoRecord(),
            ambientPausable = canPauseAmbient(),
            pinBlocked = pinGate.isActive() && !pinGate.isOpen(),
            liveRunning = liveGroupId != null,
        )
        if (decision !is IncomingCallDecision.PauseAmbientThenCapture) {
            val reason = (decision as? IncomingCallDecision.Skip)?.reason ?: "motore occupato"
            noteSkip(kind, reason)
            return
        }
        scope.launch {
            val paused = sessionLock.withLock { pauseAmbientForCapture() }
            if (!paused) {
                noteSkip(kind, "ambient non mettibile in pausa")
                return@launch
            }
            val started = sessionLock.withLock {
                val number = signals.number.value
                if (canAutoRecord() && policyAllows(number)) {
                    // La chiamata in entrata e' gia' confermata dall'OFFHOOK: non si ri-deriva.
                    begin(kind, number, signals.contact.value, source, inboundConfirmed = kind == ActiveKind.SIM)
                } else {
                    null
                }
            }
            if (started == null) sessionLock.withLock { resumeAmbientIfNeeded() }
        }
    }

    private fun noteSkip(kind: ActiveKind, reason: String) {
        val line = "skip kind=$kind reason=$reason live=$livePhase attiva=${activeSessionId != null} " +
            "pin=${pinGate.isActive()} sbloccato=${pinGate.isOpen()}"
        android.util.Log.i("ShiftCoordinator", "chiamata in entrata non registrata: $line")
        appendCaptureLog(line)
        lastEvent = "Chiamata non registrata: $reason"
        refreshState()
    }

    /** L'ambient si puo' mettere in pausa: e' nostro e non e' una sessione libera manuale. */
    private fun canPauseAmbient(): Boolean =
        activeKind == ActiveKind.AMBIENT && activeSessionId != null &&
            livePhase == LivePhase.IDLE && liveGroupId == null

    /**
     * Chiude l'ambient in corso per far posto a una chiamata. Ritorna true se l'ha davvero
     * messo in pausa: una sessione libera (manuale) non si interrompe mai da sola.
     */
    private suspend fun pauseAmbientForCapture(): Boolean {
        if (!canPauseAmbient()) return false
        android.util.Log.i("ShiftCoordinator", "chiamata in entrata: ambient in pausa")
        ambientWasOn = true
        ambientToken = null
        // Solo stop del motore: microfono libero subito, cifratura e hash in background.
        finishChunk("Chiamata in arrivo", shiftId ?: "manual")
        return true
    }

    /** Riprende l'ambient dopo la chiamata, solo se era acceso prima. */
    private suspend fun resumeAmbientIfNeeded() {
        if (!ambientWasOn) return
        ambientWasOn = false
        if (activeSessionId == null && livePhase == LivePhase.IDLE) {
            android.util.Log.i("ShiftCoordinator", "chiamata terminata: riprendo l'ambient")
            begin(ActiveKind.AMBIENT, null, "Registrazione ambientale", "manuale")
        }
    }

    /**
     * Applica la scelta dell'utente: solo selezionati, selezionati + sconosciuti, oppure tutti.
     * Le chiamate senza numero non sono filtrabili e passano sempre.
     */
    private suspend fun policyAllows(number: String?): Boolean {
        val policy = settings.policy()
        if (policy == com.genoma.shiftrecorder.data.vault.RecordingPolicy.ALL) return true
        if (number.isNullOrBlank()) return true
        val selected = runCatching { targets.numbers() }.getOrDefault(emptySet())
        val inAddressBook = runCatching { directory.isInAddressBook(number) }.getOrDefault(true)
        return com.genoma.shiftrecorder.data.vault.RecordingGate.shouldRecord(
            policy = policy,
            number = number,
            selectedNumbers = selected,
            isInAddressBook = inAddressBook,
        )
    }


    /** Registro durevole delle catture (il logcat si azzera): solo metadati, nessun audio. */
    private fun appendCaptureLog(line: String) {
        runCatching {
            val dir = File(appContext.filesDir, "logs").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            File(dir, "capture.log").appendText("$stamp $line\n")
        }
    }

    private fun canAutoRecord(): Boolean =
        // R-888: la cattura della chiamata non dipende dal turno avviato; restano i confini del
        // motore (IDLE), del PIN configurato e della sessione gia' attiva. La finestra di sblocco
        // di 30 minuti non deve far perdere le chiamate in arrivo (difetto del 2026-12-05).
        CallCapturePolicy.canStart(
            engineIdle = livePhase == LivePhase.IDLE,
            // `isOpen`: senza PIN richiesto il cancello e' aperto; con PIN richiesto serve lo sblocco.
            pinConfigured = pinGate.isOpen(),
            hasActiveSession = activeSessionId != null,
        )

    private suspend fun begin(
        kind: ActiveKind,
        number: String?,
        contact: String?,
        contactSource: String,
        inboundConfirmed: Boolean = false,
    ): EngineStart.Started? {
        if (activeSessionId != null) return null

        // Guardia hard Regola 191: mai avviare cattura SIM se non e' confermata chiamata in entrata.
        // `inboundConfirmed` congela la decisione presa all'OFFHOOK: se nel frattempo la chiamata
        // e' finita, lo stato "ho sentito squillare" non e' piu' leggibile e la cattura verrebbe
        // rifiutata a torto (difetto misurato il 2026-12-10 23:03).
        if (kind == ActiveKind.SIM && !inboundConfirmed) {
            val meta = signals.meta.value
            val allowed = InboundOnlyGuard.isInboundCallAllowed(
                sawRinging = simRingingObserved,
                callLogType = null,
                callTypeLabel = meta.callType,
            )
            if (!allowed) {
                android.util.Log.w("ShiftCoordinator", "Regola 191: begin(SIM) bloccato per chiamata non in entrata")
                lastEvent = "Chiamata in uscita bloccata (Regola 191)"
                refreshState()
                return null
            }
        }

        val sessionId = UUID.randomUUID().toString()
        val directory = File(appContext.filesDir, "recordings").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

        // Regola di prodotto: il nome usa tutto cio' che si sa (nome, poi numero, poi il titolo).
        // Un'etichetta generica ("WhatsApp", "Chiamata") non vince mai sul numero.
        var resolvedContact = contact?.takeIf { !ContactLabels.isGeneric(it) }
        var resolvedSource = contactSource
        if (resolvedContact == null && !number.isNullOrBlank()) {
            val fromBook = runCatching { this.directory.nameFor(number) }.getOrNull()
                ?.takeIf { !ContactLabels.isGeneric(it) }
            if (fromBook != null) {
                resolvedContact = fromBook
                resolvedSource = "rubrica"
            }
        }
        val slug = ContactLabels.fileSlug(resolvedContact, number, kind.name)
        val base = File(directory, "${stamp}_${slug}")

        val request = CaptureRequest(
            sessionId = sessionId,
            outputFile = base,
            source = when (kind) {
                // La sorgente VOICE_CALL sul processo shell restituisce silenzio su questo
                // Android (misurato 2026-12-06): la chiamata si registra dal microfono, che
                // ha gia' prodotto file udibili. VOICE_CALL resta disponibile per il futuro.
                ActiveKind.SIM -> CaptureSource.VOICE_RECOGNITION
                ActiveKind.VOIP -> CaptureSource.PLAYBACK
                ActiveKind.AMBIENT -> CaptureSource.VOICE_RECOGNITION
            },
            sampleRate = 16_000,
            channels = 1,
        )

        // Se il motore della chiamata non c'e' (Shizuku non disponibile), si registra il
        // microfono: la chiamata resta nel fascicolo e si puo' riascoltare, invece di sparire.
        var started = engines.start(request)
        if (started !is EngineStart.Started && kind == ActiveKind.SIM) {
            started = engines.start(request.copy(source = CaptureSource.VOICE_RECOGNITION))
            if (started is EngineStart.Started) {
                lastEvent = "Shizuku non disponibile: chiamata registrata dal microfono"
            }
        }
        android.util.Log.i("ShiftCoordinator", "begin kind=$kind base=${base.absolutePath} start=$started")
        if (started is EngineStart.Started) {
            appendCaptureLog(
                "begin kind=$kind source=${request.source.label} engine=${started.engine.label} " +
                    "file=${started.file.name}",
            )
        }
        if (started is EngineStart.Started) {
            activeSessionId = sessionId
            activeKind = kind
            activeStartedAt = started.startedAtMs
            activeNumber = number
            activeContact = resolvedContact
            activeContactSource = resolvedSource
            // Il sistema puo' mutare la cattura: se succede lo si dice subito e resta scritto nella
            // riga del vault, invece di consegnare all'utente un file "che non si sente".
            activeSilenced = CaptureAudibility.isSilenced(appContext)
            if (activeSilenced) {
                android.util.Log.w("ShiftCoordinator", "cattura mutata dal sistema: audio silenzioso")
                appendCaptureLog("avviso kind=$kind cattura mutata dal sistema")
                if (kind == ActiveKind.SIM) SilentCaptureAlert.speakerphoneHint(appContext)
            }
            // Il muting puo' arrivare DOPO: parte quando la chiamata si connette, non prima.
            // Un solo controllo all'inizio lasciava passare file muti senza nessun avviso.
            silenceWatchdog?.cancel()
            silenceWatchdog = scope.launch {
                while (isActive) {
                    delay(2_000)
                    if (!activeSilenced && CaptureAudibility.isSilenced(appContext)) {
                        activeSilenced = true
                        android.util.Log.w("ShiftCoordinator", "cattura mutata durante la sessione")
                        appendCaptureLog("avviso kind=$kind cattura mutata durante la sessione")
                        if (kind == ActiveKind.SIM) SilentCaptureAlert.speakerphoneHint(appContext)
                    }
                }
            }
            // Ambient: parti da 30 minuti, mai un unico file enorme. La sessione libera ha gia'
            // il suo spezzatino (LIVE_CHUNK_MS) e non deve avere due rotazioni in gara.
            if (kind == ActiveKind.AMBIENT && liveToken == null) {
                val token = UUID.randomUUID().toString()
                ambientToken = token
                launchAmbientChunks(token)
            }
            lastEvent = if (activeSilenced) {
                "Registrazione avviata, ma il sistema sta mutando il microfono"
            } else {
                "Registrazione avviata con ${started.engine.label}"
            }
            ShiftForegroundService.update(
                if (activeSilenced) {
                    "Microfono mutato dal sistema: apri Testimone"
                } else {
                    "Registrazione in corso (${started.engine.label})"
                },
            )
            refreshState()
            return started
        } else {
            lastEvent = "Avvio non riuscito: " + when (started) {
                is EngineStart.Unavailable -> started.reason
                is EngineStart.Failed -> started.error
                else -> "motore non disponibile"
            }
            ShiftForegroundService.update("In attesa di chiamate")
            refreshState()
            return null
        }
    }

    private suspend fun finish(reason: String, shift: String) {
        finishChunk(reason, shift)
        clearLiveFields()
        refreshState()
    }

    private fun clearLiveFields() {
        liveGroupId = null
        liveTitle = null
        liveStartedAt = 0L
        liveParts = 0
        liveRunning = false
        livePhase = LivePhase.IDLE
        liveToken = null
    }

    /**
     * Fotografia di una cattura fermata: tutto cio' che serve a scriverla nel vault senza tenere
     * il lock di sessione e senza rileggere stato che nel frattempo puo' essere gia' cambiato.
     */
    private data class StoppedCapture(
        val sessionId: String,
        val kind: ActiveKind?,
        val segments: List<CaptureOutcome>,
        val number: String?,
        val contact: String?,
        val contactSource: String?,
        val anchorMs: Long,
        val callMeta: CallMeta,
        val liveGroupId: String?,
        val liveTitle: String?,
        val silenced: Boolean,
    )

    /**
     * Ferma il motore e chiude la sessione con NESSUNA I/O lenta dentro.
     *
     * Con [finalize] = false il file resta in chiaro: serve quando il microfono deve tornare libero
     * adesso (chiamata in arrivo) e la cifratura puo' aspettare. Misurato il 2026-12-10 23:02:
     * chiudere un ambient da 19,5 MB teneva il lock per 40 secondi, la cattura della chiamata
     * partiva a chiamata finita e la Regola 191 la rifiutava.
     */
    private suspend fun stopSession(finalize: Boolean = true): StoppedCapture? {
        val sessionId = activeSessionId ?: return null
        val kind = activeKind
        val number = activeNumber
        val contact = activeContact
        val contactSource = activeContactSource
        val anchor = simRingingAt.takeIf { it > 0L } ?: activeStartedAt
        val meta = signals.meta.value
        val group = liveGroupId
        val title = liveTitle
        val silenced = activeSilenced

        silenceWatchdog?.cancel()
        silenceWatchdog = null
        engines.stop(finalize = finalize)
        val segments = engines.collectedSegments()

        activeSessionId = null
        activeKind = null
        activeStartedAt = 0L
        activeNumber = null
        activeContact = null
        activeContactSource = null
        activeSilenced = false
        simRingingAt = 0L

        return StoppedCapture(
            sessionId = sessionId,
            kind = kind,
            segments = segments,
            number = number,
            contact = contact,
            contactSource = contactSource,
            anchorMs = anchor,
            callMeta = meta,
            liveGroupId = group,
            liveTitle = title,
            silenced = silenced,
        )
    }

    /**
     * Perche' un file senza audio lo si dice nella riga, con la causa vera e cosa resta comunque.
     * Durante una chiamata cellulare Android riserva il microfono a chi parla: nessuna app di
     * terze parti puo' catturare l'altra voce senza root. Il fascicolo (chi, quando, durata) resta.
     */
    private fun silentNote(kind: ActiveKind?, silent: Boolean): String? {
        if (!silent) return null
        return when (kind) {
            ActiveKind.SIM -> "Audio assente: durante la chiamata Android riserva il microfono alle app di sistema"
            ActiveKind.VOIP -> "Audio assente: l'app della chiamata non consente la cattura dell'audio"
            else -> "Audio assente: il sistema ha mutato il microfono"
        }
    }

    /** Scrive i segmenti nel vault (cifratura, hash della catena, riga). Sempre fuori dal lock. */
    private suspend fun persist(capture: StoppedCapture, reason: String, shift: String) {
        var number = capture.number
        var contact = capture.contact
        var contactSource = capture.contactSource
        var segments = capture.segments

        // Android scrive la riga di CallLog quando la chiamata finisce: qui il numero si puo'
        // ancora recuperare, e il file prende il nome vero invece di restare "SIM".
        if (capture.kind == ActiveKind.SIM && number.isNullOrBlank()) {
            val recent = runCatching { callLog.incomingCallStartedAt(capture.anchorMs) }.getOrNull()
            val found = recent?.number?.takeIf { it.isNotBlank() }
            if (found != null) {
                number = found
                val cached = recent.cachedName?.takeIf { !ContactLabels.isGeneric(it) }
                contact = cached
                    ?: runCatching { directory.nameFor(found) }.getOrNull()
                        ?.takeIf { !ContactLabels.isGeneric(it) }
                contactSource = if (cached != null) "call-log" else "rubrica"
                segments = segments.map { withMetadataName(it, contact, found) }
            }
        }

        // Chiusura crittografica dei segmenti fermati senza finalize: idempotente.
        segments = segments.map { engines.finalizeOutcome(it) }

        android.util.Log.i(
            "ShiftCoordinator",
            "finish reason=$reason session=${capture.sessionId} segments=${segments.size} " +
                segments.joinToString { "${it.engine}:${it.file.name}:${it.bytes}" },
        )
        appendCaptureLog(
            "finish reason=$reason session=${capture.sessionId} " +
                segments.joinToString { "${it.engine}:${it.file.name}:${it.bytes}" },
        )

        // Il contenitore puo' essere valido e i campioni tutti a zero: qui si misura, non si presume.
        val silentFiles: Set<File> = segments.mapNotNull { outcome ->
            val peak = AudioLevelProbe.peakOf(outcome.file)
            if (peak != null && AudioLevelProbe.isSilentPeak(peak)) outcome.file else null
        }.toSet()
        if (silentFiles.isNotEmpty()) {
            appendCaptureLog("avviso sessione=${capture.sessionId} file muti=${silentFiles.size}/${segments.size}")
        }

        var saved = 0
        segments.forEach { outcome ->
            runCatching {
                vault.insert(
                    RecordingDraft(
                        sessionId = capture.sessionId,
                        shiftId = shift,
                        startedAtEpochMs = outcome.startedAtMs,
                        endedAtEpochMs = outcome.endedAtMs,
                        phoneNumber = number,
                        contactName = contact,
                        contactSource = contactSource,
                        engine = outcome.engine.name,
                        source = capture.kind?.name ?: "UNKNOWN",
                        segmentIndex = outcome.segment,
                        interrupted = outcome.interrupted,
                        notes = listOfNotNull(
                            reason,
                            CaptureAudibility.note(capture.silenced),
                            silentNote(capture.kind, silentFiles.contains(outcome.file)),
                        ).joinToString(" · "),
                        file = outcome.file,
                        callType = capture.callMeta.callType,
                        simSlot = capture.callMeta.simSlot,
                        phoneAccount = capture.callMeta.phoneAccount,
                        metadataJson = capture.callMeta.metadataJson,
                        liveGroupId = capture.liveGroupId,
                        liveTitle = capture.liveTitle,
                    ),
                )
                saved++
                if (capture.liveGroupId != null) liveParts++
            }.onFailure {
                lastEvent = "Scrittura vault fallita: ${it.message}"
            }
        }

        lastEvent = if (saved > 0) "Salvati $saved segmenti ($reason)" else "Nessun audio salvato ($reason)"
        ShiftForegroundService.update(
            if (capture.liveGroupId != null) "Sessione libera in corso" else "In attesa di chiamate",
        )
        refreshState()
    }

    /**
     * Chiude la sessione e scrive in background. Nessuna I/O lenta dentro il lock di sessione:
     * cifratura, hash e insert del segmento possono durare decine di secondi su file grandi
     * (misurati 40 s per 19,5 MB) e bloccherebbero una chiamata in arrivo.
     */
    private suspend fun finishChunk(reason: String, shift: String) {
        val capture = stopSession(finalize = false) ?: return
        scope.launch { persist(capture, reason, shift) }
    }

    /**
     * Il file nasce prima di sapere chi chiama: qui prende il nome con nome e numero.
     * Il contenuto non si riscrive: hash uguale prima e dopo, altrimenti si torna indietro.
     */
    private fun withMetadataName(
        outcome: CaptureOutcome,
        contact: String?,
        number: String?,
    ): CaptureOutcome {
        val plan = RecordingRenamer.plan(outcome.file, contact, number, ActiveKind.SIM.name) ?: return outcome
        val applied = RecordingRenamer.apply(plan, expectedSha256 = null) { ForensicHasher.sha256(it) }
        return if (applied.ok) outcome.copy(file = applied.file) else outcome
    }

    private fun refreshState() {
        val engine = engines.state.value
        // Lo stato live nasce dalla decisione pura: e' vero solo a motore confermato Started.
        val live = LiveStatePolicy.view(
            phase = livePhase,
            groupId = liveGroupId,
            startedAtMs = liveStartedAt,
            title = liveTitle,
            parts = liveParts,
        )
        _state.value = ShiftState(
            shiftRunning = shiftRunning,
            pinRequired = pinGate.isRequired(),
            pinConfigured = pinGate.isActive(),
            unlocked = pinGate.isOpen(),
            engineActive = engine.active,
            engineKind = engine.engine?.label,
            shellAvailable = engine.shellAvailable,
            shellReason = engine.shellReason,
            simPhase = signals.phase.value.name,
            voipActive = signals.voip.value,
            lastEvent = lastEvent ?: engine.lastEvent,
            activeSinceEpochMs = activeStartedAt.takeIf { activeSessionId != null },
            accessibilityConnected = signals.accessibilityConnected.value,
            notificationAccess = signals.notificationAccess.value,
            policy = settings.policy().name,
            autoImportWhatsApp = settings.autoImportWhatsApp(),
            liveActive = live.active,
            liveStartedAtEpochMs = live.startedAtEpochMs,
            liveTitle = live.title,
            liveParts = live.parts,
            mode = settings.mode().key,
            alwaysOnActive = ShiftModePolicy.serviceShouldRun(settings.mode(), settings.alwaysOnPaused()),
            alwaysOnPaused = settings.alwaysOnPaused(),
        )
    }

    private companion object {
        /** Ogni parte dura dieci minuti: si salva presto, non si perde una conversazione intera. */
        const val LIVE_CHUNK_MS = 10 * 60_000L
    }
}
