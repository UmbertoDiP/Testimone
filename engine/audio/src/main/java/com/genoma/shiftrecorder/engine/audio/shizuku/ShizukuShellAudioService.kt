package com.genoma.shiftrecorder.engine.audio.shizuku

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.util.Log
import com.genoma.shiftrecorder.engine.audio.shizuku.IShellAudioService
import java.io.FileOutputStream
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean

class ShizukuShellAudioService() : IShellAudioService.Stub() {

    private val capturing = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var playbackCapture: PlaybackAudioCapture? = null
    private var outputPfd: ParcelFileDescriptor? = null

    override fun startCapture(
        sourceType: Int,
        sampleRate: Int,
        channelMask: Int,
        audioFormat: Int,
        output: ParcelFileDescriptor?
    ): Boolean {
        if (output == null) {
            Log.e(TAG, "ParcelFileDescriptor nullo")
            return false
        }
        if (!capturing.compareAndSet(false, true)) {
            Log.w(TAG, "Cattura gia' attiva")
            return false
        }

        outputPfd = try {
            output.dup()
        } catch (e: IOException) {
            Log.e(TAG, "Errore duplicazione ParcelFileDescriptor", e)
            capturing.set(false)
            return false
        }

        return when (sourceType) {
            SOURCE_VOICE_CALL -> startVoiceCallCapture(sampleRate, channelMask, audioFormat)
            SOURCE_PLAYBACK -> startPlaybackCapture(sampleRate, channelMask, audioFormat)
            else -> {
                Log.e(TAG, "Sorgente audio non supportata: $sourceType")
                cleanupResources()
                capturing.set(false)
                false
            }
        }
    }

    override fun stopCapture() {
        if (!capturing.compareAndSet(true, false)) {
            return
        }
        workerThread?.let { thread ->
            try {
                thread.join(JOIN_TIMEOUT_MS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        workerThread = null
        cleanupResources()
    }

    override fun isCapturing(): Boolean = capturing.get()

    private fun startVoiceCallCapture(
        sampleRate: Int,
        channelMask: Int,
        audioFormat: Int
    ): Boolean {
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, channelMask, audioFormat)
        if (minBuffer <= 0) {
            Log.e(TAG, "Dimensione buffer non valida: $minBuffer")
            cleanupResources()
            capturing.set(false)
            return false
        }

        val bufferSize = minBuffer * 2
        val recorder = try {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_CALL)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setChannelMask(channelMask)
                        .setEncoding(audioFormat)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .build()
        } catch (e: Exception) {
            Log.e(TAG, "Errore creazione AudioRecord VOICE_CALL", e)
            cleanupResources()
            capturing.set(false)
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord non inizializzato")
            recorder.release()
            cleanupResources()
            capturing.set(false)
            return false
        }

        audioRecord = recorder
        recorder.startRecording()

        workerThread = Thread({
            writeAudioRecordToFd(recorder, bufferSize)
        }, "ShiftShellAudio-VoiceCall").apply {
            isDaemon = true
            start()
        }
        return true
    }

    private fun startPlaybackCapture(
        sampleRate: Int,
        channelMask: Int,
        audioFormat: Int
    ): Boolean {
        val capture = PlaybackAudioCapture(null)
        playbackCapture = capture
        if (!capture.start(sampleRate, channelMask, audioFormat)) {
            Log.e(TAG, "Avvio PlaybackAudioCapture fallito")
            cleanupResources()
            capturing.set(false)
            return false
        }

        workerThread = Thread({
            writePlaybackToFd(capture)
        }, "ShiftShellAudio-Playback").apply {
            isDaemon = true
            start()
        }
        return true
    }

    private fun writeAudioRecordToFd(recorder: AudioRecord, bufferSize: Int) {
        val buffer = ByteArray(bufferSize)
        try {
            FileOutputStream(outputPfd?.fileDescriptor).use { out ->
                while (capturing.get()) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        out.write(buffer, 0, read)
                    } else if (read < 0) {
                        Log.e(TAG, "Errore lettura AudioRecord: $read")
                        break
                    }
                }
                out.flush()
            }
        } catch (e: IOException) {
            if (capturing.get()) {
                Log.e(TAG, "Errore scrittura PCM VOICE_CALL", e)
            }
        } finally {
            buffer.fill(0)
            capturing.set(false)
            cleanupResources()
        }
    }

    private fun writePlaybackToFd(capture: PlaybackAudioCapture) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        try {
            FileOutputStream(outputPfd?.fileDescriptor).use { out ->
                while (capturing.get()) {
                    val read = capture.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        out.write(buffer, 0, read)
                    } else if (read < 0) {
                        Log.e(TAG, "Errore lettura PlaybackAudioCapture: $read")
                        break
                    }
                }
                out.flush()
            }
        } catch (e: IOException) {
            if (capturing.get()) {
                Log.e(TAG, "Errore scrittura PCM PLAYBACK", e)
            }
        } finally {
            buffer.fill(0)
            capturing.set(false)
            cleanupResources()
        }
    }

    private fun cleanupResources() {
        audioRecord?.let { recorder ->
            try {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Errore stop AudioRecord", e)
            } finally {
                recorder.release()
            }
        }
        audioRecord = null

        playbackCapture?.let { capture ->
            try {
                capture.stop()
            } catch (e: Exception) {
                Log.w(TAG, "Errore stop PlaybackAudioCapture", e)
            }
        }
        playbackCapture = null

        outputPfd?.let { pfd ->
            try {
                pfd.close()
            } catch (e: IOException) {
                Log.w(TAG, "Errore chiusura ParcelFileDescriptor", e)
            }
        }
        outputPfd = null
    }

    companion object {
        private const val TAG = "ShizukuShellAudioSvc"
        private const val SOURCE_VOICE_CALL = 0
        private const val SOURCE_PLAYBACK = 1
        private const val JOIN_TIMEOUT_MS = 2000L
        private const val DEFAULT_BUFFER_SIZE = 4096
    }
}

