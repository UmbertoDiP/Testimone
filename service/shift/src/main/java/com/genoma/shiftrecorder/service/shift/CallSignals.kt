package com.genoma.shiftrecorder.service.shift

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SimCallPhase { IDLE, RINGING, OFFHOOK }

/**
 * Segnali di chiamata raccolti dai tre ingressi (TelephonyCallback, CallLog,
 * NotificationListener, AccessibilityService). Nessun modulo scrive stato altrove.
 */
class CallSignals {

    private val _phase = MutableStateFlow(SimCallPhase.IDLE)
    val phase: StateFlow<SimCallPhase> = _phase.asStateFlow()

    private val _voip = MutableStateFlow(false)
    val voip: StateFlow<Boolean> = _voip.asStateFlow()

    private val _voipPackage = MutableStateFlow<String?>(null)
    val voipPackage: StateFlow<String?> = _voipPackage.asStateFlow()

    /** Titolo della notifica di chiamata VoIP: e' il nome del contatto o del gruppo. */
    private val _voipCaller = MutableStateFlow<String?>(null)
    val voipCaller: StateFlow<String?> = _voipCaller.asStateFlow()

    private val _number = MutableStateFlow<String?>(null)
    val number: StateFlow<String?> = _number.asStateFlow()

    private val _contact = MutableStateFlow<String?>(null)
    val contact: StateFlow<String?> = _contact.asStateFlow()

    private val _contactSource = MutableStateFlow<String?>(null)
    val contactSource: StateFlow<String?> = _contactSource.asStateFlow()

    private val _foregroundPackage = MutableStateFlow<String?>(null)
    val foregroundPackage: StateFlow<String?> = _foregroundPackage.asStateFlow()

    private val _accessibilityConnected = MutableStateFlow(false)
    val accessibilityConnected: StateFlow<Boolean> = _accessibilityConnected.asStateFlow()

    private val _notificationAccess = MutableStateFlow(false)
    val notificationAccess: StateFlow<Boolean> = _notificationAccess.asStateFlow()

    private val _meta = MutableStateFlow(CallMeta())
    val meta: StateFlow<CallMeta> = _meta.asStateFlow()

    fun setSimPhase(phase: SimCallPhase) {
        _phase.value = phase
        if (phase == SimCallPhase.IDLE) {
            _number.value = null
            _contact.value = null
            _contactSource.value = null
            _meta.value = CallMeta()
        }
    }

    fun setCallMeta(meta: CallMeta) {
        _meta.value = meta
    }

    fun setCaller(number: String?, contact: String?, contactSource: String?) {
        _number.value = number
        _contact.value = contact
        _contactSource.value = contactSource
    }

    /** Azzera il chiamante senza cambiare la fase: una riga vecchia di CallLog non e' la chiamata. */
    fun clearCaller() {
        _number.value = null
        _contact.value = null
        _contactSource.value = null
    }

    fun setVoip(active: Boolean, packageName: String?, caller: String? = null) {
        _voip.value = active
        _voipPackage.value = if (active) packageName else null
        _voipCaller.value = if (active) caller?.trim()?.takeIf { it.isNotEmpty() } else null
    }

    fun setForegroundPackage(packageName: String?) {
        _foregroundPackage.value = packageName
    }

    fun setAccessibilityConnected(connected: Boolean) {
        _accessibilityConnected.value = connected
    }

    fun setNotificationAccess(granted: Boolean) {
        _notificationAccess.value = granted
    }
}

/** Metadati della chiamata che Android espone: si salvano tutti, nessuno si perde. */
data class CallMeta(
    val callType: String = "UNKNOWN",
    val simSlot: Int = -1,
    val phoneAccount: String? = null,
    val metadataJson: String = "{}",
)
