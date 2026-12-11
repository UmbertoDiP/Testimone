package com.genoma.shiftrecorder.service.shift

import android.content.Context
import com.genoma.shiftrecorder.data.vault.OrphanRecordings
import com.genoma.shiftrecorder.data.vault.RecordingDraft
import com.genoma.shiftrecorder.data.vault.RecordingTargetRepository
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.data.vault.VaultRepository
import com.genoma.shiftrecorder.data.vault.groups.GroupRepository
import com.genoma.shiftrecorder.engine.audio.CaptureOutcome
import com.genoma.shiftrecorder.engine.audio.EngineKind
import com.genoma.shiftrecorder.engine.audio.HybridAudioEngine
import com.genoma.shiftrecorder.engine.audio.ShizukuShellEngine
import com.genoma.shiftrecorder.engine.audio.StandaloneAccessibilityEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Composizione delle dipendenze del turno. Un solo punto di inizializzazione,
 * chiamato da Application.onCreate: i service possono assumere lo stato pronto.
 */
object ShiftRuntime {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    var isInitialized: Boolean = false
        private set

    lateinit var vault: VaultRepository
        private set

    lateinit var targets: RecordingTargetRepository
        private set

    lateinit var settings: ShiftSettings
        private set

    lateinit var groups: GroupRepository
        private set

    lateinit var directory: ContactDirectory
        private set

    lateinit var autoImporter: TargetAutoImporter
        private set

    lateinit var engines: HybridAudioEngine
        private set

    lateinit var pinGate: ShiftPinGate
        private set

    lateinit var signals: CallSignals
        private set

    lateinit var coordinator: RecordingCoordinator
        private set

    lateinit var callMonitor: CallStateMonitor
        private set

    lateinit var shizuku: ShizukuShellEngine
        private set

    fun init(context: Context) {
        if (isInitialized) return
        synchronized(this) {
            if (isInitialized) return

            val app = context.applicationContext
            val database = VaultDatabase.get(app)

            // Tutti i DAO che il repository usa davvero: senza `caseDao` la scheda Segnalazioni
            // falliva con "caseDao non collegato" e l'errore arrivava all'utente.
            vault = VaultRepository(
                database.recordingDao(),
                database.messageDao(),
                app,
                database.folderDao(),
                database.caseDao(),
                database.syncDao(),
            )
            groups = GroupRepository(database.groupDao())
            targets = RecordingTargetRepository(database.recordingTargetDao())
            settings = ShiftSettings(app)
            directory = ContactDirectory(app)
            autoImporter = TargetAutoImporter(settings, directory, targets)

            pinGate = ShiftPinGate(app)
            signals = CallSignals()
            shizuku = ShizukuShellEngine(app)
            engines = HybridAudioEngine(
                standalone = StandaloneAccessibilityEngine(app),
                enhanced = shizuku,
                scope = scope,
            )
            callMonitor = CallStateMonitor(app, signals)
            coordinator = RecordingCoordinator(
                appContext = app,
                engines = engines,
                vault = vault,
                signals = signals,
                pinGate = pinGate,
                scope = scope,
                settings = settings,
                targets = targets,
                directory = directory,
                callLog = callMonitor,
            )

            callMonitor.start()
            scope.launch {
                engines.refreshShellAvailability()
                val state = engines.state.value
                android.util.Log.i(
                    "ShiftEngine",
                    "shell disponibile=${state.shellAvailable} motivo=${state.shellReason}",
                )
            }
            scope.launch { runCatching { autoImporter.runIfNeeded() } }
            // Segmenti rimasti su disco senza riga nel vault (crash fra stop del motore e
            // scrittura): si chiudono e si indicizzano all'avvio, nessun audio resta invisibile.
            scope.launch { runCatching { recoverOrphans(app) } }
            // I record vecchi con nome generico prendono il nome dalla rubrica; nessun audio riscritto.
            scope.launch {
                runCatching {
                    val changed = vault.enrichRecordingNames { number -> directory.nameFor(number) }
                    if (changed > 0) {
                        android.util.Log.i("ShiftVault", "nomi completati: $changed schede")
                    }
                }
            }

            isInitialized = true
        }
    }

    /** Rilancia l'auto-import quando l'utente concede il permesso rubrica dopo il primo avvio. */
    suspend fun autoImportIfNeeded(): Int =
        if (isInitialized) runCatching { autoImporter.runIfNeeded() }.getOrDefault(0) else 0

    /**
     * Recupera i segmenti rimasti su disco senza riga nel vault: succede se il processo muore fra
     * lo stop del motore e la scrittura (che ora avviene fuori dal percorso critico). Si chiudono
     * e si indicizzano come registrazioni ambientali dichiarate, mai cancellate.
     */
    private suspend fun recoverOrphans(context: Context) {
        val directory = File(context.filesDir, "recordings")
        val orphans = OrphanRecordings.find(directory, vault.indexedPaths())
        if (orphans.isEmpty()) return
        var recovered = 0
        orphans.forEach { file ->
            runCatching {
                val bytes = file.length()
                if (bytes <= 0L) return@runCatching
                val endedAt = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                val startedAt = endedAt - OrphanRecordings.estimatedDurationMs(bytes)
                val outcome = CaptureOutcome(
                    sessionId = "recovered-" + file.nameWithoutExtension,
                    segment = 0,
                    engine = EngineKind.STANDALONE,
                    file = file,
                    startedAtMs = startedAt,
                    endedAtMs = endedAt,
                    bytes = bytes,
                    interrupted = true,
                )
                val finalized = engines.finalizeOutcome(outcome)
                vault.insert(
                    RecordingDraft(
                        sessionId = outcome.sessionId,
                        shiftId = "manual",
                        startedAtEpochMs = startedAt,
                        endedAtEpochMs = endedAt,
                        phoneNumber = null,
                        contactName = null,
                        contactSource = null,
                        engine = finalized.engine.name,
                        source = "AMBIENT",
                        segmentIndex = 0,
                        interrupted = true,
                        notes = "Recuperato all'avvio",
                        file = finalized.file,
                    ),
                )
                recovered++
            }
        }
        android.util.Log.i("ShiftVault", "segmenti recuperati: $recovered/${orphans.size}")
    }

    fun requestShizukuPermission() {
        if (isInitialized) engines.requestShizukuPermission()
    }

    suspend fun export(includeAudio: Boolean): File = vault.export(includeAudio)
}
