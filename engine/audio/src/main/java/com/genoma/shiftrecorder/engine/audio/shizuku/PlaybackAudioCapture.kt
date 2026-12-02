package com.genoma.shiftrecorder.engine.audio.shizuku

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.util.Log

/** Gate di piattaforma per la playback capture: richiede Android 13 (API 33). */
object PlaybackCapturePolicy {
    const val MIN_SDK = 33

    fun isSupported(sdkInt: Int): Boolean = sdkInt >= MIN_SDK
}

/**
 * Cattura del downlink applicativo (VoIP) tramite AudioPolicy nascosta.
 *
 * Tecnica di riferimento: scrcpy (Apache-2.0). AudioMixingRule/AudioPolicy sono API
 * interne, quindi si usano per reflection. Vincoli misurati:
 *  - AudioPolicy.Builder va costruito con Context null (altrimenti EX_SECURITY);
 *  - la cattura della voce richiede setVoiceCommunicationCaptureAllowed(true)
 *    e il permesso shell CAPTURE_VOICE_COMMUNICATION_OUTPUT;
 *  - il formato del mix e' mono 16 kHz PCM 16 bit come il resto della pipeline.
 */
internal class PlaybackAudioCapture(private val context: Context) {

    companion object {
        private const val TAG = "ShiftPlayback"
    }

    private var record: AudioRecord? = null
    private var policy: Any? = null

    fun start(sampleRate: Int, channels: Int): AudioRecord? {
        if (!PlaybackCapturePolicy.isSupported(android.os.Build.VERSION.SDK_INT)) {
            Log.w(TAG, "Playback capture non supportata su API ${android.os.Build.VERSION.SDK_INT}")
            return null
        }
        return runCatching { build(sampleRate, channels) }
            .onFailure {
                Log.e(TAG, "Playback capture non avviata", it)
                stop()
            }
            .getOrNull()
    }

    fun stop() {
        val current = record
        record = null
        runCatching {
            if (current?.recordingState == AudioRecord.RECORDSTATE_RECORDING) current.stop()
        }
        runCatching { current?.release() }
        unregisterPolicy()
    }

    @SuppressLint("PrivateApi")
    private fun build(sampleRate: Int, channels: Int): AudioRecord {
        val mixingRuleClass = Class.forName("android.media.audiopolicy.AudioMixingRule")
        val ruleBuilderClass = Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder")
        val mixClass = Class.forName("android.media.audiopolicy.AudioMix")
        val mixBuilderClass = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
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
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(
                if (channels >= 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO,
            )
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

        val policyClass = Class.forName("android.media.audiopolicy.AudioPolicy")
        val register = AudioManager::class.java
            .getDeclaredMethod("registerAudioPolicyStatic", policyClass)
            .apply { isAccessible = true }
        val result = register.invoke(null, createdPolicy) as Int
        if (result != 0) {
            throw IllegalStateException("registerAudioPolicyStatic ha restituito $result")
        }
        policy = createdPolicy

        // Il sink e' l'unico modo corretto di ottenere l'AudioRecord per questa policy.
        val createSink = policyClass.getMethod("createAudioRecordSink", mixClass)
        val audioRecord = createSink.invoke(createdPolicy, mix) as? AudioRecord
            ?: throw IllegalStateException("createAudioRecordSink ha restituito null")

        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { audioRecord.release() }
            throw IllegalStateException("AudioRecord playback non inizializzato")
        }

        audioRecord.startRecording()
        record = audioRecord
        return audioRecord
    }

    @SuppressLint("PrivateApi")
    private fun unregisterPolicy() {
        val current = policy ?: return
        policy = null
        runCatching {
            val policyClass = Class.forName("android.media.audiopolicy.AudioPolicy")
            val unregister = AudioManager::class.java
                .getMethod("unregisterAudioPolicyAsyncStatic", policyClass)
            unregister.invoke(null, current)
        }.onFailure { Log.w(TAG, "unregisterAudioPolicyAsyncStatic fallita: ${it.message}") }
    }
}
