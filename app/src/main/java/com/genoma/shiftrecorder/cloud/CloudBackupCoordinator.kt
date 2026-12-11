package com.genoma.shiftrecorder.cloud

import android.content.Context
import android.util.Log
import com.genoma.shiftrecorder.BuildConfig
import com.genoma.shiftrecorder.data.backup.BackupApiClient
import com.genoma.shiftrecorder.data.backup.BackupApiException
import com.genoma.shiftrecorder.data.backup.BackupBatchEntry
import com.genoma.shiftrecorder.data.backup.BackupKeyFile
import com.genoma.shiftrecorder.data.backup.CloudBackupEngine
import com.genoma.shiftrecorder.data.backup.CloudBackupException
import com.genoma.shiftrecorder.data.backup.CloudBackupPlan
import com.genoma.shiftrecorder.data.backup.CloudCandidate
import com.genoma.shiftrecorder.data.backup.CloudIndex
import com.genoma.shiftrecorder.data.backup.CloudIndexEntry
import com.genoma.shiftrecorder.data.backup.CloudRestoreEngine
import com.genoma.shiftrecorder.data.backup.RestoreException
import com.genoma.shiftrecorder.data.backup.SyncApiClient
import com.genoma.shiftrecorder.data.backup.RecoveryCode
import com.genoma.shiftrecorder.data.vault.ExportPackager
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.data.vault.groups.ContactSignal
import com.genoma.shiftrecorder.data.vault.groups.GroupRepository
import com.genoma.shiftrecorder.data.vault.groups.ThreadSignal
import com.genoma.shiftrecorder.data.vault.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Consenso, chiave e caricamento del backup cifrato.
 *
 * Regola: senza consenso non parte nessuna richiesta di rete. La chiave del vault non
 * lascia mai il telefono in chiaro; il server riceve solo ciphertext e i metadati minimi
 * per sapere quanti byte ha ricevuto.
 */
class CloudBackupCoordinator(
    context: Context,
    private val vault: VaultRepository,
    private val prefs: CloudPrefs = CloudPrefs(context),
    private val apiClient: BackupApiClient = BackupApiClient(BuildConfig.API_BASE_URL),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    data class CloudError(val code: String, val detail: String? = null)

    data class State(
        val consentGiven: Boolean = false,
        val enabled: Boolean = false,
        val busy: Boolean = false,
        val blocked: Boolean = false,
        val blockReason: String? = null,
        val canResume: Boolean = false,
        val emailMasked: String? = null,
        val lastBackupAtMs: Long = 0L,
        val lastFiles: Int = 0,
        val lastBytes: Long = 0L,
        val uploadedFiles: Int = 0,
        val uploadedBytes: Long = 0L,
        val recoveryCode: String? = null,
        val needsLogin: Boolean = false,
        val error: CloudError? = null,
        val restoring: Boolean = false,
        val restoreDone: Int = 0,
        val restoreTotal: Int = 0,
        val restoreSummary: VaultRestore.Summary? = null,
        val restoreError: CloudError? = null,
        val restoredAtMs: Long = 0L,
    )

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<State> = _state.asStateFlow()

    // Il lock non e' un Mutex: un giro cancellato a meta' (rete bloccante) lo lasciava
    // occupato per sempre e il backup non ripartiva piu'. Con il timestamp si libera da solo.
    private val backupBusy = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile
    private var backupBusySinceMs: Long = 0L
    private val backupStaleMs = 10 * 60 * 1000L
    private val appContext = context.applicationContext

    private var pendingSession: String? = null
    private var pendingVmk: ByteArray? = null
    private var pendingKeyFile: ByteArray? = null

    val isEnabled: Boolean get() = prefs.enabled && prefs.consentAcknowledged

    val needsLogin: Boolean get() = _state.value.needsLogin

    /**
     * Push dei metadati appena il vault scrive una registrazione: l'outbox e' idempotente, quindi
     * un doppio invio non crea doppioni. Ritorna true solo se il server ha accettato tutto.
     */
    suspend fun syncNowSuspending(): Boolean = withContext(Dispatchers.IO) {
        if (!isEnabled) return@withContext false
        val token = prefs.sessionToken ?: return@withContext false
        val client = SyncApiClient(BuildConfig.API_BASE_URL, token)
        val syncDao = com.genoma.shiftrecorder.data.vault.VaultDatabase.get(appContext).syncDao()
        val coordinator = CloudSyncCoordinator(syncDao, prefs.deviceId)
        runCatching { coordinator.syncNow(client, BuildConfig.VERSION_NAME) }
            .onFailure { android.util.Log.w("ShiftCloud", "sync metadati fallito: ${it.message}") }
            .isSuccess
    }

    fun refresh() {
        _state.value = readState()
    }

    /** Accetta il consenso e prepara il primo backup con un codice nuovo. */
    fun startEnrollment(uiContext: Context) {
        if (_state.value.busy) return
        if (prefs.enabled) return
        val existing = loadVmk()
        if (existing != null && prefs.keyFile != null) {
            // Chiave gia' creata: si riattiva senza cambiare codice, altrimenti i backup
            // gia' caricati non sarebbero piu' riapribili.
            _state.value = _state.value.copy(busy = true, error = null)
            scope.launch {
                val resumed = signIn(uiContext)
                if (resumed != null) prefs.sessionToken = resumed
                _state.value = readState().copy(busy = false, canResume = true)
                if (resumed != null) {
                    prefs.enabled = true
                    prefs.consentAcknowledged = true
                    _state.value = readState()
                    CloudBackupScheduler.runNow(appContext)
                    backupNowInternal()
                }
            }
            return
        }
        _state.value = _state.value.copy(busy = true, error = null)
        scope.launch {
            val session = signIn(uiContext) ?: return@launch
            val vmk = BackupKeyFile.newVmk()
            val code = RecoveryCode.generate()
            val keyFile = BackupKeyFile.seal(vmk, code.toCharArray(), epoch = 1)
            pendingSession = session
            pendingVmk = vmk
            pendingKeyFile = keyFile
            _state.value = _state.value.copy(
                busy = false,
                recoveryCode = code,
                error = null,
            )
        }
    }

    /** L'utente ha scritto il codice: si salva la chiave e parte il primo backup. */
    fun confirmRecoverySaved() {
        val session = pendingSession ?: return
        val vmk = pendingVmk ?: return
        val keyFile = pendingKeyFile ?: return
        val code = _state.value.recoveryCode ?: return
        _state.value = _state.value.copy(busy = true, error = null)
        scope.launch {
            val sealedVmk = CloudSecretBox.seal(vmk)
            val sealedCode = CloudSecretBox.seal(code.toByteArray())
            if (sealedVmk == null || sealedCode == null) {
                _state.value = _state.value.copy(
                    busy = false,
                    error = CloudError("keystore_unavailable"),
                )
                return@launch
            }
            prefs.sessionToken = session
            prefs.role = "user"
            prefs.keyFile = keyFile
            prefs.sealedVmk = sealedVmk
            prefs.sealedRecoveryCode = sealedCode
            prefs.epoch = 1
            prefs.consentAcknowledged = true
            prefs.enabled = true
            pendingSession = null
            pendingVmk = null
            pendingKeyFile = null
            _state.value = readState()
            CloudBackupScheduler.schedule(appContext)
            CloudBackupScheduler.runNow(appContext)
            backupNowInternal()
        }
    }

    fun cancelEnrollment() {
        pendingSession = null
        pendingVmk = null
        pendingKeyFile = null
        _state.value = _state.value.copy(recoveryCode = null, busy = false)
    }

    fun backupNow() {
        if (!isEnabled) return
        scope.launch { backupNowInternal() }
    }

    /** Versione per il worker: attende la fine, cosi' il job non viene chiuso a meta'. */
    suspend fun backupNowSuspending(): Boolean {
        if (!isEnabled) return false
        return backupNowInternal()
    }

    /**
     * Ripristina il backup piu' recente con il codice di recupero.
     *
     * Serve l'accesso Google solo per leggere i propri blob: se la sessione non c'e'
     * si fa il login adesso. Il vault si popola a file verificati, mai a meta'.
     */
    fun restore(uiContext: Context, code: String) {
        if (code.isBlank() || _state.value.restoring) return
        _state.value = _state.value.copy(
            restoring = true,
            busy = true,
            restoreDone = 0,
            restoreTotal = 0,
            restoreSummary = null,
            restoreError = null,
            error = null,
        )
        scope.launch {
            val target = File(appContext.cacheDir, "restore-staging/" + System.currentTimeMillis())
            try {
                val session = prefs.sessionToken ?: signIn(uiContext)
                    ?: throw RestoreException("login", "accesso non riuscito")
                prefs.sessionToken = session
                val api = BackupApiClient(BuildConfig.API_BASE_URL)
                val syncApi = SyncApiClient(BuildConfig.API_BASE_URL, session)
                val engine = CloudRestoreEngine(api, session)
                val rows = withContext(Dispatchers.IO) { api.myBackups(session) }
                val tombstones = withContext(Dispatchers.IO) {
                    val ops = syncApi.pullAll(since = 0L, deviceId = prefs.deviceId)
                    VaultRestore.TombstoneIndex.fromOps(ops)
                }
                val opened = withContext(Dispatchers.IO) { engine.open(rows, code) }
                _state.value = _state.value.copy(restoreTotal = opened.entries.size)
                val result = withContext(Dispatchers.IO) {
                    engine.restore(opened, target) { done, total ->
                        _state.value = _state.value.copy(restoreDone = done, restoreTotal = total)
                    }
                }
                val summary = withContext(Dispatchers.IO) {
                    VaultRestore.apply(vault, appContext.filesDir, result.restored, tombstones = tombstones)
                }
                _state.value = _state.value.copy(
                    restoring = false,
                    busy = false,
                    restoreSummary = summary,
                    restoredAtMs = System.currentTimeMillis(),
                )
            } catch (error: RestoreException) {
                _state.value = _state.value.copy(
                    restoring = false,
                    busy = false,
                    restoreError = CloudError(error.code),
                )
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    restoring = false,
                    busy = false,
                    restoreError = mapError(error),
                )
            } finally {
                // Nessun plaintext temporaneo resta su disco al termine del ripristino.
                withContext(Dispatchers.IO) {
                    target.deleteRecursively()
                }
            }
        }
    }

    fun disable() {
        prefs.enabled = false
        prefs.clearSession()
        CloudBackupScheduler.cancel(appContext)
        _state.value = readState().copy(busy = false)
    }

    fun signInAgain(uiContext: Context) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, error = null)
        scope.launch {
            val session = signIn(uiContext)
            _state.value = _state.value.copy(busy = false)
            if (session != null) {
                prefs.sessionToken = session
                prefs.enabled = true
                _state.value = readState()
                CloudBackupScheduler.schedule(appContext)
                backupNowInternal()
            }
        }
    }

    fun revealRecoveryCode(): String? {
        val sealed = prefs.sealedRecoveryCode ?: return null
        val bytes = CloudSecretBox.open(sealed) ?: return null
        return String(bytes, Charsets.UTF_8)
    }

    // ---------------------------------------------------------------------------------------

    private suspend fun signIn(uiContext: Context): String? {
        val google = GoogleSignIn(uiContext)
        return when (val result = google.signIn()) {
            is GoogleSignIn.Result.Success -> {
                try {
                    val session = withContext(Dispatchers.IO) {
                        apiClient.loginWithIdToken(result.idToken)
                    }
                    prefs.emailMasked = session.emailMasked
                    prefs.expiresAt = session.expiresAt
                    prefs.role = session.role
                    session.token
                } catch (error: Exception) {
                    _state.value = _state.value.copy(busy = false, error = mapError(error))
                    null
                }
            }
            GoogleSignIn.Result.Cancelled -> {
                _state.value = _state.value.copy(busy = false, error = CloudError("login_cancelled"))
                null
            }
            GoogleSignIn.Result.NoAccount -> {
                _state.value = _state.value.copy(busy = false, error = CloudError("login_no_account"))
                null
            }
            is GoogleSignIn.Result.Failed -> {
                _state.value = _state.value.copy(
                    busy = false,
                    error = CloudError("login_failed", result.reason),
                )
                null
            }
        }
    }

    private suspend fun backupNowInternal(): Boolean {
        if (!backupBusy.compareAndSet(false, true)) {
            val age = System.currentTimeMillis() - backupBusySinceMs
            if (age in 0 until backupStaleMs) {
                android.util.Log.i("ShiftCloud", "backup saltato: giro gia' in corso da ${age / 1000}s")
                return false
            }
            android.util.Log.w("ShiftCloud", "backup: lock stantio da ${age / 1000}s, lo libero")
        }
        backupBusySinceMs = System.currentTimeMillis()
        try {
            val token = prefs.sessionToken
            if (token.isNullOrBlank() || isExpired(prefs.expiresAt)) {
                android.util.Log.i(
                    "ShiftCloud",
                    "backup saltato: sessione assente o scaduta (token=${!token.isNullOrBlank()} scaduta=${isExpired(prefs.expiresAt)})",
                )
                prefs.clearSession()
                _state.value = readState().copy(needsLogin = true)
                return false
            }
            val vmk = loadVmk()
            if (vmk == null) {
                android.util.Log.i("ShiftCloud", "backup saltato: chiave locale non decifrabile")
                _state.value = readState().copy(
                    blocked = true,
                    blockReason = "keyfile locale non decifrabile o assente",
                    error = CloudError("key_unavailable", "keyfile locale non decifrabile o assente"),
                )
                return false
            }
            val keyFile = prefs.keyFile
            if (keyFile == null || keyFile.isEmpty()) {
                android.util.Log.i("ShiftCloud", "backup saltato: keyfile locale assente")
                _state.value = readState().copy(
                    blocked = true,
                    blockReason = "keyfile locale assente: impossibile garantire il ripristino",
                    error = CloudError("key_unavailable", "keyfile locale assente"),
                )
                return false
            }
            _state.value = readState().copy(
                busy = true,
                blocked = false,
                blockReason = null,
                uploadedFiles = 0,
                uploadedBytes = 0,
                error = null,
            )
            withContext(Dispatchers.IO) {
                runBackup(token, vmk, keyFile)
            }
            return true
        } catch (error: KeyfileUploadBlockedException) {
            val reason = error.message ?: "upload del keyfile k-* fallito"
            Log.e(TAG, "backup bloccato (fail-closed keyfile): $reason")
            _state.value = readState().copy(
                busy = false,
                blocked = true,
                blockReason = reason,
                error = CloudError("keyfile_upload_failed", reason),
            )
            return false
        } catch (error: Exception) {
            Log.w(TAG, "backup: ${error.javaClass.simpleName} ${error.message} ${error.cause?.message}")
            _state.value = readState().copy(
                busy = false,
                error = mapError(error),
            )
            return false
        } finally {
            backupBusy.set(false)
            backupBusySinceMs = 0L
        }
    }

    private class KeyfileUploadBlockedException(reason: String, cause: Throwable? = null) : Exception(reason, cause)

    private suspend fun runBackup(token: String, vmk: ByteArray, keyFile: ByteArray) {
        android.util.Log.i("ShiftCloud", "runBackup start")
        val engine = CloudBackupEngine(
            api = apiClient,
            session = token,
            vmk = vmk,
            epoch = prefs.epoch,
            tempDir = File(appContext.cacheDir, "cloud"),
        )
        // Fail-closed: il keyfile k-* DEVE essere caricato con successo prima di qualsiasi
        // manifest o dato; senza k-* nel cloud il backup non e' valido e non si procede.
        val uploadedKey = try {
            engine.uploadRaw("k", keyFile)
        } catch (e: Exception) {
            throw KeyfileUploadBlockedException(
                "upload keyfile fallito: ${e.message ?: e.javaClass.simpleName}",
                e,
            )
        }
        if (!uploadedKey.id.startsWith("k-")) {
            throw KeyfileUploadBlockedException(
                "id keyfile non valido (${uploadedKey.id}): atteso prefisso k-",
            )
        }

        val records = vault.all()
        val messages = vault.messagesBetween(0, Long.MAX_VALUE)
        val folders = vault.allFolders()
        val links = vault.allFolderContacts()
        val batches = vault.importBatches()
        val contacts = BackupInventory.readContacts(appContext.contentResolver)
        val callLog = BackupInventory.readCallLog(appContext.contentResolver)
        val whatsAppMedia = BackupInventory.readWhatsAppMedia(appContext.contentResolver)
        val groupDao = runCatching { VaultDatabase.get(appContext).groupDao() }.getOrNull()
        // Classificazione locale prima di leggere i gruppi: il primo backup non deve uscire senza
        // gruppi solo perche' l'utente non ha ancora aperto la schermata Gruppi. Deterministico e
        // idempotente (fingerprint), nessun testo dei messaggi viene letto.
        runCatching {
            if (groupDao != null && messages.isNotEmpty()) {
                val weekAgo = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
                val signals = messages.groupBy { it.threadKey }.map { (threadKey, rows) ->
                    val title = rows.firstOrNull { it.threadTitle.isNotBlank() }?.threadTitle ?: threadKey
                    val senders = rows.mapNotNull { it.sender?.trim()?.takeIf(String::isNotEmpty) }.distinct()
                    ThreadSignal(
                        threadKey = threadKey,
                        threadTitle = title,
                        messageCount = rows.size,
                        isWhatsAppGroup = threadKey.startsWith("wa:") && senders.size > 1,
                        recentDaysActive = rows.asSequence()
                            .filter { it.sentAtEpochMs >= weekAgo }
                            .map {
                                java.time.Instant.ofEpochMilli(it.sentAtEpochMs)
                                    .atZone(java.time.ZoneId.systemDefault())
                                    .toLocalDate()
                            }
                            .distinct()
                            .count(),
                    )
                }
                val signalsContacts = contacts.map { contact ->
                    ContactSignal(
                        displayName = contact.name,
                        normalizedNumber = contact.normalized,
                        company = contact.company,
                    )
                }
                GroupRepository(groupDao).analyzeAndSave(
                    threads = signals,
                    contacts = signalsContacts,
                    isAdmin = CloudPrefs(appContext).role == "admin",
                    addressBookAvailable = contacts.isNotEmpty(),
                )
            }
        }
        val groups = runCatching { groupDao?.allNonDeleted().orEmpty() }.getOrDefault(emptyList())
            .filter { !it.rejected }
            .map { GroupRow(it.id, it.name, it.kind, it.confirmed) }
        val groupMembers = runCatching { groupDao?.allActiveMembers().orEmpty() }.getOrDefault(emptyList())
            .map { GroupMemberRow(it.groupId, it.threadKey) }
        val candidates = buildCandidates(
            records = records,
            messages = messages,
            folders = folders,
            links = links,
            contacts = contacts,
            callLog = callLog,
            whatsAppMedia = whatsAppMedia,
            groups = groups,
            groupMembers = groupMembers,
        )

        android.util.Log.i("ShiftCloud", "candidati=${candidates.size}")
        val entries = CloudIndex.parse(prefs.indexFile.takeIf { it.exists() }?.readText()).toMutableList()
        // T-213b: i file caricati prima che esistesse il verdetto non venivano piu' toccati.
        // Qui il metadato mancante si completa dal vault attuale, senza ricaricare un byte.
        val candidateByPath = candidates.associateBy { it.path }
        for (i in entries.indices) {
            val entry = entries[i]
            if (entry.quality != null && entry.durationMs != null) continue
            val candidate = candidateByPath[entry.path] ?: continue
            if (candidate.quality == null && candidate.durationMs == null) continue
            entries[i] = entry.copy(
                durationMs = entry.durationMs ?: candidate.durationMs,
                quality = entry.quality ?: candidate.quality,
                qualityBytesPerSecond = entry.qualityBytesPerSecond
                    ?: candidate.qualityBytesPerSecond,
            )
        }
        // La verita' e' il cloud, non l'indice locale: se un blob non c'e' (indice stantio
        // dopo un giro interrotto) va ricaricato, altrimenti il pannello resta indietro.
        val remote = runCatching { apiClient.myBackups(token) }.getOrNull()
        val uploaded = entries.map { it.sha256 }.toSet()
        // Gli id remoti sono l'impronta troncata a 56 caratteri: si confrontano gli id
        // veri (stesso remoteId), altrimenti ogni giro ricaricava tutti i 1,9 GB.
        val uploadedIds = remote?.map { it.id }?.toSet() ?: emptySet()
        val newOnes = if (remote != null) {
            val seen = HashSet<String>()
            candidates.filter { candidate ->
                val id = CloudBackupPlan.remoteId("f", candidate.sha256)
                candidate.sha256.isNotBlank() && seen.add(id) && id !in uploadedIds
            }
        } else {
            CloudBackupPlan.select(candidates, uploaded)
        }
        android.util.Log.i(
            "ShiftCloud",
            "cloud=${remote?.size ?: -1} caricati=${uploaded.size} daCaricare=${newOnes.size}",
        )
        var files = _state.value.uploadedFiles
        var bytes = _state.value.uploadedBytes
        var uploadedCount = 0
        for (candidate in newOnes) {
            if (uploadedCount % 20 == 0) {
                android.util.Log.i("ShiftCloud", "upload ${uploadedCount + 1}/${newOnes.size} ${candidate.path}")
            }
            val result = engine.uploadFile("f", File(candidate.sourcePath), candidate.sha256)
            // Lo stesso percorso non puo' comparire due volte nel manifest: vince la versione
            // appena caricata (es. i metadati cambiano, i file audio no).
            entries.removeAll { it.path == candidate.path }
            entries += CloudIndexEntry(
                id = result.id,
                path = candidate.path,
                kind = candidate.kind,
                sizeBytes = candidate.sizeBytes,
                sha256 = result.sha256,
                chunks = result.chunks,
                startedAtEpochMs = candidate.startedAtEpochMs,
                contactName = candidate.contactName,
                phoneNumber = candidate.phoneNumber,
                labels = candidate.labels,
                importBatchSha256 = candidate.importBatchSha256,
                durationMs = candidate.durationMs,
                quality = candidate.quality,
                qualityBytesPerSecond = candidate.qualityBytesPerSecond,
            )
            prefs.indexFile.writeText(CloudIndex.toJson(entries))
            files += 1
            uploadedCount += 1
            bytes += candidate.sizeBytes
            _state.value = _state.value.copy(uploadedFiles = files, uploadedBytes = bytes)
        }

        val now = System.currentTimeMillis()
        val snapshotId = snapshotId(now)
        val snapshot = CloudIndex.snapshot(
            entries = entries,
            batches = batches.map { batch ->
                BackupBatchEntry(
                    kind = batch.kind,
                    sourceName = batch.sourceName,
                    sourceSha256 = batch.sourceSha256,
                    entries = batch.entryCount,
                )
            },
            epoch = prefs.epoch,
            deviceId = prefs.deviceId,
            createdAtEpochMs = now,
            snapshotId = snapshotId,
            dedupSavedBytes = (candidates.sumOf { it.sizeBytes } - newOnes.sumOf { it.sizeBytes }).coerceAtLeast(0L),
        )
        engine.uploadBytes("m", com.genoma.shiftrecorder.data.backup.BackupManifest.pretty(snapshot).toByteArray())

        prefs.lastBackupAtMs = now
        prefs.lastFiles = entries.size
        prefs.lastBytes = entries.sumOf { it.sizeBytes }
        _state.value = readState().copy(busy = false, error = null)
    }

    private fun buildCandidates(
        records: List<com.genoma.shiftrecorder.data.vault.RecordingEntity>,
        messages: List<com.genoma.shiftrecorder.data.vault.MessageEntity>,
        folders: List<com.genoma.shiftrecorder.data.vault.FolderEntity>,
        links: List<com.genoma.shiftrecorder.data.vault.FolderContactEntity>,
        contacts: List<ContactRow> = emptyList(),
        callLog: List<CallLogRow> = emptyList(),
        whatsAppMedia: List<WhatsAppMediaRow> = emptyList(),
        groups: List<GroupRow> = emptyList(),
        groupMembers: List<GroupMemberRow> = emptyList(),
    ): List<CloudCandidate> {
        val out = ArrayList<CloudCandidate>()
        var totalAddedBytes = 0L

        val metadata = metadataCandidates(
            records, messages, folders, links, contacts, callLog, whatsAppMedia, groups, groupMembers,
        )
        out += metadata
        totalAddedBytes += metadata.sumOf { it.sizeBytes }

        records.forEach { record ->
            val file = File(record.filePath)
            if (!file.isFile || record.sha256.isBlank()) return@forEach
            val size = file.length()
            out += CloudCandidate(
                path = "audio/" + record.sessionId + "-s" + (record.segmentIndex + 1) + "-" + file.name,
                kind = "audio",
                sourcePath = record.filePath,
                sizeBytes = size,
                sha256 = sha256(file),
                startedAtEpochMs = record.startedAtEpochMs,
                contactName = record.contactName,
                phoneNumber = record.phoneNumber,
                labels = record.labelList,
                durationMs = record.durationMs.takeIf { it > 0 },
                quality = record.quality.takeIf { it.isNotBlank() },
                qualityBytesPerSecond = record.qualityBytesPerSecond.takeIf { it > 0 },
            )
            totalAddedBytes += size
        }
        messages.forEach { message ->
            val path = message.mediaPath ?: return@forEach
            val file = File(path)
            if (!file.isFile) return@forEach
            val size = file.length()
            out += CloudCandidate(
                path = "media/" + message.id + "-" + file.name,
                kind = "media",
                sourcePath = path,
                sizeBytes = size,
                sha256 = sha256(file),
                startedAtEpochMs = message.sentAtEpochMs,
                contactName = message.threadTitle,
            )
            totalAddedBytes += size
        }

        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        // Solo gli ultimi 3 mesi (scelta dell'utente): il resto del telefono non viene caricato.
        val mediaCutoffMs = System.currentTimeMillis() - WA_MEDIA_MAX_AGE_DAYS * 24L * 60L * 60L * 1000L
        // Piu' recenti prima: il primo backup utile parte dai media di oggi.
        val sortedWhatsApp = whatsAppMedia
            .filter { it.modifiedAtEpochMs <= 0L || it.modifiedAtEpochMs >= mediaCutoffMs }
            .sortedWith(
            compareByDescending<WhatsAppMediaRow> { it.modifiedAtEpochMs }
                .thenBy { it.displayName }
                .thenBy { it.relativePath },
        )
        for (wa in sortedWhatsApp) {
            if (wa.sizeBytes !in 1L..WA_MAX_SINGLE_FILE_BYTES) continue
            val file = readableMediaFile(wa) ?: continue
            val actualSize = file.length()
            if (actualSize !in 1L..WA_MAX_SINGLE_FILE_BYTES) continue
            if (totalAddedBytes + actualSize > MAX_BACKUP_BATCH_BYTES) break

            val dateTag = dateFmt.format(Date(wa.modifiedAtEpochMs.coerceAtLeast(0L)))
            val safeName = file.name.ifBlank { wa.displayName }
            out += CloudCandidate(
                path = "wa/$dateTag-$safeName",
                kind = "media",
                sourcePath = file.absolutePath,
                sizeBytes = actualSize,
                sha256 = sha256(file),
                startedAtEpochMs = wa.modifiedAtEpochMs,
                contactName = null,
            )
            totalAddedBytes += actualSize
        }

        return out
    }

    /**
     * Con scoped storage il path di WhatsApp non e' leggibile direttamente: si copia il
     * contenuto dal MediaStore in cache (una volta per file) e si carica quello.
     */
    private fun readableMediaFile(wa: WhatsAppMediaRow): File? {
        val direct = wa.sourcePath.takeIf { it.isNotBlank() }?.let { File(it) }
        if (direct != null && direct.isFile && direct.canRead()) return direct
        if (wa.contentUri.isBlank()) return null
        val cacheDir = File(appContext.cacheDir, "wa-upload").apply { mkdirs() }
        val name = wa.displayName.ifBlank { "media" }
        val target = File(cacheDir, name)
        if (target.isFile && (wa.sizeBytes <= 0L || target.length() == wa.sizeBytes)) return target
        return runCatching {
            appContext.contentResolver.openInputStream(android.net.Uri.parse(wa.contentUri))?.use { input ->
                target.outputStream().use { output -> input.copyTo(output, 256 * 1024) }
            }
            if (target.isFile && target.length() > 0) target else null
        }.getOrNull()
    }

    private fun metadataCandidates(
        records: List<com.genoma.shiftrecorder.data.vault.RecordingEntity>,
        messages: List<com.genoma.shiftrecorder.data.vault.MessageEntity>,
        folders: List<com.genoma.shiftrecorder.data.vault.FolderEntity>,
        links: List<com.genoma.shiftrecorder.data.vault.FolderContactEntity>,
        contacts: List<ContactRow> = emptyList(),
        callLog: List<CallLogRow> = emptyList(),
        whatsAppMedia: List<WhatsAppMediaRow> = emptyList(),
        groups: List<GroupRow> = emptyList(),
        groupMembers: List<GroupMemberRow> = emptyList(),
    ): List<CloudCandidate> {
        val dir = File(appContext.cacheDir, "cloud-meta").apply { mkdirs() }
        val files = listOf(
            "recordings.json" to stableRecordingsJson(records),
            "messages.json" to ExportPackager.messagesJson(messages).toByteArray(),
            "folders.json" to foldersJson(folders, links).toByteArray(),
            "contacts.json" to BackupInventory.contactsJson(contacts),
            "calllog.json" to BackupInventory.callLogJson(callLog),
            "wa_media.json" to BackupInventory.whatsAppMediaJson(whatsAppMedia),
            "groups.json" to GroupInventory.groupsJson(groups, groupMembers),
        )
        android.util.Log.i(
            "ShiftCloud",
            "metadata messages=${messages.size} bytes=" +
                (files.firstOrNull { it.first == "messages.json" }?.second?.size ?: 0),
        )
        return files.map { (name, bytes) ->
            val file = File(dir, name)
            file.writeBytes(bytes)
            CloudCandidate(
                path = "metadata/$name",
                kind = "metadata",
                sourcePath = file.absolutePath,
                sizeBytes = bytes.size.toLong(),
                sha256 = sha256(bytes),
            )
        }
    }

    /**
     * I metadati non devono cambiare solo perche' e' cambiata l'ora: un export con
     * "exported_at" diverso produrrebbe un file nuovo a ogni giro.
     */
    private fun stableRecordingsJson(
        records: List<com.genoma.shiftrecorder.data.vault.RecordingEntity>,
    ): ByteArray {
        val json = JSONObject(ExportPackager.json(records))
        json.remove("exported_at")
        return json.toString().toByteArray()
    }

    private fun foldersJson(
        folders: List<com.genoma.shiftrecorder.data.vault.FolderEntity>,
        links: List<com.genoma.shiftrecorder.data.vault.FolderContactEntity>,
    ): String {
        val root = JSONObject()
        root.put("schema", "shiftrecorder.folders.v1")
        root.put("folders", JSONArray().apply {
            folders.forEach { folder ->
                put(JSONObject().apply {
                    put("id", folder.id)
                    put("name", folder.name)
                    put("colorIndex", folder.colorIndex)
                    put("reserved", folder.reserved)
                    put("archived", folder.archived)
                })
            }
        })
        root.put("contacts", JSONArray().apply {
            links.forEach { link ->
                put(JSONObject().apply {
                    put("folderId", link.folderId)
                    put("contactKey", link.contactKey)
                    put("contactKind", link.contactKind)
                })
            }
        })
        return root.toString()
    }

    private fun loadVmk(): ByteArray? {
        val sealed = prefs.sealedVmk ?: return null
        return CloudSecretBox.open(sealed)
    }

    private fun readState(): State = State(
        consentGiven = prefs.consentAcknowledged,
        enabled = prefs.enabled && prefs.consentAcknowledged,
        busy = false,
        canResume = prefs.keyFile != null,
        emailMasked = prefs.emailMasked,
        lastBackupAtMs = prefs.lastBackupAtMs,
        lastFiles = prefs.lastFiles,
        lastBytes = prefs.lastBytes,
        needsLogin = prefs.enabled && prefs.sessionToken == null,
    )

    private fun mapError(error: Exception): CloudError = when (error) {
        is BackupApiException -> when (error.status) {
            401, 403 -> {
                prefs.clearSession()
                CloudError("session_expired")
            }
            else -> CloudError("server_error", error.code)
        }
        is CloudBackupException -> CloudError("hash_mismatch", error.message)
        is java.net.SocketTimeoutException -> CloudError("network_timeout")
        is java.io.IOException -> CloudError("network")
        else -> CloudError("upload_failed", error.message)
    }

    private fun isExpired(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return runCatching { Instant.parse(text).isBefore(Instant.now()) }.getOrDefault(false)
    }

    private companion object {
        const val TAG = "ShiftRecorderCloud"
        /** Tetto di eta' dei media WhatsApp caricati (3 mesi). */
        const val WA_MEDIA_MAX_AGE_DAYS = 92

        const val WA_MAX_SINGLE_FILE_BYTES = 26_214_400L
        const val MAX_BACKUP_BATCH_BYTES = 2_147_483_648L
    }

    private fun snapshotId(now: Long): String {
        val fmt = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val token = ByteArray(4).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        return fmt.format(Date(now)) + "-" + token
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
