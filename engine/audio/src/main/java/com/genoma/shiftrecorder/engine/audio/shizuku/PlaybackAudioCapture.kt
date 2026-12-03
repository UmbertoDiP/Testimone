package com.genoma.shiftrecorder.engine.audio.shizuku

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

/** Gate di piattaforma per la playback capture: richiede Android 13 (API 33). */
object PlaybackCapturePolicy {
    const val MIN_SDK = 33

    fun isSupported(sdkInt: Int): Boolean = sdkInt >= MIN_SDK
}

internal class PlaybackAudioCapture(private val context: Context? = null) {

    private var audioRecord: AudioRecord? = null
    private var audioPolicy: Any? = null

    @RequiresApi(Build.VERSION_CODES.Q)
    fun start(sampleRate: Int, channelMask: Int, audioFormat: Int): Boolean {
        return runCatching { build(sampleRate, channelMask, audioFormat) }
            .onFailure {
                Log.e(TAG, "Playback capture non avviata", it)
                stop()
            }
            .getOrDefault(false)
    }

    @SuppressLint("PrivateApi")
    private fun build(sampleRate: Int, channelMask: Int, audioFormat: Int): Boolean {
        // AudioMixingRule/AudioMix/AudioPolicy sono API nascoste: si usano solo per reflection (tecnica scrcpy).
        val mixingRuleClass = Class.forName("android.media.audiopolicy.AudioMixingRule")
        val ruleBuilderClass = Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder")
        val mixClass = Class.forName("android.media.audiopolicy.AudioMix")
        val mixBuilderClass = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
        val policyClass = Class.forName("android.media.audiopolicy.AudioPolicy")
        val policyBuilderClass = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")

        val ruleBuilder = ruleBuilderClass.getConstructor().newInstance()

        val mixRolePlayers = mixingRuleClass.getField("MIX_ROLE_PLAYERS").getInt(null)
        ruleBuilderClass.getMethod("setTargetMixRole", Int::class.javaPrimitiveType)
            .invoke(ruleBuilder, mixRolePlayers)

        val matchUsage = mixingRuleClass.getField("RULE_MATCH_ATTRIBUTE_USAGE").getInt(null)
        ruleBuilderClass.getMethod(
            "addMixRule",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        ).invoke(ruleBuilder, matchUsage, AudioAttributes.USAGE_VOICE_COMMUNICATION)

        runCatching {
            ruleBuilderClass.getMethod("setVoiceCommunicationCaptureAllowed", Boolean::class.javaPrimitiveType)
                .invoke(ruleBuilder, true)
        }.onFailure { Log.w(TAG, "setVoiceCommunicationCaptureAllowed non disponibile: ${it.message}") }

        runCatching {
            ruleBuilderClass.getMethod("allowPrivilegedPlaybackCapture", Boolean::class.javaPrimitiveType)
                .invoke(ruleBuilder, true)
        }.onFailure { Log.w(TAG, "allowPrivilegedPlaybackCapture non disponibile: ${it.message}") }

        val mixingRule = ruleBuilderClass.getMethod("build").invoke(ruleBuilder)

        val outputFormat = AudioFormat.Builder()
            .setEncoding(audioFormat)
            .setSampleRate(sampleRate)
            .setChannelMask(channelMask)
            .build()

        val mixBuilder = mixBuilderClass.getConstructor(mixingRuleClass).newInstance(mixingRule)
        mixBuilderClass.getMethod("setFormat", AudioFormat::class.java).invoke(mixBuilder, outputFormat)
        // LOOP_BACK_RENDER: si cattura il mix continuando a sentirlo in cuffia/altoparlante.
        val routeLoopBack = mixClass.getField("ROUTE_FLAG_LOOP_BACK_RENDER").getInt(null)
        mixBuilderClass.getMethod("setRouteFlags", Int::class.javaPrimitiveType)
            .invoke(mixBuilder, routeLoopBack)
        val mix = mixBuilderClass.getMethod("build").invoke(mixBuilder)

        // Context null: e' il comportamento richiesto dalla policy per il processo shell.
        val policyBuilder = policyBuilderClass.getConstructor(Context::class.java)
            .newInstance(null as Context?)
        policyBuilderClass.getMethod("addMix", mixClass).invoke(policyBuilder, mix)
        val createdPolicy = policyBuilderClass.getMethod("build").invoke(policyBuilder)
        audioPolicy = createdPolicy

        val register = AudioManager::class.java
            .getDeclaredMethod("registerAudioPolicyStatic", policyClass)
            .apply { isAccessible = true }
        val result = register.invoke(null, createdPolicy) as Int
        if (result != 0) {
            audioPolicy = null
            throw IllegalStateException("registerAudioPolicyStatic ha restituito $result")
        }

        // Il sink e' l'unico modo corretto di ottenere l'AudioRecord per questa policy.
        val createSink = policyClass.getMethod("createAudioRecordSink", mixClass)
        val recorder = createSink.invoke(createdPolicy, mix) as? AudioRecord
            ?: throw IllegalStateException("createAudioRecordSink ha restituito null")

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder.release() }
            throw IllegalStateException("AudioRecord playback non inizializzato")
        }

        audioRecord = recorder
        recorder.startRecording()
        return true
    }

    fun read(buffer: ByteArray, offset: Int, size: Int): Int {
        return audioRecord?.read(buffer, offset, size) ?: -1
    }

    fun stop() {
        audioRecord?.let { recorder ->
            try {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Errore stop AudioRecord playback", e)
            } finally {
                recorder.release()
            }
        }
        audioRecord = null
        unregisterPolicy()
    }

    @SuppressLint("PrivateApi")
    private fun unregisterPolicy() {
        val current = audioPolicy ?: return
        audioPolicy = null
        runCatching {
            val policyClass = Class.forName("android.media.audiopolicy.AudioPolicy")
            val unregister = AudioManager::class.java
                .getMethod("unregisterAudioPolicyAsyncStatic", policyClass)
            unregister.invoke(null, current)
        }.onFailure { Log.w(TAG, "unregisterAudioPolicyAsyncStatic fallita: ${it.message}") }
    }

    companion object {
        private const val TAG = "PlaybackAudioCapture"
    }
}
