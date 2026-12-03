package com.genoma.shiftrecorder.engine.audio

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.media.AudioFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import com.genoma.shiftrecorder.engine.audio.shizuku.IShellAudioService
import com.genoma.shiftrecorder.engine.audio.shizuku.ShizukuShellAudioService
import com.genoma.testimone.bridge.api.BoundedStart
import com.genoma.testimone.bridge.api.BridgeBoundedStart
import com.genoma.testimone.bridge.api.BridgeContract
import kotlinx.coroutines.suspendCancellableCoroutine
import rikka.shizuku.Shizuku
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Engine B - delega la cattura al processo shell (UID 2000) tramite Shizuku.
 *
 * Perche' funziona: il server Shizuku esegue il nostro [ShizukuShellAudioService] nel
 * processo `sh`, che possiede CAPTURE_AUDIO_OUTPUT. La cattura quindi non passa dalle
 * restrizioni delle app di terze parti e vede anche il downlink della chiamata.
 *
 * Il file viene passato come [ParcelFileDescriptor]: il processo shell scrive PCM raw,
 * l'app costruisce il WAV e calcola l'hash sul file finale.
 */
class ShizukuShellEngine(context: Context) : CallAudioEngine {

    companion object {
        private const val TAG = "ShiftShellEngine"
        const val CAPTURE_AUDIO_OUTPUT = "android.permission.CAPTURE_AUDIO_OUTPUT"
        const val SHIZUKU_PERMISSION_REQUEST = 4711
    }

    private val appContext = context.applicationContext
    private val lock = Any()

    private var service: IShellAudioService? = null
    private var descriptor: ParcelFileDescriptor? = null
    private var rawFile: File? = null
    private var finalFile: File? = null
    private var activeRequest: CaptureRequest? = null
    private var startedAtMs: Long = 0
    private var interruptionListener: ((String) -> Unit)? = null
    private val deathHooked = AtomicBoolean(false)

    override val kind: EngineKind = EngineKind.SHIZUKU_SHELL

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, ShizukuShellAudioService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("ShiftShellAudio")
            .debuggable(false)
            .version(1)
    }

    override fun setInterruptionListener(listener: ((String) -> Unit)?) {
        interruptionListener = listener
    }

    override suspend fun availability(): EngineAvailability {
        if (!Shizuku.pingBinder()) {
            return EngineAvailability(false, "Shizuku non in esecuzione o non installato")
        }
        if (Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return EngineAvailability(false, "Permesso Shizuku non concesso all'app")
        }
        val shellPermission = runCatching {
            Shizuku.checkRemotePermission(CAPTURE_AUDIO_OUTPUT)
        }.getOrDefault(android.content.pm.PackageManager.PERMISSION_DENIED)
        return if (shellPermission == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            EngineAvailability(true, "Shell UID 2000 con CAPTURE_AUDIO_OUTPUT")
        } else {
            EngineAvailability(false, "Il processo shell non espone CAPTURE_AUDIO_OUTPUT")
        }
    }

    override suspend fun start(request: CaptureRequest): EngineStart {
        val availability = availability()
        if (!availability.available) {
            return EngineStart.Unavailable(kind, availability.reason)
        }

        val proxy = try {
            when (val connectResult = BridgeBoundedStart.await(BridgeContract.START_TIMEOUT_MS) { connect() }) {
                is BoundedStart.TimedOut -> return EngineStart.Unavailable(
                    kind,
                    "Motore Enhanced senza risposta entro ${BridgeContract.START_TIMEOUT_MS / 1000}s: passo allo Standalone",
                )

                is BoundedStart.Reached -> connectResult.value
            }
        } catch (t: Throwable) {
            return EngineStart.Failed(kind, t.message ?: "Binding Shizuku fallito")
        }

        synchronized(lock) {
            if (activeRequest != null) {
                return EngineStart.Failed(kind, "Cattura gia' attiva")
            }

            val baseFile = EngineFileNames.segment(request.outputFile, request.segment)
            val wav = EngineFileNames.withExtension(baseFile, "wav")
            wav.parentFile?.mkdirs()
            val raw = EngineFileNames.withExtension(baseFile, "pcm")
            runCatching { if (raw.exists()) raw.delete() }

            val pfd = try {
                ParcelFileDescriptor.open(
                    raw,
                    ParcelFileDescriptor.MODE_CREATE or
                        ParcelFileDescriptor.MODE_WRITE_ONLY or
                        ParcelFileDescriptor.MODE_TRUNCATE,
                )
            } catch (t: Throwable) {
                return EngineStart.Failed(kind, "Apertura file di cattura fallita: ${t.message}")
            }

            val started = try {
                proxy.startCapture(
                    request.source.nativeValue,
                    request.sampleRate,
                    request.channels,
                    AudioFormat.ENCODING_PCM_16BIT,
                    pfd,
                )
            } catch (t: Throwable) {
                runCatching { pfd.close() }
                runCatching { raw.delete() }
                return EngineStart.Failed(kind, t.message ?: "Avvio cattura shell fallito")
            }

            if (!started) {
                runCatching { pfd.close() }
                runCatching { raw.delete() }
                return EngineStart.Failed(kind, "Il processo shell ha rifiutato la cattura")
            }

            service = proxy
            descriptor = pfd
            rawFile = raw
            finalFile = wav
            activeRequest = request
            startedAtMs = System.currentTimeMillis()

            hookBinderDeath(proxy)
            Log.i(TAG, "Cattura shell avviata: ${request.source} ${request.sampleRate}Hz")

            return EngineStart.Started(
                sessionId = request.sessionId,
                segment = request.segment,
                engine = kind,
                file = wav,
                startedAtMs = startedAtMs,
            )
        }
    }

    override suspend fun stop(interrupted: Boolean): CaptureOutcome? {
        val outcome: CaptureOutcome? = synchronized(lock) {
            val request = activeRequest
            val wav = finalFile

            if (request == null || wav == null) {
                null
            } else {
                val started = startedAtMs
                val proxy = service
                val pfd = descriptor
                val raw = rawFile

                activeRequest = null
                service = null
                descriptor = null
                rawFile = null
                finalFile = null
                deathHooked.set(false)

                runCatching { proxy?.stopCapture() }
                runCatching { pfd?.close() }

                val endedAt = System.currentTimeMillis()

                val produced = if (raw != null && raw.exists() && raw.length() > 0) {
                    runCatching {
                        WavWriter.finalize(raw, wav, request.sampleRate, request.channels)
                        raw.delete()
                        wav
                    }.getOrNull()
                } else {
                    runCatching { raw?.delete() }
                    null
                }

                if (produced == null || !produced.exists() || produced.length() <= WavWriter.HEADER_SIZE) {
                    runCatching { produced?.delete() }
                    null
                } else {
                    CaptureOutcome(
                        sessionId = request.sessionId,
                        segment = request.segment,
                        engine = kind,
                        file = produced,
                        startedAtMs = started,
                        endedAtMs = endedAt,
                        bytes = produced.length(),
                        interrupted = interrupted,
                    )
                }
            }
        }
        return outcome
    }

    private suspend fun connect(): IShellAudioService = suspendCancellableCoroutine { continuation ->
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder == null) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(IllegalStateException("Shizuku ha restituito un binder nullo"))
                    }
                    return
                }
                val proxy = IShellAudioService.Stub.asInterface(binder)
                if (continuation.isActive) continuation.resume(proxy)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (continuation.isActive) {
                    continuation.resumeWithException(IllegalStateException("Servizio shell disconnesso"))
                } else {
                    interruptionListener?.invoke("shizuku-service-disconnected")
                }
            }
        }

        Handler(Looper.getMainLooper()).post {
            try {
                Shizuku.bindUserService(userServiceArgs, connection)
            } catch (t: Throwable) {
                if (continuation.isActive) {
                    continuation.resumeWithException(t)
                }
            }
        }

        continuation.invokeOnCancellation {
            runCatching { Shizuku.unbindUserService(userServiceArgs, connection, false) }
        }
    }

    private fun hookBinderDeath(proxy: IShellAudioService) {
        if (!deathHooked.compareAndSet(false, true)) return
        runCatching {
            proxy.asBinder().linkToDeath({
                interruptionListener?.invoke("shizuku-binder-died")
            }, 0)
        }.onFailure { Log.w(TAG, "linkToDeath non registrato: ${it.message}") }
    }

    fun requestPermission() {
        if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            runCatching { Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST) }
        }
    }
}
