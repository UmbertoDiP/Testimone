package com.genoma.shiftrecorder.engine.audio.shizuku

import android.app.Service
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Log
import com.genoma.shiftrecorder.engine.audio.CaptureSource
import java.io.FileOutputStream
import kotlin.system.exitProcess

/**
 * Servizio che viene eseguito da Shizuku nel processo shell (UID 2000).
 *
 * Qui la cattura e' possibile perche' l'UID shell possiede CAPTURE_AUDIO_OUTPUT:
 * VOICE_CALL legge il mix della telefonata, PLAYBACK legge il downlink applicativo
 * (WhatsApp/Telegram) tramite AudioPolicy.
 */
class ShizukuShellAudioService : Service() {

    companion object {
        private const val TAG = "ShiftShellAudio"
    }

    private val lock = Any()
    private var recorder: AudioRecord? = null
    private var playback: PlaybackAudioCapture? = null
    private var worker: Thread? = null

    @Volatile
    private var running: Boolean = false

    private val binder = object : IShellAudioService.Stub() {

        override fun startCapture(
            output: ParcelFileDescriptor?,
            sampleRate: Int,
            channels: Int,
            source: Int,
        ): Int {
            if (output == null) return -1

            synchronized(lock) {
                if (running) return -3

                val stream = try {
                    FileOutputStream(output.fileDescriptor)
                } catch (t: Throwable) {
                    Log.e(TAG, "Descriptor di output non scrivibile", t)
                    return -1
                }

                val record: AudioRecord?
                if (source == CaptureSource.PLAYBACK.nativeValue) {
                    val capture = PlaybackAudioCapture(applicationContext)
                    record = capture.start(sampleRate, channels)
                    if (record == null) {
                        runCatching { stream.close() }
                        Log.e(TAG, "Playback capture non disponibile")
                        return -4
                    }
                    playback = capture
                } else {
                    record = buildRecord(source, sampleRate, channels)
                    if (record == null) {
                        runCatching { stream.close() }
                        return -2
                    }
                    try {
                        record.startRecording()
                    } catch (t: Throwable) {
                        Log.e(TAG, "startRecording fallito", t)
                        runCatching { record.release() }
                        runCatching { stream.close() }
                        return -2
                    }
                }

                recorder = record
                running = true
                worker = Thread({ pump(record, stream) }, "ShiftShellCapture").also { it.start() }
                Log.i(TAG, "Cattura avviata: source=$source rate=$sampleRate ch=$channels")
                return 0
            }
        }

        override fun stopCapture() {
            stopInternal()
        }

        override fun isCapturing(): Boolean = running

        override fun destroy() {
            stopInternal()
            exitProcess(0)
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        stopInternal()
        super.onDestroy()
    }

    private fun buildRecord(source: Int, sampleRate: Int, channels: Int): AudioRecord? {
        val channelMask =
            if (channels >= 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) {
            Log.e(TAG, "getMinBufferSize non valido: $minBuffer")
            return null
        }

        val record = try {
            AudioRecord.Builder()
                .setAudioSource(source)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(channelMask)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(minBuffer * 2, sampleRate * 2 * channels))
                .build()
        } catch (t: Throwable) {
            Log.e(TAG, "AudioRecord non costruito per source=$source", t)
            return null
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord non inizializzato per source=$source")
            runCatching { record.release() }
            return null
        }
        return record
    }

    private fun pump(record: AudioRecord, stream: FileOutputStream) {
        val buffer = ByteArray(8 * 1024)
        try {
            while (running) {
                val read = record.read(buffer, 0, buffer.size)
                if (read > 0) {
                    stream.write(buffer, 0, read)
                } else if (read < 0) {
                    Log.w(TAG, "read() ha restituito $read")
                    break
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Cattura interrotta", t)
        } finally {
            runCatching { stream.flush() }
            runCatching { stream.close() }
        }
    }

    private fun stopInternal() {
        val record: AudioRecord?
        val playbackCapture: PlaybackAudioCapture?
        synchronized(lock) {
            if (!running && recorder == null && playback == null) return
            running = false
            record = recorder
            playbackCapture = playback
            recorder = null
            playback = null
        }
        runCatching { record?.stop() }
        runCatching { worker?.join(1_500) }
        runCatching { record?.release() }
        runCatching { playbackCapture?.stop() }
        worker = null
        Log.i(TAG, "Cattura fermata")
    }
}
