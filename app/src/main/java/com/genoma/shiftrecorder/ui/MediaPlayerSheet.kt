@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.genoma.shiftrecorder.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import android.widget.Toast
import androidx.compose.ui.res.stringResource
import com.genoma.shiftrecorder.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.genoma.shiftrecorder.data.vault.ContactLabels
import com.genoma.shiftrecorder.data.vault.MediaKinds
import com.genoma.shiftrecorder.data.vault.MessageEntity
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.data.vault.crypto.SecureFileStore
import com.genoma.shiftrecorder.transcription.TranscriptionScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.URLConnection
import java.util.UUID

/**
 * Richiesta di apertura/riproduzione di un file originale dal vault (senza alcuna conversione).
 */
data class MediaPlaybackRequest(
    val title: String,
    val subtitle: String?,
    val filePath: String,
    val mediaKind: String,
    val mimeType: String,
    val durationHintMs: Long = 0L,
    /** Solo per le registrazioni del vault: i messaggi importati non hanno trascrizione. */
    val recordingId: Long? = null,
)

/**
 * Rileva il tipo media e il MIME originale seguendo l'ordine prescritto:
 * 1) `MessageEntity.mediaMime` se presente
 * 2) `MediaKinds.fromName(file.name)`
 * 3) `ContentResolver.getType(uri)` / `URLConnection.guessContentTypeFromName`
 */
object OriginalMediaResolver {

    const val KIND_AUDIO = "AUDIO"
    const val KIND_VIDEO = "VIDEO"
    const val KIND_IMAGE = "IMAGE"
    const val KIND_DOCUMENT = "DOCUMENT"
    const val KIND_TEXT = "TEXT"

    fun resolveMime(context: Context, file: File, explicitMime: String?): String {
        val cleanExplicit = explicitMime?.trim()?.takeIf { it.isNotEmpty() && it != "*/*" }
        if (cleanExplicit != null) return cleanExplicit

        val kindFromName = runCatching { MediaKinds.fromName(file.name) }.getOrNull()?.kind
        val mimeFromName = mimeForKindAndName(kindFromName, file.name)
        if (mimeFromName != null) return mimeFromName

        val fromResolver = runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            context.contentResolver.getType(uri)
        }.getOrNull()?.takeIf { it.isNotBlank() && it != "*/*" }
        if (fromResolver != null) return fromResolver

        return URLConnection.guessContentTypeFromName(file.name) ?: "application/octet-stream"
    }

    fun normalizeKind(rawKind: String?, fileName: String?, mimeType: String?): String {
        val upper = rawKind?.trim()?.uppercase()
        when (upper) {
            "AUDIO", "VOICE", "PTT" -> return KIND_AUDIO
            "VIDEO" -> return KIND_VIDEO
            "IMAGE", "PHOTO", "STICKER" -> return KIND_IMAGE
            "DOCUMENT", "DOC", "FILE", "PDF" -> return KIND_DOCUMENT
            "TEXT" -> return KIND_TEXT
        }
        val fromName = fileName?.let { runCatching { MediaKinds.fromName(it) }.getOrNull()?.kind }?.uppercase()
        when (fromName) {
            "AUDIO" -> return KIND_AUDIO
            "VIDEO" -> return KIND_VIDEO
            "IMAGE" -> return KIND_IMAGE
            "DOCUMENT" -> return KIND_DOCUMENT
        }
        val mime = mimeType?.lowercase().orEmpty()
        return when {
            mime.startsWith("audio/") -> KIND_AUDIO
            mime.startsWith("video/") -> KIND_VIDEO
            mime.startsWith("image/") -> KIND_IMAGE
            mime.isNotBlank() && !mime.startsWith("text/") -> KIND_DOCUMENT
            else -> KIND_TEXT
        }
    }

    private fun mimeForKindAndName(kind: String?, fileName: String): String? {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "opus" -> "audio/ogg"
            "ogg", "oga" -> "audio/ogg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "amr" -> "audio/amr"
            "3gp" -> if (kind.equals("VIDEO", ignoreCase = true)) "video/3gpp" else "audio/3gpp"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic" -> "image/heic"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            "csv" -> "text/csv"
            "json" -> "application/json"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            else -> when (kind?.uppercase()) {
                "AUDIO" -> "audio/*"
                "VIDEO" -> "video/*"
                "IMAGE" -> "image/*"
                else -> null
            }
        }
    }

    fun fromRecording(context: Context, record: RecordingEntity): MediaPlaybackRequest {
        val file = File(record.filePath)
        val mime = resolveMime(context, file, null)
        return MediaPlaybackRequest(
            // Nome e numero insieme: il player non deve dire "Chiamata registrata".
            title = ContactLabels.displayWithNumber(
                contactName = record.contactName,
                phoneNumber = record.phoneNumber,
                fallbackTitle = record.liveTitle,
                unknown = context.getString(R.string.vault_unknown_contact),
            ),
            subtitle = file.name,
            filePath = record.filePath,
            mediaKind = KIND_AUDIO,
            mimeType = mime,
            durationHintMs = record.durationMs,
            recordingId = record.id,
        )
    }

    fun fromMessage(context: Context, message: MessageEntity): MediaPlaybackRequest? {
        val path = message.mediaPath?.takeIf { it.isNotBlank() } ?: return null
        val file = File(path)
        val mime = resolveMime(context, file, message.mediaMime)
        val kind = normalizeKind(message.mediaKind, message.mediaName ?: file.name, mime)
        return MediaPlaybackRequest(
            title = ContactLabels.display(
                contactName = message.sender,
                phoneNumber = null,
                fallbackTitle = message.threadTitle,
                unknown = context.getString(R.string.vault_unknown_contact),
            ),
            subtitle = message.mediaName ?: file.name,
            filePath = path,
            mediaKind = kind,
            mimeType = mime,
            durationHintMs = 0L,
        )
    }

    fun openDocumentExternal(context: Context, file: File, mimeType: String): Result<Unit> = runCatching {
        if (!file.exists()) error("file non piu' nel vault")
        if (SecureFileStore.isEncrypted(file)) {
            error("Documento cifrato nel vault: esportalo dal pacchetto protetto per aprirlo con app esterne senza lasciare copie in chiaro su disco")
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val resolved = context.packageManager.queryIntentActivities(intent, 0)
        if (resolved.isEmpty()) {
            error("Nessuna app installata sul dispositivo puo' aprire questo documento ($mimeType)")
        }
        context.startActivity(intent)
    }
}

/**
 * Gestore ibrido per la decifratura on-demand di file media nel vault:
 * - Sotto [DEFAULT_IN_MEMORY_THRESHOLD_BYTES] (20 MB): decifra una sola volta in RAM con random-access
 *   istantaneo e azzera il buffer in [dispose].
 * - Sopra la soglia: decifra in streaming verso un file temporaneo privato in `cacheDir` per evitare
 *   [OutOfMemoryError] sull'heap JVM, servendo i seek tramite [RandomAccessFile] e sovrascrivendo/cancellando
 *   il temporaneo alla chiusura.
 */
internal class VaultPlaybackSession(
    private val file: File,
    private val cacheDir: File,
    private val inMemoryThresholdBytes: Long = DEFAULT_IN_MEMORY_THRESHOLD_BYTES,
    private val decryptToBytes: (File) -> ByteArray = SecureFileStore::readDecryptedBytes,
    private val openDecryptStream: (File) -> InputStream = SecureFileStore::openDecryptedStream,
    private val plaintextLengthFn: (File) -> Long = SecureFileStore::plaintextLength,
) {
    private var inMemoryBytes: ByteArray? = null
    private var tempFile: File? = null
    private var raf: RandomAccessFile? = null
    private var resolvedLength: Long = -1L
    private var disposed = false

    val usesTempFile: Boolean
        @Synchronized get() = tempFile != null

    @Synchronized
    fun ensurePrepared(): Long {
        if (disposed) throw IOException("Sessione playback gia' chiusa")
        if (resolvedLength >= 0L) return resolvedLength

        val declaredLength = plaintextLengthFn(file)
        if (declaredLength <= inMemoryThresholdBytes) {
            val bytes = decryptToBytes(file)
            inMemoryBytes = bytes
            resolvedLength = bytes.size.toLong()
        } else {
            val dir = File(cacheDir, TEMP_DIR_NAME).apply { mkdirs() }
            val tmp = File(dir, "${UUID.randomUUID()}.media")
            var copied = 0L
            try {
                openDecryptStream(file).use { input ->
                    FileOutputStream(tmp).use { output ->
                        val buf = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            if (n > 0) {
                                output.write(buf, 0, n)
                                copied += n
                            }
                        }
                        output.flush()
                    }
                }
                tempFile = tmp
                raf = RandomAccessFile(tmp, "r")
                resolvedLength = copied
            } catch (t: Throwable) {
                wipeAndDeleteFile(tmp)
                throw if (t is IOException) t else IOException("Errore preparazione stream decifrato", t)
            }
        }
        return resolvedLength
    }

    @Synchronized
    fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
        if (disposed) throw IOException("Sessione playback chiusa")
        val total = ensurePrepared()
        if (position < 0L || position > total) {
            throw IOException("Posizione seek oltre la fine del file decifrato")
        }
        if (length == 0) return 0
        if (position == total) return C.RESULT_END_OF_INPUT

        val mem = inMemoryBytes
        if (mem != null) {
            val available = (mem.size.toLong() - position).coerceAtMost(length.toLong()).toInt()
            if (available <= 0) return C.RESULT_END_OF_INPUT
            System.arraycopy(mem, position.toInt(), buffer, offset, available)
            return available
        }

        val reader = raf ?: throw IOException("Reader temporaneo non disponibile")
        reader.seek(position)
        val n = reader.read(buffer, offset, length)
        return if (n < 0) C.RESULT_END_OF_INPUT else n
    }

    @Synchronized
    fun dispose() {
        disposed = true
        inMemoryBytes?.fill(0)
        inMemoryBytes = null
        runCatching { raf?.close() }
        raf = null
        tempFile?.let { wipeAndDeleteFile(it) }
        tempFile = null
        resolvedLength = -1L
    }

    companion object {
        const val DEFAULT_IN_MEMORY_THRESHOLD_BYTES: Long = 20L * 1024L * 1024L
        const val TEMP_DIR_NAME: String = "vault_media_tmp"

        fun purgeOrphanedTempFiles(cacheDir: File) {
            val dir = File(cacheDir, TEMP_DIR_NAME)
            if (!dir.exists() || !dir.isDirectory) return
            dir.listFiles()?.forEach { f ->
                if (f.isFile) wipeAndDeleteFile(f)
            }
        }

        private fun wipeAndDeleteFile(target: File) {
            if (!target.exists()) return
            runCatching {
                val len = target.length()
                if (len > 0L) {
                    val zeros = ByteArray(8192)
                    RandomAccessFile(target, "rw").use { rf ->
                        rf.seek(0L)
                        var remaining = len
                        while (remaining > 0L) {
                            val chunk = minOf(remaining, zeros.size.toLong()).toInt()
                            rf.write(zeros, 0, chunk)
                            remaining -= chunk
                        }
                        rf.fd.sync()
                    }
                }
            }
            runCatching { target.delete() }
        }
    }
}

/**
 * DataSource Media3 appoggiato a [VaultPlaybackSession] per servire seek e probing
 * di ExoPlayer senza i limiti di `CipherInputStream.skip()` con AES/GCM.
 */
private class VaultEncryptedDataSource(
    private val session: VaultPlaybackSession,
) : BaseDataSource(/* isNetwork = */ false) {

    private var uri: Uri? = null
    private var position: Long = 0L
    private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val totalPlaintextLength = session.ensurePrepared()
        if (dataSpec.position > totalPlaintextLength) {
            throw IOException("Posizione seek oltre la fine del file decifrato")
        }
        position = dataSpec.position
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.length
        } else {
            totalPlaintextLength - dataSpec.position
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        val bytesToRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            minOf(bytesRemaining, length.toLong()).toInt()
        }

        val read = session.readAt(position, buffer, offset, bytesToRead)
        if (read == C.RESULT_END_OF_INPUT || read < 0) {
            return C.RESULT_END_OF_INPUT
        }
        position += read.toLong()
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining -= read.toLong()
        }
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}

/**
 * Player modale riusabile per audio, video e immagini nel formato originale.
 * Audio e video usano AndroidX Media3 ExoPlayer direttamente sul `filePath` nel vault.
 */
@Composable
fun MediaPlayerSheet(
    request: MediaPlaybackRequest,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val file = remember(request.filePath) { File(request.filePath) }
    val exists = remember(request.filePath) { file.exists() && file.canRead() }
    var fullScreen by remember { mutableStateOf(false) }
    val shareScope = rememberCoroutineScope()

    if (fullScreen && request.mediaKind == OriginalMediaResolver.KIND_VIDEO && exists) {
        Dialog(
            onDismissRequest = { fullScreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier.fillMaxSize().testTag("media_player_fullscreen"),
                color = Color.Black,
            ) {
                ExoMediaContent(
                    request = request,
                    file = file,
                    isVideo = true,
                    fullScreen = true,
                    onToggleFullScreen = { fullScreen = false },
                    onClose = {
                        fullScreen = false
                        onDismiss()
                    },
                )
            }
        }
        return
    }

    GenomaSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Il foglio arriva a filo dello schermo: senza margine l'ultima riga di azioni
                // (Riprova) finisce sotto la barra gesti e diventa difficile da toccare.
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp)
                .testTag("media_player_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = request.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val sub = buildString {
                        request.subtitle?.let { append(it).append(" · ") }
                        append(request.mimeType)
                    }
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // T-210: la stessa funzione del pannello, dall'app. Il vault resta cifrato:
                // si decifra nel flusso di copia, non su disco.
                IconButton(
                    onClick = {
                        val shownName = DeviceExport.downloadName(request.subtitle ?: file.name, file.name)
                        val res = DeviceExport.saveFile(context, file, shownName, request.mimeType)
                        val msg = if (res.ok) {
                            context.getString(R.string.save_done_downloads, res.name)
                        } else {
                            context.getString(R.string.save_failed)
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("media_save_download"),
                ) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.save_to_downloads),
                    )
                }
                // Condivisione: la copia in chiaro vive in cache, il vault resta cifrato.
                IconButton(
                    onClick = {
                        shareScope.launch {
                            val shownName = DeviceExport.downloadName(request.subtitle ?: file.name, file.name)
                            val prepared = withContext(Dispatchers.IO) {
                                SharePrep.prepare(context, file, shownName)
                            }
                            val shared = prepared != null && ShareGateway.shareAudio(
                                context = context,
                                audio = prepared,
                                title = request.title,
                                mime = SharePrep.mimeOrDefault(request.mimeType),
                            )
                            val failure = when {
                                prepared == null -> R.string.share_unavailable
                                !shared -> R.string.share_failed
                                else -> null
                            }
                            failure?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                        }
                    },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("media_share"),
                ) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.share_audio),
                    )
                }
                // Trascrizione on-device: accanto a Share e Download, solo per le registrazioni.
                if (request.recordingId != null && request.mediaKind == OriginalMediaResolver.KIND_AUDIO) {
                    IconButton(
                        onClick = {
                            TranscriptionScheduler.enqueue(context, request.recordingId, force = true)
                        },
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("media_transcribe"),
                    ) {
                        Icon(
                            Icons.Rounded.Subtitles,
                            contentDescription = stringResource(R.string.transcribe_action),
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("media_player_close"),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Chiudi riproduttore")
                }
            }

            if (!exists) {
                MissingVaultFileCard(filePath = request.filePath, onDismiss = onDismiss)
                return@Column
            }

            when (request.mediaKind) {
                OriginalMediaResolver.KIND_AUDIO -> ExoMediaContent(
                    request = request,
                    file = file,
                    isVideo = false,
                    fullScreen = false,
                    onToggleFullScreen = {},
                    onClose = onDismiss,
                )

                OriginalMediaResolver.KIND_VIDEO -> ExoMediaContent(
                    request = request,
                    file = file,
                    isVideo = true,
                    fullScreen = false,
                    onToggleFullScreen = { fullScreen = true },
                    onClose = onDismiss,
                )

                OriginalMediaResolver.KIND_IMAGE -> ZoomableImageContent(
                    file = file,
                    onClose = onDismiss,
                )

                else -> DocumentOpenCard(
                    file = file,
                    mimeType = request.mimeType,
                    onOpen = { OriginalMediaResolver.openDocumentExternal(context, file, request.mimeType) },
                    onDismiss = onDismiss,
                )
            }

            request.recordingId?.let { recordingId ->
                TranscriptCard(
                    recordingId = recordingId,
                    durationMs = request.durationHintMs,
                    title = request.title,
                )
            }
        }
    }
}

@Composable
private fun ExoMediaContent(
    request: MediaPlaybackRequest,
    file: File,
    isVideo: Boolean,
    fullScreen: Boolean,
    onToggleFullScreen: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(request.durationHintMs.coerceAtLeast(0L)) }
    var codecError by remember { mutableStateOf<String?>(null) }

    val playbackSession = remember(file.absolutePath) {
        VaultPlaybackSession(file = file, cacheDir = context.cacheDir)
    }
    val exoPlayer = remember(file.absolutePath, request.mimeType) {
        val dataSourceFactory = DataSource.Factory { VaultEncryptedDataSource(playbackSession) }
        val validMime = request.mimeType.trim()
            .takeIf { it.isNotEmpty() && it != "application/octet-stream" && !it.endsWith("/*") }
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.fromFile(file))
            .apply { if (validMime != null) setMimeType(validMime) }
            .build()
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                setMediaItem(mediaItem)
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(exoPlayer, playbackSession) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val d = exoPlayer.duration
                    if (d > 0L) durationMs = d
                } else if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isPlaying = false
                codecError = if (isVideo) {
                    "formato video non supportato su questo dispositivo (${error.errorCodeName})"
                } else {
                    "formato audio non supportato su questo dispositivo (${error.errorCodeName})"
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            runCatching { exoPlayer.stop() }
            runCatching { exoPlayer.release() }
            playbackSession.dispose()
        }
    }

    LaunchedEffect(exoPlayer, isPlaying) {
        while (isPlaying) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val d = exoPlayer.duration
            if (d > 0L) durationMs = d
            delay(200L)
        }
    }

    val err = codecError
    if (err != null) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth().testTag("media_player_error"),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
                OutlinedButton(
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text("Chiudi")
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (isVideo) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fullScreen) Modifier.weight(1f) else Modifier.height(240.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
                    .testTag("media_video_surface"),
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = true
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        }
                    },
                    update = { view ->
                        if (view.player !== exoPlayer) view.player = exoPlayer
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = {
                            if (exoPlayer.isPlaying) {
                                exoPlayer.pause()
                            } else {
                                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                    exoPlayer.seekTo(0L)
                                }
                                exoPlayer.play()
                            }
                        },
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("media_player_play_pause"),
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pausa" else "Riproduci",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }

                    Text(
                        text = formatDuration(positionMs),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                    )

                    val fraction = if (durationMs > 0L) {
                        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    Slider(
                        value = fraction,
                        onValueChange = { value ->
                            if (durationMs > 0L) {
                                val target = (durationMs * value.coerceIn(0f, 1f)).toLong()
                                exoPlayer.seekTo(target)
                                positionMs = target
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("media_player_seek"),
                    )

                    Text(
                        text = formatDuration(durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                    )

                    if (isVideo) {
                        IconButton(
                            onClick = onToggleFullScreen,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("media_player_fullscreen_toggle"),
                        ) {
                            Icon(
                                imageVector = if (fullScreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = if (fullScreen) "Esci da schermo intero" else "Schermo intero",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomableImageContent(
    file: File,
    onClose: () -> Unit,
) {
    var bitmap by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }
    var decodeFailed by remember(file.absolutePath) { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(file.absolutePath) {
        decodeFailed = false
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val plainBytes = SecureFileStore.readDecryptedBytes(file)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val source = ImageDecoder.createSource(java.nio.ByteBuffer.wrap(plainBytes))
                        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                            val maxDim = maxOf(info.size.width, info.size.height)
                            if (maxDim > 2048) {
                                val sample = (maxDim / 2048).coerceAtLeast(1)
                                decoder.setTargetSampleSize(sample)
                            }
                        }
                    } else {
                        BitmapFactory.decodeByteArray(plainBytes, 0, plainBytes.size)
                    }
                } finally {
                    plainBytes.fill(0)
                }
            }.getOrNull()
        }
        if (bitmap == null) decodeFailed = true
    }

    if (decodeFailed) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth().testTag("media_image_error"),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Immagine non leggibile nel formato originale",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                OutlinedButton(
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text("Chiudi")
                }
            }
        }
        return
    }

    val bmp = bitmap
    if (bmp == null) {
        Box(
            modifier = Modifier.fillMaxWidth().height(220.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Caricamento immagine...", style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = nextScale
                        offset = if (nextScale <= 1.02f) {
                            Offset.Zero
                        } else {
                            Offset(offset.x + pan.x, offset.y + pan.y)
                        }
                    }
                }
                .testTag("media_image_viewer"),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )
        }
        Text(
            text = "Pizzica con due dita per ingrandire · ${formatBytes(SecureFileStore.plaintextLength(file))}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DocumentOpenCard(
    file: File,
    mimeType: String,
    onOpen: () -> Result<Unit>,
    onDismiss: () -> Unit,
) {
    var openError by remember { mutableStateOf<String?>(null) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().testTag("media_document_card"),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Dimensione: ${formatBytes(SecureFileStore.plaintextLength(file))} · MIME: $mimeType",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            openError?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("media_document_error"),
                )
            }
            Button(
                onClick = {
                    onOpen().onFailure { err ->
                        openError = err.message ?: "Nessuna app disponibile per aprire il documento"
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("media_document_open_btn"),
            ) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Apri con app del telefono")
            }
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text("Chiudi")
            }
        }
    }
}

@Composable
private fun MissingVaultFileCard(
    filePath: String,
    onDismiss: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth().testTag("media_file_missing"),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = "file non piu' nel vault",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Text(
                text = filePath.substringAfterLast('/'),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text("Chiudi")
            }
        }
    }
}

