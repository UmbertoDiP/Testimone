package com.genoma.shiftrecorder.data.vault

object MediaKinds {

    const val KIND_AUDIO = "audio"
    const val KIND_VIDEO = "video"
    const val KIND_IMAGE = "image"
    const val KIND_DOCUMENT = "document"
    const val KIND_TEXT = "text"

    data class MediaDescriptor(
        val kind: String,
        val mime: String
    )

    private val EXTENSION_MAP: Map<String, MediaDescriptor> = mapOf(
        // Audio
        "opus" to MediaDescriptor(KIND_AUDIO, "audio/ogg"),
        "ogg" to MediaDescriptor(KIND_AUDIO, "audio/ogg"),
        "oga" to MediaDescriptor(KIND_AUDIO, "audio/ogg"),
        "m4a" to MediaDescriptor(KIND_AUDIO, "audio/mp4"),
        "aac" to MediaDescriptor(KIND_AUDIO, "audio/aac"),
        "mp3" to MediaDescriptor(KIND_AUDIO, "audio/mpeg"),
        "wav" to MediaDescriptor(KIND_AUDIO, "audio/wav"),
        "amr" to MediaDescriptor(KIND_AUDIO, "audio/amr"),
        // Video
        "mp4" to MediaDescriptor(KIND_VIDEO, "video/mp4"),
        "3gp" to MediaDescriptor(KIND_VIDEO, "video/3gpp"),
        "webm" to MediaDescriptor(KIND_VIDEO, "video/webm"),
        "mkv" to MediaDescriptor(KIND_VIDEO, "video/x-matroska"),
        "mov" to MediaDescriptor(KIND_VIDEO, "video/quicktime"),
        // Image
        "jpg" to MediaDescriptor(KIND_IMAGE, "image/jpeg"),
        "jpeg" to MediaDescriptor(KIND_IMAGE, "image/jpeg"),
        "png" to MediaDescriptor(KIND_IMAGE, "image/png"),
        "webp" to MediaDescriptor(KIND_IMAGE, "image/webp"),
        "gif" to MediaDescriptor(KIND_IMAGE, "image/gif"),
        "heic" to MediaDescriptor(KIND_IMAGE, "image/heic"),
        "heif" to MediaDescriptor(KIND_IMAGE, "image/heic"),
        "bmp" to MediaDescriptor(KIND_IMAGE, "image/bmp"),
        // Document
        "pdf" to MediaDescriptor(KIND_DOCUMENT, "application/pdf"),
        "vcf" to MediaDescriptor(KIND_DOCUMENT, "text/vcard"),
        "txt" to MediaDescriptor(KIND_DOCUMENT, "text/plain"),
        "csv" to MediaDescriptor(KIND_DOCUMENT, "text/csv"),
        "doc" to MediaDescriptor(KIND_DOCUMENT, "application/msword"),
        "docx" to MediaDescriptor(
            KIND_DOCUMENT,
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        ),
        "xls" to MediaDescriptor(KIND_DOCUMENT, "application/vnd.ms-excel"),
        "xlsx" to MediaDescriptor(
            KIND_DOCUMENT,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        ),
        "ppt" to MediaDescriptor(KIND_DOCUMENT, "application/vnd.ms-powerpoint"),
        "pptx" to MediaDescriptor(
            KIND_DOCUMENT,
            "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        )
    )

    fun fromName(fileName: String): MediaDescriptor? {
        val cleanName = fileName.substringAfterLast('/').substringAfterLast('\\')
        val dotIndex = cleanName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex == cleanName.length - 1) {
            return null
        }
        val ext = cleanName.substring(dotIndex + 1).lowercase()
        return EXTENSION_MAP[ext]
    }

    fun kindOf(mime: String?): String {
        if (mime.isNullOrBlank()) return KIND_DOCUMENT
        val normalized = mime.trim().lowercase()
        return when {
            normalized.startsWith("audio/") -> KIND_AUDIO
            normalized.startsWith("video/") -> KIND_VIDEO
            normalized.startsWith("image/") -> KIND_IMAGE
            else -> KIND_DOCUMENT
        }
    }
}
