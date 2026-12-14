package com.genoma.shiftrecorder.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.OpenableColumns
import androidx.biometric.BiometricManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.genoma.shiftrecorder.BuildConfig
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.security.AppLock
import com.genoma.shiftrecorder.cloud.CheckoutResult
import com.genoma.shiftrecorder.cloud.CloudBackupCoordinator
import com.genoma.shiftrecorder.cloud.CloudPrefs
import com.genoma.shiftrecorder.cloud.CloudRuntime
import com.genoma.shiftrecorder.cloud.ConsumeResult
import com.genoma.shiftrecorder.cloud.EntitlementState
import com.genoma.shiftrecorder.cloud.PremiumClient
import com.genoma.shiftrecorder.data.backup.SyncApiClient
import com.genoma.shiftrecorder.data.vault.groups.ContactSignal
import com.genoma.shiftrecorder.data.vault.groups.GroupEntity
import com.genoma.shiftrecorder.data.vault.groups.ThreadSignal
import com.genoma.shiftrecorder.data.vault.wallet.CoinPolicy
import com.genoma.shiftrecorder.data.vault.FolderContactEntity
import com.genoma.shiftrecorder.data.vault.FolderEntity
import com.genoma.shiftrecorder.data.vault.FoldersRepository
import com.genoma.shiftrecorder.data.vault.ContactLabels
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.data.vault.MediaKinds
import com.genoma.shiftrecorder.data.vault.NumberMatcher
import com.genoma.shiftrecorder.data.vault.RecordingPolicy
import com.genoma.shiftrecorder.data.vault.RecordingTargetEntity
import com.genoma.shiftrecorder.data.vault.ImportBatchEntity
import com.genoma.shiftrecorder.data.vault.ImportSummary
import com.genoma.shiftrecorder.data.vault.MessageCountByThread
import com.genoma.shiftrecorder.data.vault.MessageEntity
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.data.vault.RecordingGrouping
import com.genoma.shiftrecorder.engine.audio.shizuku.ShizukuGuide
import com.genoma.shiftrecorder.importer.SmsImporter
import com.genoma.shiftrecorder.service.shift.ContactEntry
import com.genoma.shiftrecorder.service.shift.ShiftForegroundService
import com.genoma.shiftrecorder.service.shift.ShiftMode
import com.genoma.shiftrecorder.service.shift.ShiftRuntime
import com.genoma.shiftrecorder.service.shift.ShiftState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class MessagesSection(val key: String) {
    CALLS("CALLS"),
    WHATSAPP("WHATSAPP"),
}

enum class CallMediaFilter(val key: String) {
    ALL("ALL"),
    AUDIO("AUDIO"),
}

enum class WhatsAppMediaFilter(val key: String) {
    ALL("ALL"),
    TEXT("TEXT"),
    AUDIO("AUDIO"),
    VIDEO("VIDEO"),
    IMAGE("IMAGE"),
    DOCUMENT("DOCUMENT"),
}

/** Ordine dei thread WhatsApp: i tre modi che i dati permettono senza campi nuovi. */
enum class WhatsAppSort(val key: String) {
    NEWEST("NEWEST"),
    OLDEST("OLDEST"),
    BUSIEST("BUSIEST"),
}

/** Categoria di una registrazione: una chiamata non e' un pezzo di ambient ne' una sessione libera. */
enum class RecordingCategory(val key: String) {
    CALLS("CALLS"),
    AMBIENT("AMBIENT"),
    LIVE("LIVE"),
}

/** Le tre liste separate del registro. */
data class RecordingPartition(
    val calls: List<RecordingEntity> = emptyList(),
    val ambient: List<RecordingEntity> = emptyList(),
    val live: List<RecordingEntity> = emptyList(),
)

/**
 * Funzioni pure di classificazione e filtro per Chiamate e WhatsApp, testabili in JVM pura.
 */
object MessagesFilterEngine {

    fun classifyMessageKind(msg: MessageEntity): WhatsAppMediaFilter {
        val explicit = msg.mediaKind?.trim()?.uppercase(Locale.ROOT)
        when (explicit) {
            "AUDIO", "VOICE", "PTT" -> return WhatsAppMediaFilter.AUDIO
            "VIDEO" -> return WhatsAppMediaFilter.VIDEO
            "IMAGE", "PHOTO", "STICKER" -> return WhatsAppMediaFilter.IMAGE
            "DOCUMENT", "DOC", "FILE", "PDF" -> return WhatsAppMediaFilter.DOCUMENT
            "TEXT" -> return WhatsAppMediaFilter.TEXT
        }

        val mime = msg.mediaMime?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (mime.isNotEmpty()) {
            return when {
                mime.startsWith("audio/") -> WhatsAppMediaFilter.AUDIO
                mime.startsWith("video/") -> WhatsAppMediaFilter.VIDEO
                mime.startsWith("image/") -> WhatsAppMediaFilter.IMAGE
                mime.startsWith("text/") -> WhatsAppMediaFilter.TEXT
                else -> WhatsAppMediaFilter.DOCUMENT
            }
        }

        val fileName = msg.mediaName?.takeIf { it.isNotBlank() }
            ?: msg.mediaPath?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        if (fileName != null) {
            val fromName = runCatching { MediaKinds.fromName(fileName) }.getOrNull()?.kind?.uppercase(Locale.ROOT)
            when (fromName) {
                "AUDIO" -> return WhatsAppMediaFilter.AUDIO
                "VIDEO" -> return WhatsAppMediaFilter.VIDEO
                "IMAGE" -> return WhatsAppMediaFilter.IMAGE
                "DOCUMENT" -> return WhatsAppMediaFilter.DOCUMENT
            }
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            when (ext) {
                "opus", "ogg", "oga", "m4a", "mp3", "aac", "wav", "amr" -> return WhatsAppMediaFilter.AUDIO
                "mp4", "webm", "3gp", "mkv", "mov" -> return WhatsAppMediaFilter.VIDEO
                "jpg", "jpeg", "png", "webp", "gif", "heic" -> return WhatsAppMediaFilter.IMAGE
                "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "zip", "txt", "csv" -> return WhatsAppMediaFilter.DOCUMENT
            }
        }

        if (msg.media) return WhatsAppMediaFilter.DOCUMENT
        return WhatsAppMediaFilter.TEXT
    }

    /** Una registrazione e' una chiamata solo se nasce da SIM o VoIP: l'ambient e le sessioni libere sono audio, non telefonate. */
    fun isCallSource(source: String): Boolean {
        val normalized = source.trim().uppercase(Locale.ROOT)
        return normalized == "SIM" || normalized == "VOIP"
    }

    fun categoryOf(record: RecordingEntity): RecordingCategory = when {
        isCallSource(record.source) -> RecordingCategory.CALLS
        !record.liveGroupId.isNullOrBlank() -> RecordingCategory.LIVE
        else -> RecordingCategory.AMBIENT
    }

    /** Divide il registro in chiamate / ambientali / sessioni libere: la UI non decide piu' da sola cosa sia una chiamata. */
    fun partitionRecordings(
        records: List<RecordingEntity>,
        dayStartMs: Long? = null,
    ): RecordingPartition {
        val byDay = if (dayStartMs == null) {
            records
        } else {
            val endMs = dayStartMs + 24L * 60 * 60 * 1000
            records.filter { it.startedAtEpochMs in dayStartMs until endMs }
        }
        val calls = mutableListOf<RecordingEntity>()
        val ambient = mutableListOf<RecordingEntity>()
        val live = mutableListOf<RecordingEntity>()
        for (record in byDay) {
            when (categoryOf(record)) {
                RecordingCategory.CALLS -> calls += record
                RecordingCategory.AMBIENT -> ambient += record
                RecordingCategory.LIVE -> live += record
            }
        }
        return RecordingPartition(calls = calls, ambient = ambient, live = live)
    }

    fun filterCalls(
        recordings: List<RecordingEntity>,
        filter: CallMediaFilter,
        dayStartMs: Long? = null,
    ): List<RecordingEntity> {
        val calls = partitionRecordings(recordings, dayStartMs).calls
        return when (filter) {
            CallMediaFilter.ALL, CallMediaFilter.AUDIO -> calls
        }
    }

    fun countCalls(
        recordings: List<RecordingEntity>,
        dayStartMs: Long? = null,
    ): Map<CallMediaFilter, Int> {
        val total = partitionRecordings(recordings, dayStartMs).calls.size
        return mapOf(
            CallMediaFilter.ALL to total,
            CallMediaFilter.AUDIO to total,
        )
    }

    fun whatsAppMessagesOnly(
        messages: List<MessageEntity>,
        dayStartMs: Long? = null,
    ): List<MessageEntity> {
        val wa = messages.filter { it.kind.equals("WHATSAPP", ignoreCase = true) }
        return if (dayStartMs == null) {
            wa
        } else {
            val endMs = dayStartMs + 24L * 60 * 60 * 1000
            wa.filter { it.sentAtEpochMs in dayStartMs until endMs }
        }
    }

    fun filterWhatsApp(
        messages: List<MessageEntity>,
        filter: WhatsAppMediaFilter,
        dayStartMs: Long? = null,
        query: String = "",
        onlyMedia: Boolean = false,
        onlyUnread: Boolean = false,
    ): List<MessageEntity> {
        val base = whatsAppMessagesOnly(messages, dayStartMs)
        val withMedia = if (onlyMedia) base.filter { hasMedia(it) } else base
        // "Non letto" e' un campo vero del vault (readAtEpochMs), non una deduzione dalla UI.
        val unread = if (onlyUnread) withMedia.filter { it.readAtEpochMs == null } else withMedia
        val searched = unread.filter { matchesQuery(it, query) }
        if (filter == WhatsAppMediaFilter.ALL) return searched
        return searched.filter { classifyMessageKind(it) == filter }
    }

    fun countUnread(messages: List<MessageEntity>, dayStartMs: Long? = null): Int =
        whatsAppMessagesOnly(messages, dayStartMs).count { it.readAtEpochMs == null }

    /** Il testo o il contatto contengono la ricerca: entrambe le strade, nessun campo inventato. */
    fun matchesQuery(msg: MessageEntity, query: String): Boolean {
        val needle = query.trim()
        if (needle.isEmpty()) return true
        return msg.body.contains(needle, ignoreCase = true) ||
            msg.threadTitle.contains(needle, ignoreCase = true) ||
            msg.sender?.contains(needle, ignoreCase = true) == true
    }

    fun hasMedia(msg: MessageEntity): Boolean =
        msg.media || !msg.mediaName.isNullOrBlank() || !msg.mediaPath.isNullOrBlank()

    fun countWhatsApp(
        messages: List<MessageEntity>,
        dayStartMs: Long? = null,
        query: String = "",
        onlyMedia: Boolean = false,
        onlyUnread: Boolean = false,
    ): Map<WhatsAppMediaFilter, Int> {
        // I numeri dei chip seguono gli stessi filtri delle liste: un filtro attivo non deve
        // mostrare conteggi piu' alti di quello che l'utente vede davvero.
        val base = whatsAppMessagesOnly(messages, dayStartMs)
            .filter {
                matchesQuery(it, query) && (!onlyMedia || hasMedia(it)) &&
                    (!onlyUnread || it.readAtEpochMs == null)
            }
        val counts = mutableMapOf(
            WhatsAppMediaFilter.ALL to base.size,
            WhatsAppMediaFilter.TEXT to 0,
            WhatsAppMediaFilter.AUDIO to 0,
            WhatsAppMediaFilter.VIDEO to 0,
            WhatsAppMediaFilter.IMAGE to 0,
            WhatsAppMediaFilter.DOCUMENT to 0,
        )
        for (msg in base) {
            val kind = classifyMessageKind(msg)
            counts[kind] = (counts[kind] ?: 0) + 1
        }
        return counts
    }

    /**
     * Chiamate raggruppate per contatto: la chiave e' il numero quando c'e', altrimenti il nome.
     * Dentro il gruppo le piu' recenti stanno in cima; i gruppi sono in ordine alfabetico.
     */
    fun groupCalls(
        recordings: List<RecordingEntity>,
        filter: CallMediaFilter = CallMediaFilter.ALL,
        dayStartMs: Long? = null,
        unknown: String = ContactLabels.UNKNOWN,
    ): List<CallContactGroup> =
        filterCalls(recordings, filter, dayStartMs)
            .groupBy { record ->
                val number = usefulNumber(record.phoneNumber)
                number?.let { "n:" + NumberMatcher.normalize(it) }
                    ?: "t:" + ContactLabels.display(record.contactName, null, record.liveTitle, unknown)
                        .lowercase(Locale.ROOT)
            }
            .map { (key, rows) ->
                CallContactGroup(
                    key = key,
                    title = rows.firstNotNullOfOrNull {
                        ContactLabels.displayOrNull(it.contactName, it.phoneNumber, it.liveTitle)
                    } ?: unknown,
                    number = rows.firstNotNullOfOrNull { r -> usefulNumber(r.phoneNumber) },
                    records = rows.sortedByDescending { it.startedAtEpochMs },
                )
            }
            .sortedWith(
                compareBy(
                    { it.title.lowercase(Locale.ROOT) },
                    { it.records.firstOrNull()?.startedAtEpochMs ?: 0L },
                ),
            )

    /** Messaggi raggruppati per thread, con ricerca, solo-media, solo-non-letti e ordinamento combinabili. */
    fun groupWhatsApp(
        messages: List<MessageEntity>,
        filter: WhatsAppMediaFilter = WhatsAppMediaFilter.ALL,
        dayStartMs: Long? = null,
        unknown: String = ContactLabels.UNKNOWN,
        query: String = "",
        onlyMedia: Boolean = false,
        onlyUnread: Boolean = false,
        sort: WhatsAppSort = WhatsAppSort.NEWEST,
    ): List<MessageThreadGroup> {
        val groups = filterWhatsApp(messages, filter, dayStartMs, query, onlyMedia, onlyUnread)
            .groupBy { it.threadKey.ifBlank { it.threadTitle } }
            .map { (key, rows) ->
                MessageThreadGroup(
                    key = key,
                    title = rows.firstNotNullOfOrNull { r -> ContactLabels.displayOrNull(r.threadTitle, null, null) }
                        ?: unknown,
                    messages = rows.sortedByDescending { it.sentAtEpochMs },
                )
            }
        return when (sort) {
            WhatsAppSort.NEWEST -> groups.sortedByDescending { it.messages.firstOrNull()?.sentAtEpochMs ?: 0L }
            WhatsAppSort.OLDEST -> groups.sortedBy { it.messages.firstOrNull()?.sentAtEpochMs ?: 0L }
            WhatsAppSort.BUSIEST -> groups.sortedWith(
                compareByDescending<MessageThreadGroup> { it.messages.size }
                    .thenByDescending { it.messages.firstOrNull()?.sentAtEpochMs ?: 0L },
            )
        }
    }

    /** Quante righe restano dopo i filtri: il numero mostrato in testa alla lista. */
    fun countWhatsAppResults(groups: List<MessageThreadGroup>): Int = groups.sumOf { it.messages.size }

    private fun usefulNumber(raw: String?): String? =
        raw?.takeIf { it.isNotBlank() && !ContactLabels.isGeneric(it) }
}

/** Chiamate dello stesso contatto (numero quando c'e', altrimenti nome o titolo). */
data class CallContactGroup(
    val key: String,
    val title: String,
    val number: String?,
    val records: List<RecordingEntity>,
)

/** Messaggi dello stesso thread WhatsApp. */
data class MessageThreadGroup(
    val key: String,
    val title: String,
    val messages: List<MessageEntity>,
)

class ShiftViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val runtime = ShiftRuntime

    val state: StateFlow<ShiftState> = runtime.coordinator.state

    val recordings: StateFlow<List<RecordingEntity>> = runtime.vault.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Registrazioni con una trascrizione pubblicabile: la lista mostra l'icona. */
    val transcribedRecordingIds: StateFlow<Set<Long>> =
        VaultDatabase.get(appContext).transcriptDao().observeReadyRecordingIds()
            .map { ids -> ids.toSet() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val targets: StateFlow<List<RecordingTargetEntity>> = runtime.targets.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val folders: StateFlow<List<FolderEntity>> = runtime.vault.observeFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Fascicolo di ogni contatto (chiave contatto -> id fascicolo). Il calendario filtra
     * su questa mappa, quindi si aggiorna da sola appena un contatto cambia fascicolo.
     */
    val contactFolders: StateFlow<Map<String, String>> = folders
        .flatMapLatest { list ->
            if (list.isEmpty()) {
                flowOf(emptyMap())
            } else {
                combine(
                    list.map { folder ->
                        runtime.vault.observeFolderContacts(folder.id)
                            .map { links -> links.associate { it.contactKey to folder.id } }
                    },
                ) { maps ->
                    maps.fold(emptyMap<String, String>()) { acc, map -> acc + map }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    // Gruppi: confermati e suggerimenti vivono nel repository locale, la UI li osserva.
    val confirmedGroups: StateFlow<List<GroupEntity>> = runtime.groups.observeConfirmed()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val groupSuggestions: StateFlow<List<GroupEntity>> = runtime.groups.observePendingSuggestions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _contactsPermissionGranted = MutableStateFlow(false)
    val contactsPermissionGranted: StateFlow<Boolean> = _contactsPermissionGranted.asStateFlow()

    private val _devices = MutableStateFlow<List<DeviceItemUi>>(emptyList())
    val devices: StateFlow<List<DeviceItemUi>> = _devices.asStateFlow()

    val isAdmin: Boolean get() = CloudPrefs(appContext).role == "admin"

    private val _appLockState = MutableStateFlow(buildInitialAppLockState())
    val appLockState: StateFlow<AppLock.State> = _appLockState.asStateFlow()

    private fun buildInitialAppLockState(): AppLock.State {
        val current = runtime.coordinator.state.value
        val bioAvailable = detectBiometricOrCredentialAvailable()
        val initialDecision = AppLock.required(
            elapsedMs = null,
            timeoutMs = AppLock.DEFAULT_TIMEOUT_MS,
            biometricAvailable = bioAvailable,
        )
        return AppLock.State(
            isLocked = current.pinConfigured && initialDecision.lockRequired,
            biometricAvailable = bioAvailable,
            pinConfigured = current.pinConfigured,
            lastBackgroundAtMs = null,
            timeoutMs = AppLock.DEFAULT_TIMEOUT_MS,
            flagSecureEnabled = AppLock.isFlagSecureEnabled(appContext, isAdmin),
        )
    }

    fun detectBiometricOrCredentialAvailable(): Boolean = runCatching {
        val manager = BiometricManager.from(appContext)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        manager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
    }.getOrDefault(false)

    fun onAppBackground(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        val pinConfigured = runtime.coordinator.state.value.pinConfigured
        _appLockState.value = AppLock.onBackground(
            state = _appLockState.value.copy(pinConfigured = pinConfigured),
            nowMs = nowElapsedMs,
        )
    }

    fun onAppForeground(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        val pinConfigured = runtime.coordinator.state.value.pinConfigured
        val bioAvailable = detectBiometricOrCredentialAvailable()
        _appLockState.value = AppLock.onForeground(
            state = _appLockState.value.copy(
                pinConfigured = pinConfigured,
                biometricAvailable = bioAvailable,
                flagSecureEnabled = AppLock.isFlagSecureEnabled(appContext, isAdmin),
            ),
            nowMs = nowElapsedMs,
        )
        // App visibile: e' l'unico momento in cui Android concede il tipo MICROFONO al servizio.
        // Senza, il sistema muta le registrazioni in background (audio silenzioso).
        upgradeMicrophone()
    }

    fun upgradeMicrophone() {
        runCatching { ShiftForegroundService.upgradeMicrophone(appContext) }
    }

    fun onBiometricAuthenticated() {
        _appLockState.value = AppLock.onAuthenticated(_appLockState.value)
    }

    /**
     * Accende/spegne la richiesta del PIN (default spento). Spegnendolo il turno si avvia e si ferma
     * senza codici; accendendolo si passa dalla schermata di impostazione se il PIN non esiste.
     */
    fun setPinRequired(required: Boolean) {
        runtime.pinGate.setRequired(required)
        runtime.coordinator.refresh()
        _appLockState.value = buildInitialAppLockState()
    }

    fun unlockAppWithPin(pin: String): Boolean {
        val ok = runtime.pinGate.unlock(pin)
        runtime.coordinator.refresh()
        if (ok) {
            _appLockState.value = AppLock.onAuthenticated(
                _appLockState.value.copy(pinConfigured = true),
            )
        }
        return ok
    }

    fun lockAppNow() {
        val pinConfigured = runtime.coordinator.state.value.pinConfigured
        _appLockState.value = AppLock.onManualLock(
            _appLockState.value.copy(pinConfigured = pinConfigured),
        )
    }

    fun setAdminFlagSecureDisabled(disabled: Boolean) {
        val effective = AppLock.setAdminFlagSecureDisabled(appContext, isAdmin, disabled)
        _appLockState.value = _appLockState.value.copy(flagSecureEnabled = effective)
    }

    private val _contacts = MutableStateFlow<List<ContactEntry>>(emptyList())
    val contacts: StateFlow<List<ContactEntry>> = _contacts.asStateFlow()

    private val _contactsLoaded = MutableStateFlow(false)
    val contactsLoaded: StateFlow<Boolean> = _contactsLoaded.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _export = MutableStateFlow<File?>(null)
    val export: StateFlow<File?> = _export.asStateFlow()

    private val _rangeExportBusy = MutableStateFlow(false)
    val rangeExportBusy: StateFlow<Boolean> = _rangeExportBusy.asStateFlow()

    private val _rangeExportFile = MutableStateFlow<File?>(null)
    val rangeExportFile: StateFlow<File?> = _rangeExportFile.asStateFlow()

    private val _rangeExportError = MutableStateFlow<String?>(null)
    val rangeExportError: StateFlow<String?> = _rangeExportError.asStateFlow()

    // Stato filtri e playback della vista separata Chiamate / WhatsApp
    private val _activeMessagesSection = MutableStateFlow(MessagesSection.CALLS)
    val activeMessagesSection: StateFlow<MessagesSection> = _activeMessagesSection.asStateFlow()

    private val _callMediaFilter = MutableStateFlow(CallMediaFilter.ALL)
    val callMediaFilter: StateFlow<CallMediaFilter> = _callMediaFilter.asStateFlow()

    private val _whatsAppMediaFilter = MutableStateFlow(WhatsAppMediaFilter.ALL)
    val whatsAppMediaFilter: StateFlow<WhatsAppMediaFilter> = _whatsAppMediaFilter.asStateFlow()

    private val _whatsAppQuery = MutableStateFlow("")
    val whatsAppQuery: StateFlow<String> = _whatsAppQuery.asStateFlow()

    private val _whatsAppOnlyMedia = MutableStateFlow(false)
    val whatsAppOnlyMedia: StateFlow<Boolean> = _whatsAppOnlyMedia.asStateFlow()

    private val _whatsAppOnlyUnread = MutableStateFlow(false)
    val whatsAppOnlyUnread: StateFlow<Boolean> = _whatsAppOnlyUnread.asStateFlow()

    private val _whatsAppSort = MutableStateFlow(WhatsAppSort.NEWEST)
    val whatsAppSort: StateFlow<WhatsAppSort> = _whatsAppSort.asStateFlow()

    private val _activeMediaPlayback = MutableStateFlow<MediaPlaybackRequest?>(null)
    val activeMediaPlayback: StateFlow<MediaPlaybackRequest?> = _activeMediaPlayback.asStateFlow()

    fun selectMessagesSection(section: MessagesSection) {
        _activeMessagesSection.value = section
    }

    fun selectCallMediaFilter(filter: CallMediaFilter) {
        _callMediaFilter.value = filter
    }

    fun selectWhatsAppMediaFilter(filter: WhatsAppMediaFilter) {
        _whatsAppMediaFilter.value = filter
    }

    fun setWhatsAppQuery(query: String) {
        _whatsAppQuery.value = query
    }

    fun setWhatsAppOnlyMedia(enabled: Boolean) {
        _whatsAppOnlyMedia.value = enabled
    }

    fun setWhatsAppOnlyUnread(enabled: Boolean) {
        _whatsAppOnlyUnread.value = enabled
    }

    /** L'utente ha aperto il messaggio: la lettura e' un evento del vault, la UI non aspetta il DB. */
    fun markMessageRead(id: Long) {
        viewModelScope.launch {
            runCatching { runtime.vault.markMessageRead(id) }
        }
    }

    fun setWhatsAppSort(sort: WhatsAppSort) {
        _whatsAppSort.value = sort
    }

    fun openCallPlayback(record: RecordingEntity) {
        val req = OriginalMediaResolver.fromRecording(appContext, record)
        if (req == null) {
            _activeMediaPlayback.value = null
            return
        }
        // Prima di far partire il player si controlla che dentro ci sia audio: durante una chiamata
        // Android puo' aver consegnato campioni a zero, e il player "muto" sembrerebbe un guasto nostro.
        viewModelScope.launch {
            val silent = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val source = java.io.File(req.filePath)
                val peak = runCatching {
                    com.genoma.shiftrecorder.engine.audio.AudioLevelProbe.peakOf(source)
                }.getOrNull()
                peak != null && com.genoma.shiftrecorder.engine.audio.AudioLevelProbe.isSilentPeak(peak)
            }
            if (silent) {
                _message.value = "Questa registrazione non ha audio: durante la chiamata Android " +
                    "riserva il microfono alle app di sistema. Chi, quando e durata restano nel fascicolo."
            } else {
                _activeMediaPlayback.value = req
            }
        }
    }

    fun openMessagePlayback(message: MessageEntity) {
        val req = OriginalMediaResolver.fromMessage(appContext, message)
        if (req != null) {
            _activeMediaPlayback.value = req
        } else {
            _message.value = "file non piu' nel vault"
        }
    }

    fun closeMediaPlayback() {
        _activeMediaPlayback.value = null
    }

    fun startLive(title: String) {
        ShiftForegroundService.live(appContext, title)
    }

    fun stopLive() {
        ShiftForegroundService.stopLive(appContext)
    }

    val messageThreads: StateFlow<List<MessageCountByThread>> = runtime.vault.observeThreads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val messages: StateFlow<List<MessageEntity>> = runtime.vault.observeMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val smsImporter = SmsImporter(appContext)
    private val premiumClient = PremiumClient()

    data class InsufficientCoinsPrompt(
        val requiredCoins: Int,
        val currentBalance: Int,
        val pendingUri: Uri? = null,
    )

    private val _entitlementState = MutableStateFlow<EntitlementState?>(null)
    val entitlementState: StateFlow<EntitlementState?> = _entitlementState.asStateFlow()

    private val _insufficientCoins = MutableStateFlow<InsufficientCoinsPrompt?>(null)
    val insufficientCoins: StateFlow<InsufficientCoinsPrompt?> = _insufficientCoins.asStateFlow()

    private val _cloudTrialInviteVisible = MutableStateFlow(false)
    val cloudTrialInviteVisible: StateFlow<Boolean> = _cloudTrialInviteVisible.asStateFlow()

    private var trialInviteDismissed = false
    private var pendingImportUri: Uri? = null

    init {
        _contactsPermissionGranted.value = hasContactsPermission()
        viewModelScope.launch {
            runCatching { runtime.autoImportIfNeeded() }
            // Un avvio "nuovo" crea lo schema senza migrazione: il predefinito va garantito qui.
            runCatching { runtime.vault.ensureDefaultFolder(appContext.getString(R.string.folders_default_name)) }
            loadContactsInternal()
            refreshEntitlements()
        }
        viewModelScope.launch {
            recordings.collect { list ->
                if (list.isNotEmpty() && !cloudState.value.enabled && !trialInviteDismissed) {
                    _cloudTrialInviteVisible.value = true
                }
            }
        }
    }
    fun configurePin(pin: String, confirm: String): Boolean {
        val ok = pin == confirm && runtime.pinGate.configure(pin)
        runtime.coordinator.refresh()
        if (ok) {
            _appLockState.value = AppLock.onAuthenticated(
                _appLockState.value.copy(
                    pinConfigured = true,
                    biometricAvailable = detectBiometricOrCredentialAvailable(),
                ),
            )
        }
        return ok
    }

    fun unlock(pin: String): Boolean {
        val ok = runtime.pinGate.unlock(pin)
        runtime.coordinator.refresh()
        if (ok) {
            _appLockState.value = AppLock.onAuthenticated(
                _appLockState.value.copy(pinConfigured = true),
            )
        }
        return ok
    }

    fun changePin(currentPin: String, newPin: String): Boolean {
        val ok = runtime.pinGate.change(currentPin, newPin)
        runtime.coordinator.refresh()
        return ok
    }

    fun resetPin(newPin: String): Boolean {
        val ok = runtime.pinGate.reset(newPin)
        runtime.coordinator.refresh()
        return ok
    }

    /** Crea l'archivio di un sottoinsieme scelto dal calendario (giorno, contatto, selezione). */
    suspend fun buildArchive(
        records: List<RecordingEntity>,
        baseName: String,
        includeAudio: Boolean,
        includeCsv: Boolean,
        includeJson: Boolean,
        includeManifest: Boolean,
    ): File? = runCatching {
        runtime.vault.exportSelection(
            records = records,
            baseName = baseName,
            includeAudio = includeAudio,
            includeCsv = includeCsv,
            includeJson = includeJson,
            includeManifest = includeManifest,
        )
    }.getOrNull()

    fun shareArchive(file: File, title: String): Boolean =
        ShareGateway.shareArchive(appContext, file, title)

    /** T-210/T-211: copia il file del vault in Download/Testimone (MediaStore, nessun permesso). */
    fun saveToDownloads(file: File, displayName: String, mimeType: String): DeviceExport.Result =
        DeviceExport.saveFile(
            context = appContext,
            source = file,
            displayName = DeviceExport.downloadName(displayName, file.name),
            mimeType = mimeType,
        )

    /** Riepilogo prima di creare lo ZIP: voci, messaggi con media e byte stimati. */
    suspend fun previewRange(fromMs: Long, toMs: Long): RangeExportPreview {
        if (toMs < fromMs) return RangeExportPreview(0, 0, 0, 0L)
        val recs = runCatching { runtime.vault.between(fromMs, toMs) }.getOrDefault(emptyList())
        val msgs = runCatching { runtime.vault.messagesBetween(fromMs, toMs) }.getOrDefault(emptyList())
        val audioBytes = recs.sumOf { it.fileSizeBytes }
        val mediaBytes = msgs.sumOf { it.mediaBytes }
        val metadataOverhead = (recs.size * 512L) + (msgs.size * 384L) + 2048L
        val empty = recs.isEmpty() && msgs.isEmpty()
        return RangeExportPreview(
            recordingCount = recs.size,
            messageCount = msgs.size,
            mediaCount = msgs.count { it.media || it.mediaPath != null },
            estimatedBytes = if (empty) 0L else audioBytes + mediaBytes + metadataOverhead,
        )
    }

    /** Crea lo ZIP del periodo scelto nel calendario. */
    fun exportRange(preset: CalendarExportPreset, fromMs: Long, toMs: Long) {
        if (_rangeExportBusy.value) return
        viewModelScope.launch {
            _rangeExportBusy.value = true
            _rangeExportError.value = null
            _rangeExportFile.value = null
            runCatching {
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                runtime.vault.exportRange(
                    fromMs = fromMs,
                    toMs = toMs,
                    baseName = "shift-range-${preset.slug}-$stamp",
                    includeAudio = true,
                )
            }.onSuccess { file ->
                if (file == null) _rangeExportError.value = "EMPTY_RANGE"
                else _rangeExportFile.value = file
            }.onFailureUnlessCancelled { err ->
                _rangeExportError.value = err.message ?: "EXPORT_ERROR"
            }
            _rangeExportBusy.value = false
        }
    }

    fun clearRangeExport() {
        _rangeExportFile.value = null
        _rangeExportError.value = null
        _rangeExportBusy.value = false
    }

    // ------------------------------------------------------------- ARCHIVIO

    suspend fun yearStats(): List<com.genoma.shiftrecorder.data.vault.YearStat> =
        runCatching { runtime.vault.statsByYear() }.getOrDefault(emptyList())

    suspend fun vaultBytes(): Long = runCatching { runtime.vault.totalBytes() }.getOrDefault(0L)

    fun freeSpaceBytes(): Long = runCatching {
        android.os.StatFs(appContext.filesDir.absolutePath).availableBytes
    }.getOrDefault(0L)

    suspend fun deleteRecords(ids: List<Long>): Pair<Int, Long> =
        runCatching { runtime.vault.deleteRecords(ids) }.getOrDefault(0 to 0L)

    suspend fun verifyIntegrity(): com.genoma.shiftrecorder.data.vault.IntegrityReport =
        runCatching { runtime.vault.verifyIntegrity() }
            .getOrDefault(com.genoma.shiftrecorder.data.vault.IntegrityReport(0, 0, 0, 0))

    suspend fun recordsByLabel(label: String): List<RecordingEntity> =
        runCatching { runtime.vault.byLabel(label) }.getOrDefault(emptyList())

    suspend fun setLabel(id: Long, label: String, enabled: Boolean): Boolean {
        val ok = if (enabled) runtime.vault.addLabel(id, label) else runtime.vault.removeLabel(id, label)
        return ok
    }

    // ------------------------------------------------------------- FASCICOLI

    /** Crea un fascicolo con nome gia' ripulito; `reserved` resta com'era (la UI non lo tocca). */
    fun createFolder(name: String, colorIndex: Int) {
        val clean = name.trim().take(FoldersRepository.MAX_NAME)
        if (clean.isEmpty()) return
        viewModelScope.launch {
            runCatching { runtime.vault.createFolder(clean, colorIndex) }
        }
    }

    /** Rinomina e cambio colore: il flag "riservato" non si cambia da qui. */
    fun renameFolder(id: String, name: String, colorIndex: Int) {
        val clean = name.trim().take(FoldersRepository.MAX_NAME)
        if (clean.isEmpty()) return
        val reserved = folders.value.firstOrNull { it.id == id }?.reserved ?: false
        viewModelScope.launch {
            runCatching { runtime.vault.renameFolder(id, clean, colorIndex, reserved) }
        }
    }

    fun archiveFolder(id: String) {
        viewModelScope.launch {
            runCatching { runtime.vault.archiveFolder(id) }
        }
    }

    /** Il contatto passa a un solo fascicolo: il repository scollega prima di collegare. */
    fun assignContactToFolder(
        folderId: String,
        contactKey: String,
        contactKind: String = FoldersRepository.KIND_PHONE,
    ) {
        viewModelScope.launch {
            runCatching { runtime.vault.assignContact(folderId, contactKey, contactKind) }
        }
    }

    fun clearContactFolder(
        contactKey: String,
        contactKind: String = FoldersRepository.KIND_PHONE,
    ) {
        viewModelScope.launch {
            runCatching { runtime.vault.unassignContact(contactKey, contactKind) }
        }
    }

    suspend fun folderOfContact(
        contactKey: String,
        contactKind: String = FoldersRepository.KIND_PHONE,
    ): String? = runCatching { runtime.vault.folderOfContact(contactKey, contactKind) }.getOrNull()

    fun folderContacts(folderId: String): Flow<List<FolderContactEntity>> =
        runtime.vault.observeFolderContacts(folderId)

    // ------------------------------------------------------------- MESSAGGI

    /** Import di un'esportazione WhatsApp scelta con il file picker (con verifica/consumo monete idempotente). */
    fun importWhatsApp(uri: Uri) {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                val name = displayName(uri) ?: "WhatsApp Chat.txt"
                val target = File(appContext.cacheDir, "imports").apply { mkdirs() }
                val copy = File(target, name.substringAfterLast('/'))
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    copy.outputStream().use { output -> input.copyTo(output) }
                } ?: error("file non leggibile")

                // Stima preventiva del costo in monete per import massivi (1 moneta ogni 1000 righe stimate).
                val estimatedLines = copy.useLines { seq -> seq.count() }
                val requiredCoins = CoinPolicy.coinsForMessages(estimatedLines)
                val sessionToken = currentCloudSessionToken()
                if (requiredCoins > 0 && !sessionToken.isNullOrBlank()) {
                    val idemKey = "wa_import:${copy.name}:${copy.length()}"
                    when (val consumed = premiumClient.consumeCoins(sessionToken, requiredCoins, "whatsapp_import", idemKey)) {
                        is ConsumeResult.OutOfCredits -> {
                            copy.delete()
                            pendingImportUri = uri
                            _insufficientCoins.value = InsufficientCoinsPrompt(
                                requiredCoins = consumed.required,
                                currentBalance = consumed.balance,
                                pendingUri = uri,
                            )
                            return@runCatching
                        }
                        is ConsumeResult.Ok -> {
                            _entitlementState.value = _entitlementState.value?.copy(credits = consumed.balance)
                        }
                        is ConsumeResult.Forbidden -> {
                            copy.delete()
                            _message.value = "Sessione non autorizzata: ${consumed.reason}"
                            return@runCatching
                        }
                        is ConsumeResult.Error -> {
                            copy.delete()
                            _message.value = "Verifica monete non riuscita: ${consumed.reason}"
                            return@runCatching
                        }
                    }
                }

                val summary = runtime.vault.importWhatsApp(copy)
                _message.value = importMessage(summary)
                pendingImportUri = null
                copy.delete()
            }.onFailureUnlessCancelled { _message.value = "Import non riuscito: ${it.message}" }
            _busy.value = false
        }
    }
    /** Import degli SMS dai soli contatti scelti per il turno. */
    fun importSms() {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                if (!smsImporter.hasPermission()) {
                    _message.value = "Serve il permesso SMS per importare i messaggi."
                    return@runCatching
                }
                val selected = targets.value.map { it.normalizedNumber }
                val names = _contacts.value.associate { entry ->
                    (RecordingGrouping.normalizeNumber(entry.number) ?: entry.number) to
                        (entry.displayName ?: entry.number)
                }
                val bulk = smsImporter.read(selected, names)
                if (bulk.messages.isEmpty()) {
                    _message.value = "Nessun SMS dai contatti scelti."
                    return@runCatching
                }
                val summary = runtime.vault.importMessages(
                    kind = "SMS",
                    sourceName = "SMS del dispositivo",
                    sourceSha256 = bulk.sha256,
                    sourceBytes = bulk.bytes,
                    messages = bulk.messages,
                )
                _message.value = importMessage(summary)
            }.onFailureUnlessCancelled { _message.value = "Import SMS non riuscito: ${it.message}" }
            _busy.value = false
        }
    }

    suspend fun threadMessages(threadKey: String): List<MessageEntity> =
        runCatching { runtime.vault.threadMessages(threadKey) }.getOrDefault(emptyList())

    suspend fun threadsBetween(fromMs: Long, toMs: Long): List<MessageCountByThread> =
        runCatching { runtime.vault.threadCountsBetween(fromMs, toMs) }.getOrDefault(emptyList())

    suspend fun importBatches(): List<ImportBatchEntity> =
        runCatching { runtime.vault.importBatches() }.getOrDefault(emptyList())

    suspend fun messageCount(): Int = runCatching { runtime.vault.messageCount() }.getOrDefault(0)

    private fun importMessage(summary: ImportSummary): String {
        val parts = buildList {
            add("${summary.inserted} nuovi messaggi")
            if (summary.skippedDuplicates > 0) add("${summary.skippedDuplicates} gia' presenti")
            if (summary.media > 0) add("${summary.media} media")
        }
        return parts.joinToString(" · ")
    }

    private fun displayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    fun lock() {
        val snapshot = runtime.coordinator.state.value
        // In "sempre attivo" bloccare l'interfaccia non deve spegnere il servizio ne' una cattura.
        if (ShiftMode.fromKey(snapshot.mode) == ShiftMode.SHIFT &&
            (snapshot.shiftRunning || snapshot.engineActive)
        ) {
            ShiftForegroundService.stop(appContext)
        }
        runtime.pinGate.lock()
        runtime.coordinator.refresh()
        lockAppNow()
    }

    fun startShift() {
        if (ShiftMode.fromKey(state.value.mode) == ShiftMode.ALWAYS_ON) {
            resumeAlwaysOn()
        } else {
            ShiftForegroundService.start(appContext)
        }
    }

    fun stopShift() {
        if (ShiftMode.fromKey(state.value.mode) == ShiftMode.ALWAYS_ON) {
            pauseAlwaysOn()
        } else {
            ShiftForegroundService.stop(appContext)
        }
    }

    /**
     * Cambio modalita' persistente. Attivare "sempre attivo" accende subito il servizio
     * (niente passaggio in piu'); tornare "a turno" mette in pausa il servizio e lascia
     * il turno manuale com'era: il vault e le registrazioni non vengono toccati.
     */
    fun setMode(mode: ShiftMode) {
        runtime.settings.setMode(mode)
        when (mode) {
            ShiftMode.ALWAYS_ON -> ShiftForegroundService.startAlwaysOn(appContext)
            // Uscire da "sempre attivo" ferma il servizio; il turno resta manuale, il vault intatto.
            ShiftMode.SHIFT -> ShiftForegroundService.stop(appContext)
        }
        runtime.coordinator.refresh()
        _message.value = null
    }

    fun pauseAlwaysOn() {
        runtime.settings.setAlwaysOnPaused(true)
        ShiftForegroundService.pauseAlwaysOn(appContext)
        runtime.coordinator.refresh()
    }

    fun resumeAlwaysOn() {
        runtime.settings.setAlwaysOnPaused(false)
        ShiftForegroundService.startAlwaysOn(appContext)
        runtime.coordinator.refresh()
    }

    fun ambient() = ShiftForegroundService.ambient(appContext)

    fun stopRecording() {
        // Il pulsante dell'app non passa dal servizio: la memoria dell'ambient va spenta qui,
        // altrimenti il prossimo avvio la riaccende e il motore resta occupato per le chiamate.
        ShiftForegroundService.forgetAmbient(appContext)
        runtime.coordinator.stopActive()
    }

    /**
     * L'app e' tornata visibile: e' l'unico momento in cui Android concede il tipo MICROFONO al
     * servizio in primo piano. Senza quel tipo il sistema muta le registrazioni in background
     * (misurato 2026-12-11: audio valido ma silenzioso), quindi si riallinea appena si puo'.
     */
    fun onAppVisible() = upgradeMicrophone()

    private val _shizukuGuide = MutableStateFlow<ShizukuGuide.State?>(null)
    val shizukuGuide: StateFlow<ShizukuGuide.State?> = _shizukuGuide.asStateFlow()

    /** Non chiede piu' a vuoto: prima dice in che stato e' Shizuku, poi porta dentro l'app. */
    fun requestShizuku() {
        val status = ShizukuGuide.state(appContext)
        if (status.ready) {
            runtime.requestShizukuPermission()
            refreshEngine()
            _shizukuGuide.value = null
            return
        }
        if (status.running && !status.granted) {
            ShizukuGuide.requestPermission()
        }
        _shizukuGuide.value = status
    }

    fun openShizukuApp() {
        ShizukuGuide.openShizuku(appContext)
        _shizukuGuide.value = ShizukuGuide.state(appContext)
    }

    fun recheckShizuku() {
        _shizukuGuide.value = ShizukuGuide.state(appContext)
        refreshEngine()
    }

    fun dismissShizukuGuide() {
        _shizukuGuide.value = null
    }

    fun refreshEngine() {
        viewModelScope.launch { runCatching { runtime.engines.refreshShellAvailability() } }
    }

    fun updatePolicy(policy: RecordingPolicy) {
        runtime.settings.setPolicy(policy)
        runtime.coordinator.refresh()
    }

    fun updateAutoImport(enabled: Boolean) {
        runtime.settings.setAutoImportWhatsApp(enabled)
        runtime.coordinator.refresh()
    }

    fun addNumber(number: String, name: String?) {
        viewModelScope.launch {
            val ok = runtime.targets.add(number, name, "MANUAL")
            _message.value = if (ok) "Numero aggiunto" else "Numero non valido o gia' presente"
            runtime.coordinator.refresh()
        }
    }

    fun removeTarget(number: String) {
        viewModelScope.launch {
            runtime.targets.removeByNumber(number)
            runtime.coordinator.refresh()
        }
    }

    fun toggleContact(entry: ContactEntry) {
        viewModelScope.launch {
            val existing = runtime.targets.numbers()
            val alreadySelected = existing.any { NumberMatcher.matches(it, entry.number) }
            if (alreadySelected) {
                existing.firstOrNull { NumberMatcher.matches(it, entry.number) }?.let {
                    runtime.targets.removeByNumber(it)
                }
            } else {
                runtime.targets.add(entry.number, entry.displayName, "CONTACT")
            }
            runtime.coordinator.refresh()
        }
    }

    fun importWhatsApp() {
        viewModelScope.launch {
            _busy.value = true
            val imported = runCatching {
                val entries = runtime.directory.whatsAppContacts()
                val source = if (entries.isNotEmpty()) "WHATSAPP" else "CONTACT"
                val list = if (entries.isNotEmpty()) entries else runtime.directory.contacts()
                runtime.targets.addAll(list.map { Triple(it.number, it.displayName, source) })
            }.getOrDefault(0)
            runtime.settings.markAutoImportAt()
            runtime.coordinator.refresh()
            _busy.value = false
            _message.value = "Importati $imported contatti"
        }
    }

    fun importAddressBook() {
        viewModelScope.launch {
            _busy.value = true
            val imported = runCatching {
                runtime.targets.addAll(
                    runtime.directory.contacts().map { Triple(it.number, it.displayName, "CONTACT") },
                )
            }.getOrDefault(0)
            runtime.coordinator.refresh()
            _busy.value = false
            _message.value = "Importati $imported contatti dalla rubrica"
        }
    }

    fun loadContacts() {
        viewModelScope.launch { loadContactsInternal() }
    }

    fun clearMessage() {
        _message.value = null
    }

    fun exportVault() {
        viewModelScope.launch {
            runCatching { runtime.export(includeAudio = true) }
                .onSuccess { _export.value = it }
        }
    }

    fun clearExport() {
        _export.value = null
    }

    // ------------------------------------------------------------- GRUPPI

    fun refreshContactsPermission() {
        _contactsPermissionGranted.value = hasContactsPermission()
    }

    /** Analisi locale: thread dai messaggi nel vault + rubrica (solo se concessa), zero rete. */
    fun runGroupAnalysis() {
        viewModelScope.launch {
            _busy.value = true
            _message.value = null
            runCatching {
                val granted = hasContactsPermission()
                _contactsPermissionGranted.value = granted
                val contacts = if (granted) readContactSignals() else emptyList()
                val threads = buildThreadSignals()
                val result = runtime.groups.analyzeAndSave(
                    threads = threads,
                    contacts = contacts,
                    isAdmin = isAdmin,
                    addressBookAvailable = granted,
                )
                val suffix = if (result.usedAddressBook) "rubrica usata" else "rubrica non disponibile"
                _message.value = "Gruppi proposti: ${result.suggestions.size} · $suffix"
            }.onFailureUnlessCancelled { _message.value = "Analisi gruppi non riuscita: ${it.message}" }
            _busy.value = false
        }
    }

    fun confirmGroup(id: String) {
        viewModelScope.launch {
            runCatching { runtime.groups.confirmGroup(id) }
                .onSuccess { _message.value = "Gruppo confermato" }
                .onFailureUnlessCancelled { _message.value = "Conferma non riuscita: ${it.message}" }
        }
    }

    fun rejectGroup(id: String) {
        viewModelScope.launch {
            runCatching { runtime.groups.rejectGroupPermanently(id) }
                .onSuccess { _message.value = "Gruppo rifiutato" }
                .onFailureUnlessCancelled { _message.value = "Rifiuto non riuscita: ${it.message}" }
        }
    }

    fun renameGroup(id: String, name: String) {
        viewModelScope.launch {
            val ok = runCatching { runtime.groups.renameGroup(id, name) }.getOrDefault(false)
            _message.value = if (ok) "Gruppo rinominato" else "Nome del gruppo non valido"
        }
    }

    fun createGroup(name: String) {
        viewModelScope.launch {
            val created = runCatching { runtime.groups.createCustomGroup(name) }.getOrNull()
            _message.value = if (created != null) "Gruppo creato" else "Nome del gruppo non valido"
        }
    }

    private fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    private fun readContactSignals(): List<ContactSignal> {
        if (!hasContactsPermission()) return emptyList()
        val companies = mutableMapOf<Long, String>()
        runCatching {
            appContext.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    ContactsContract.Data.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Organization.COMPANY,
                ),
                ContactsContract.Data.MIMETYPE + " = ?",
                arrayOf(ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE),
                null,
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(ContactsContract.Data.CONTACT_ID)
                val companyIndex =
                    cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Organization.COMPANY)
                while (cursor.moveToNext()) {
                    val company = cursor.getString(companyIndex)?.trim().orEmpty()
                    if (company.isNotEmpty()) companies[cursor.getLong(idIndex)] = company
                }
            }
        }
        val out = linkedMapOf<String, ContactSignal>()
        runCatching {
            appContext.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val displayName = cursor.getString(nameIndex)?.trim()?.takeIf { it.isNotEmpty() }
                    val number = cursor.getString(numberIndex)?.trim()?.takeIf { it.isNotEmpty() }
                    val normalized = RecordingGrouping.normalizeNumber(number)
                    val key = normalized ?: displayName?.lowercase(Locale.ROOT) ?: continue
                    val company = companies[cursor.getLong(idIndex)]
                    val signal = ContactSignal(
                        displayName = displayName ?: number ?: key,
                        normalizedNumber = normalized,
                        company = company,
                    )
                    val existing = out[key]
                    if (existing == null || (existing.company.isNullOrBlank() && !company.isNullOrBlank())) {
                        out[key] = signal
                    }
                }
            }
        }
        return out.values.toList()
    }

    /** Un thread e' un gruppo WhatsApp quando l'esportazione contiene piu' mittenti distinti. */
    private suspend fun buildThreadSignals(): List<ThreadSignal> {
        val messages = runCatching { runtime.vault.observeMessages().first() }.getOrDefault(emptyList())
        if (messages.isEmpty()) return emptyList()
        val weekAgo = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        return messages.groupBy { it.threadKey }.map { (threadKey, rows) ->
            val title = rows.firstOrNull { it.threadTitle.isNotBlank() }?.threadTitle ?: threadKey
            val senders = rows.mapNotNull { it.sender?.trim()?.takeIf(String::isNotEmpty) }.distinct()
            val recentDays = rows.asSequence()
                .filter { it.sentAtEpochMs >= weekAgo }
                .map {
                    java.time.Instant.ofEpochMilli(it.sentAtEpochMs)
                        .atZone(java.time.ZoneId.systemDefault())
                        .toLocalDate()
                }
                .distinct()
                .count()
            ThreadSignal(
                threadKey = threadKey,
                threadTitle = title,
                messageCount = rows.size,
                isWhatsAppGroup = threadKey.startsWith("wa:") && senders.size > 1,
                recentDaysActive = recentDays,
            )
        }
    }

    // ------------------------------------------------------------- DISPOSITIVI

    /** Legge i dispositivi dal worker con la sessione cloud; senza token non fa alcuna chiamata. */
    fun refreshDevices() {
        val token = currentCloudSessionToken()
        if (token.isNullOrBlank()) {
            _message.value = "Accedi con Google nella scheda Cloud per vedere i dispositivi."
            return
        }
        val deviceId = CloudPrefs(appContext).deviceId
        viewModelScope.launch {
            SyncApiClient(BuildConfig.API_BASE_URL, token).devices(deviceId)
                .onSuccess { rows ->
                    _devices.value = rows.map { wire ->
                        DeviceItemUi(
                            id = wire.id,
                            platform = wire.platform,
                            appVersion = wire.appVersion,
                            lastSeenAt = wire.lastSeenAt,
                            current = wire.current,
                            revoked = wire.revoked,
                        )
                    }
                }
                .onFailureUnlessCancelled { _message.value = "Dispositivi non disponibili: ${it.message}" }
        }
    }

    fun revokeDevice(id: String) {
        val token = currentCloudSessionToken()
        if (token.isNullOrBlank()) {
            _message.value = "Accedi con Google nella scheda Cloud per revocare un dispositivo."
            return
        }
        viewModelScope.launch {
            SyncApiClient(BuildConfig.API_BASE_URL, token).revokeDevice(id)
                .onSuccess {
                    _message.value = "Dispositivo revocato"
                    refreshDevices()
                }
                .onFailureUnlessCancelled { _message.value = "Revoca non riuscita: ${it.message}" }
        }
    }

    fun deleteAccount() {
        val token = currentCloudSessionToken()
        if (token.isNullOrBlank()) {
            _message.value = "Accedi con Google nella scheda Cloud per cancellare l'account."
            return
        }
        viewModelScope.launch {
            SyncApiClient(BuildConfig.API_BASE_URL, token).deleteAccount()
                .onSuccess {
                    _devices.value = emptyList()
                    _message.value = "Account eliminato: rimozione dati entro 30 giorni."
                }
                .onFailureUnlessCancelled { _message.value = "Cancellazione non riuscita: ${it.message}" }
        }
    }

    // ------------------------------------------------------------- CLOUD

    val cloudState: StateFlow<CloudBackupCoordinator.State> = CloudRuntime.coordinator.state

    fun cloudStartEnrollment(uiContext: android.content.Context) =
        CloudRuntime.coordinator.startEnrollment(uiContext)

    fun cloudConfirmRecovery() = CloudRuntime.coordinator.confirmRecoverySaved()

    fun cloudCancelEnrollment() = CloudRuntime.coordinator.cancelEnrollment()

    fun cloudBackupNow() = CloudRuntime.coordinator.backupNow()

    fun cloudDisable() = CloudRuntime.coordinator.disable()

    fun cloudSignInAgain(uiContext: android.content.Context) =
        CloudRuntime.coordinator.signInAgain(uiContext)

    fun cloudRevealCode(): String? = CloudRuntime.coordinator.revealRecoveryCode()

    fun cloudRestore(uiContext: android.content.Context, code: String) =
        CloudRuntime.coordinator.restore(uiContext, code)

    // ------------------------------------------------------------- SEGNALAZIONI (APPEND-ONLY)

    private var reportVault: ReportVaultPort = InMemoryReportVaultPort()

    private val _reportsState = MutableStateFlow(ReportsUiState())
    val reportsState: StateFlow<ReportsUiState> = _reportsState.asStateFlow()

    private var reportCasesJob: kotlinx.coroutines.Job? = null
    private var reportItemsJob: kotlinx.coroutines.Job? = null

    // L'ordine conta: questo init gira DOPO l'inizializzazione di _reportsState (dichiarato sopra).
    // Metterlo nell'init iniziale della classe lasciava _reportsState null e faceva crashare l'avvio.
    init {
        runCatching {
            bindReportVault(
                VaultReportPort(
                    dao = VaultDatabase.get(appContext).caseDao(),
                    context = appContext,
                ),
            )
        }
    }

    fun bindReportVault(port: ReportVaultPort) {
        reportVault = port
        loadReportCases()
    }

    fun loadReportCases() {
        reportCasesJob?.cancel()
        reportCasesJob = viewModelScope.launch {
            _reportsState.update { it.copy(loading = true, errorMessage = null) }
            runCatching {
                reportVault.listCases().collect { list ->
                    _reportsState.update { current ->
                        current.copy(
                            cases = list,
                            loading = false,
                        )
                    }
                }
            }.onFailureUnlessCancelled { err ->
                _reportsState.update {
                    it.copy(
                        loading = false,
                        errorMessage = appContext.getString(R.string.report_error_load, err.message ?: ""),
                    )
                }
            }
        }
    }

    fun createReportCase(title: String, description: String) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            _reportsState.update {
                it.copy(errorMessage = appContext.getString(R.string.report_error_title_required))
            }
            return
        }
        viewModelScope.launch {
            _reportsState.update { it.copy(busy = true, errorMessage = null, statusMessage = null) }
            runCatching {
                val created = reportVault.createCase(cleanTitle, description.trim())
                _reportsState.update {
                    it.copy(
                        busy = false,
                        statusMessage = appContext.getString(R.string.report_status_created, created.title),
                    )
                }
                openReportDetail(created.id)
            }.onFailureUnlessCancelled { err ->
                _reportsState.update {
                    it.copy(
                        busy = false,
                        errorMessage = appContext.getString(R.string.report_error_create, err.message ?: ""),
                    )
                }
            }
        }
    }

    fun openReportDetail(caseId: String) {
        reportItemsJob?.cancel()
        _reportsState.update {
            it.copy(
                selectedCaseId = caseId,
                timelineItems = emptyList(),
                errorMessage = null,
                statusMessage = null,
            )
        }
        reportItemsJob = viewModelScope.launch {
            runCatching {
                reportVault.itemsForCase(caseId).collect { items ->
                    _reportsState.update { current ->
                        if (current.selectedCaseId == caseId) {
                            current.copy(timelineItems = items)
                        } else {
                            current
                        }
                    }
                }
            }.onFailureUnlessCancelled { err ->
                _reportsState.update {
                    it.copy(errorMessage = appContext.getString(R.string.report_error_timeline, err.message ?: ""))
                }
            }
        }
    }

    fun closeReportDetail() {
        reportItemsJob?.cancel()
        _reportsState.update {
            it.copy(
                selectedCaseId = null,
                timelineItems = emptyList(),
                errorMessage = null,
                statusMessage = null,
            )
        }
    }

    fun addReportItemFromUri(caseId: String, uri: Uri, origin: String = "file_picker") {
        viewModelScope.launch {
            _reportsState.update { it.copy(busy = true, errorMessage = null, statusMessage = null) }
            runCatching {
                val meta = resolveUriMetadata(uri)
                val kind = ReportEvidenceKind.fromMimeOrName(meta.mimeType, meta.displayName)
                reportVault.addItem(
                    caseId = caseId,
                    kind = kind,
                    title = meta.displayName,
                    origin = origin,
                    sizeBytes = meta.sizeBytes,
                    noteBody = null,
                    sourceUri = uri.toString(),
                )
                _reportsState.update {
                    it.copy(
                        busy = false,
                        statusMessage = appContext.getString(
                        R.string.report_status_added,
                        appContext.getString(kind.labelRes),
                    ),
                    )
                }
            }.onFailureUnlessCancelled { err ->
                _reportsState.update {
                    it.copy(
                        busy = false,
                        errorMessage = appContext.getString(R.string.report_error_add_file, err.message ?: ""),
                    )
                }
            }
        }
    }

    fun addReportTextNote(caseId: String, title: String, body: String) {
        val cleanBody = body.trim()
        if (cleanBody.isEmpty()) {
            _reportsState.update {
                it.copy(errorMessage = appContext.getString(R.string.report_error_note_empty))
            }
            return
        }
        val cleanTitle = title.trim().ifEmpty { appContext.getString(R.string.report_kind_note) }
        viewModelScope.launch {
            _reportsState.update { it.copy(busy = true, errorMessage = null, statusMessage = null) }
            runCatching {
                val bytes = cleanBody.toByteArray(Charsets.UTF_8).size.toLong()
                reportVault.addItem(
                    caseId = caseId,
                    kind = ReportEvidenceKind.TEXT,
                    title = cleanTitle,
                    origin = "manual_note",
                    sizeBytes = bytes,
                    noteBody = cleanBody,
                    sourceUri = null,
                )
                _reportsState.update {
                    it.copy(
                        busy = false,
                        statusMessage = appContext.getString(R.string.report_status_note_added),
                    )
                }
            }.onFailureUnlessCancelled { err ->
                _reportsState.update {
                    it.copy(
                        busy = false,
                        errorMessage = appContext.getString(R.string.report_error_note_save, err.message ?: ""),
                    )
                }
            }
        }
    }

    fun clearReportMessages() {
        _reportsState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    private data class UriMetadata(
        val displayName: String,
        val sizeBytes: Long,
        val mimeType: String?,
    )

    private fun resolveUriMetadata(uri: Uri): UriMetadata {
        val resolver = appContext.contentResolver
        val mimeType = runCatching { resolver.getType(uri) }.getOrNull()
        var name: String? = null
        var size = -1L

        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        name = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        if (size < 0L) {
            size = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.length.takeIf { it >= 0L }
                }
            }.getOrNull() ?: 0L
        }

        val resolvedName = name?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "Allegato"

        return UriMetadata(
            displayName = resolvedName,
            sizeBytes = size.coerceAtLeast(0L),
            mimeType = mimeType,
        )
    }

    // ------------------------------------------------------------- PREMIUM & MONETE

    private fun currentCloudSessionToken(): String? =
        appContext.getSharedPreferences("shift_cloud_prefs", android.content.Context.MODE_PRIVATE)
            .getString("session_token", null)

    fun refreshEntitlements(resumePendingImport: Boolean = false) {
        val token = currentCloudSessionToken() ?: return
        viewModelScope.launch {
            premiumClient.fetchEntitlements(token).onSuccess { ent ->
                _entitlementState.value = ent
                if (resumePendingImport) {
                    val pending = pendingImportUri
                    if (pending != null) {
                        _insufficientCoins.value = null
                        importWhatsApp(pending)
                    }
                }
            }
        }
    }

    fun startPremiumCheckout(uiContext: android.content.Context, planId: String) {
        val token = currentCloudSessionToken()
        if (token.isNullOrBlank()) {
            _message.value = "Accedi con Google nella scheda Cloud prima di acquistare."
            return
        }
        viewModelScope.launch {
            when (val res = premiumClient.createCheckout(token, planId)) {
                is CheckoutResult.Ready -> {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(res.url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    uiContext.startActivity(intent)
                }
                is CheckoutResult.Error -> {
                    _message.value = "Checkout non riuscito: ${res.reason}"
                }
            }
        }
    }

    fun dismissInsufficientCoins() {
        _insufficientCoins.value = null
    }

    fun dismissCloudTrialInvite() {
        trialInviteDismissed = true
        _cloudTrialInviteVisible.value = false
    }

    private suspend fun loadContactsInternal() {
        _contactsPermissionGranted.value = hasContactsPermission()
        _contacts.value = runCatching { runtime.directory.contacts() }.getOrDefault(emptyList())
        _contactsLoaded.value = true
    }
}

