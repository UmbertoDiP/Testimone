package com.genoma.shiftrecorder.engine.audio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class HybridState(
    val active: Boolean = false,
    val engine: EngineKind? = null,
    val shellAvailable: Boolean = false,
    val shellReason: String = "verifica in corso",
    val segments: Int = 0,
    val lastEvent: String? = null,
)

/**
 * Selettore unico dei motori.
 *
 * Regola di sicurezza: se il motore Enhanced cade durante il turno (binder Shizuku morto,
 * servizio disconnesso, permesso revocato) si passa immediatamente allo Standalone su un
 * nuovo segmento. La chiamata non viene mai fermata per colpa del motore.
 */
class HybridAudioEngine(
    private val standalone: StandaloneAccessibilityEngine,
    private val enhanced: ShizukuShellEngine,
    private val scope: CoroutineScope,
) {

    private val mutex = Mutex()
    private var active: CallAudioEngine? = null
    private var baseRequest: CaptureRequest? = null
    private val outcomes = mutableListOf<CaptureOutcome>()

    private val _state = MutableStateFlow(HybridState())
    val state: StateFlow<HybridState> = _state.asStateFlow()

    init {
        standalone.setInterruptionListener { reason -> onInterruption(EngineKind.STANDALONE, reason) }
        enhanced.setInterruptionListener { reason -> onInterruption(EngineKind.SHIZUKU_SHELL, reason) }
    }

    suspend fun refreshShellAvailability(): EngineAvailability {
        val availability = enhanced.availability()
        _state.update {
            it.copy(shellAvailable = availability.available, shellReason = availability.reason)
        }
        return availability
    }

    suspend fun start(request: CaptureRequest): EngineStart = mutex.withLock {
        if (active != null) {
            return EngineStart.Failed(EngineKind.STANDALONE, "Sessione gia' attiva")
        }

        outcomes.clear()
        baseRequest = request

        val availability = enhanced.availability()
        _state.update {
            it.copy(
                shellAvailable = availability.available,
                shellReason = availability.reason,
                segments = 0,
                lastEvent = null,
            )
        }

        // Regola misurata 2026-12-06: per la sorgente microfono (VOICE_RECOGNITION) si usa
        // lo standalone, l'unico che ha prodotto audio udibile; il processo shell resta
        // per le sorgenti che richiedono privilegi.
        val preferStandalone = request.source == CaptureSource.VOICE_RECOGNITION
        val preferred: CallAudioEngine =
            if (availability.available && !preferStandalone) enhanced else standalone
        val primary = preferred.start(request.copy(segment = 0))
        if (primary is EngineStart.Started) {
            active = preferred
            _state.update {
                it.copy(active = true, engine = preferred.kind, segments = 1, lastEvent = null)
            }
            return primary
        }

        // Il motore preferito non e' partito: si tenta subito l'altro, senza fermare il turno.
        val fallback: CallAudioEngine = if (preferred === enhanced) standalone else enhanced
        val secondary = fallback.start(request.copy(segment = 1))
        if (secondary is EngineStart.Started) {
            active = fallback
            _state.update {
                it.copy(
                    active = true,
                    engine = fallback.kind,
                    segments = 1,
                    lastEvent = "fallback all'avvio: $primary",
                )
            }
            return secondary
        }

        _state.update {
            it.copy(active = false, engine = null, lastEvent = "nessun motore disponibile")
        }
        return primary
    }

    suspend fun stop(interrupted: Boolean = false, finalize: Boolean = true): List<CaptureOutcome> =
        mutex.withLock {
            val current = active
            active = null
            if (current != null) {
                // Con `finalize = false` si libera solo il microfono: la cifratura at-rest la fa
                // il chiamante, fuori dal lock, per non bloccare una chiamata in arrivo.
                val outcome = if (finalize) {
                    current.stop(interrupted)
                } else {
                    current.stopUnfinalized(interrupted)
                }
                outcome?.let { outcomes.add(it) }
            }
            _state.update { it.copy(active = false, engine = null, segments = outcomes.size) }
            baseRequest = null
            return outcomes.toList()
        }

    /** Chiusura lenta (cifratura at-rest) di un segmento fermato con `finalize = false`. */
    suspend fun finalizeOutcome(outcome: CaptureOutcome): CaptureOutcome {
        val engine = when (outcome.engine) {
            EngineKind.STANDALONE -> standalone
            EngineKind.SHIZUKU_SHELL -> enhanced
        }
        return runCatching { engine.finalize(outcome) }.getOrDefault(outcome)
    }

    fun collectedSegments(): List<CaptureOutcome> = outcomes.toList()

    fun requestShizukuPermission() = enhanced.requestPermission()

    private fun onInterruption(kind: EngineKind, reason: String) {
        scope.launch {
            mutex.withLock {
                val current = active ?: return@withLock
                if (current.kind != kind) return@withLock

                val request = baseRequest ?: return@withLock
                current.stop(interrupted = true)?.let { outcomes.add(it) }
                active = null
                _state.update {
                    it.copy(
                        active = false,
                        engine = null,
                        segments = outcomes.size,
                        lastEvent = "failover da ${kind.label}: $reason",
                    )
                }

                val fallback: CallAudioEngine =
                    if (kind == EngineKind.SHIZUKU_SHELL) standalone else enhanced
                val started = fallback.start(request.copy(segment = outcomes.size))
                if (started is EngineStart.Started) {
                    active = fallback
                    _state.update {
                        it.copy(
                            active = true,
                            engine = fallback.kind,
                            segments = outcomes.size,
                            lastEvent = "continua su ${fallback.kind.label} ($reason)",
                        )
                    }
                } else {
                    _state.update {
                        it.copy(active = false, engine = null, lastEvent = "fallover non riuscito: $reason")
                    }
                }
            }
        }
    }
}
