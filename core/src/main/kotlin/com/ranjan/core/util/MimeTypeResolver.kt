package com.ranjan.core.util

/** Maps media file extensions to HTTP Content-Type MIME values. */
object MimeTypeResolver {

    fun resolveContentType(extension: String): String {
        val cleanExt = extension.trim().removePrefix(".").lowercase()
        return when (cleanExt) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            "avif" -> "image/avif"
            "svg" -> "image/svg+xml"
            "mp4" -> "video/mp4"
            "mov", "quicktime" -> "video/quicktime"
            "m4v" -> "video/x-m4v"
            "webm" -> "video/webm"
            "pdf" -> "application/pdf"
            else -> "application/octet-stream"
        }
    }
}
