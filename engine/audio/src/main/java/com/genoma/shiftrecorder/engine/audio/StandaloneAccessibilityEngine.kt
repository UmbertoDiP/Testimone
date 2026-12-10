package com.genoma.shiftrecorder.engine.audio

import android.Manifest
import android.content.Context
import android.media.MediaRecorder
import androidx.annotation.RequiresPermission
import java.io.File

/**
 * Engine A - nessuna dipendenza esterna.
 *
 * Cattura dal microfono con una sorgente che non applica elaborazione vocale
 * (VOICE_RECOGNITION / UNPROCESSED) e codifica in AAC dentro un contenitore MP4.
 *
 * Limite di piattaforma (dichiarato, non aggirato): da Android 10 le app di terze parti
 * non possono usare VOICE_CALL e la cattura concorrente durante una chiamata puo'
 * essere silenziata dal sistema. L'engine resta quindi la rete di sicurezza, non il
 * percorso di qualita' per le chiamate.
 */
class StandaloneAccessibilityEngine(context: Context) : CallAudioEngine {

    private val appContext = context.applicationContext
    private val lock = Any()

    private var recorder: MediaRecorder? = null
    private var activeRequest: CaptureRequest? = null
    private var activeFile: File? = null
    private var startedAtMs: Long = 0
    private var interruptionListener: ((String) -> Unit)? = null

    override val kind: EngineKind = EngineKind.STANDALONE

    override suspend fun availability(): EngineAvailability =
        EngineAvailability(
            available = true,
            reason = "Cattura microfono disponibile senza privilegi (sorgente non processata)",
        )

    override fun setInterruptionListener(listener: ((String) -> Unit)?) {
        interruptionListener = listener
    }

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    override suspend fun start(request: CaptureRequest): EngineStart = synchronized(lock) {
        if (recorder != null) {
            return EngineStart.Failed(kind, "Cattura gia' attiva")
        }

        val baseFile = EngineFileNames.segment(request.outputFile, request.segment)
        val target: File = EngineFileNames.withExtension(baseFile, "m4a")
        target.parentFile?.mkdirs()

        val created = MediaRecorder(appContext)
        try {
            created.setAudioSource(request.source.standaloneSafe().nativeValue)
            created.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            created.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            created.setAudioChannels(request.channels)
            created.setAudioSamplingRate(request.sampleRate)
            created.setAudioEncodingBitRate(64_000)
            created.setOutputFile(target)
            created.prepare()
            created.start()

            recorder = created
            activeRequest = request
            activeFile = target
            startedAtMs = System.currentTimeMillis()

            EngineStart.Started(
                sessionId = request.sessionId,
                segment = request.segment,
                engine = kind,
                file = target,
                startedAtMs = startedAtMs,
            )
        } catch (t: Throwable) {
            runCatching { created.release() }
            runCatching { if (target.exists() && target.length() == 0L) target.delete() }
            EngineStart.Failed(kind, t.message ?: t::class.java.simpleName)
        }
    }

    override suspend fun stop(interrupted: Boolean): CaptureOutcome? {
        val outcome = stopUnfinalized(interrupted) ?: return null
        return finalize(outcome)
    }

    /**
     * Chiude il recorder e restituisce il file ancora in chiaro. La cifratura at-rest e' un lavoro
     * lento (misurati ~22 s su 19,5 MB su questo telefono) e va fatta fuori dal percorso critico:
     * qui si libera solo il microfono.
     */
    override suspend fun stopUnfinalized(interrupted: Boolean): CaptureOutcome? = synchronized(lock) {
        val rec = recorder ?: return null
        val request = activeRequest ?: return null
        val recorded = activeFile
        recorder = null
        activeRequest = null
        activeFile = null

        val endedAt = System.currentTimeMillis()
        var stopFailure: String? = null
        runCatching { rec.stop() }
            .onFailure { stopFailure = it.message ?: it::class.java.simpleName }
        runCatching { rec.release() }

        val file = recorded ?: EngineFileNames.withExtension(
            EngineFileNames.segment(request.outputFile, request.segment),
            "m4a",
        )
        android.util.Log.i(
            "ShiftStandalone",
            "stop: file=${file?.absolutePath} exists=${file?.exists()} length=${file?.length()} " +
                "failure=$stopFailure",
        )
        if (file == null || !file.exists() || file.length() == 0L) {
            runCatching { file?.delete() }
            return null
        }

        CaptureOutcome(
            sessionId = request.sessionId,
            segment = request.segment,
            engine = kind,
            file = file,
            startedAtMs = startedAtMs,
            endedAtMs = endedAt,
            bytes = file.length(),
            interrupted = interrupted,
        )
    }

    override suspend fun finalize(outcome: CaptureOutcome): CaptureOutcome {
        val file = outcome.file
        if (!file.exists() || file.length() == 0L) return outcome
        if (runCatching { com.genoma.shiftrecorder.data.vault.crypto.SecureFileStore.isEncrypted(file) }
                .getOrDefault(false)
        ) {
            return outcome
        }
        val plaintextBytes = file.length()
        runCatching {
            com.genoma.shiftrecorder.data.vault.crypto.SecureFileStore.encryptInPlace(file)
        }.onFailure { err ->
            android.util.Log.e("ShiftStandalone", "Cifratura at-rest fallita per ${file.name}", err)
        }
        return outcome.copy(bytes = plaintextBytes)
    }
}
