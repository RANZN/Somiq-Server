package com.ranjan.core.util

/** Maps media file extensions to HTTP Content-Type MIME values. */
object MimeTypeResolver {

    private val mimeTypesByExtension = mapOf(
        // Images
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "avif" to "image/avif",
        "svg" to "image/svg+xml",
        // Video
        "mp4" to "video/mp4",
        "mov" to "video/quicktime",
        "quicktime" to "video/quicktime",
        "m4v" to "video/x-m4v",
        "webm" to "video/webm",
        "3gp" to "video/3gpp",
        "mkv" to "video/x-matroska",
        // Audio
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "flac" to "audio/flac",
        "amr" to "audio/amr",
        "weba" to "audio/webm",
        // Documents
        "pdf" to "application/pdf"
    )

    fun resolveContentType(extension: String): String {
        val cleanExt = extension.trim().removePrefix(".").lowercase()
        return mimeTypesByExtension[cleanExt] ?: "application/octet-stream"
    }
}
