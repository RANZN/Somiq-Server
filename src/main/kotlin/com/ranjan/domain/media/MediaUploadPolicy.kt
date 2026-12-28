package com.ranjan.domain.media

enum class MediaCategory {
    IMAGE,
    VIDEO,
    AUDIO,
    OTHER
}

/** Category-based upload size limits enforced across all storage backends. */
object MediaUploadPolicy {
    const val MAX_IMAGE_BYTES = 20L * 1024 * 1024 // 20 MB
    const val MAX_AUDIO_BYTES = 25L * 1024 * 1024 // 25 MB
    const val MAX_VIDEO_BYTES = 100L * 1024 * 1024 // 100 MB
    const val MAX_OTHER_BYTES = 10L * 1024 * 1024 // 10 MB

    private val imageExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "heic", "heif", "avif", "svg")
    private val videoExtensions = setOf("mp4", "mov", "quicktime", "m4v", "webm", "3gp", "mkv")
    private val audioExtensions = setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac", "amr", "weba")

    fun resolveCategory(extension: String, contentType: String? = null): MediaCategory {
        val cleanType = contentType?.substringBefore(';')?.trim()?.lowercase()
        when {
            cleanType?.startsWith("image/") == true -> return MediaCategory.IMAGE
            cleanType?.startsWith("video/") == true -> return MediaCategory.VIDEO
            cleanType?.startsWith("audio/") == true -> return MediaCategory.AUDIO
        }

        val cleanExt = extension.trim().removePrefix(".").lowercase()
        return when (cleanExt) {
            in imageExtensions -> MediaCategory.IMAGE
            in videoExtensions -> MediaCategory.VIDEO
            in audioExtensions -> MediaCategory.AUDIO
            else -> MediaCategory.OTHER
        }
    }

    fun maxBytesFor(category: MediaCategory): Long = when (category) {
        MediaCategory.IMAGE -> MAX_IMAGE_BYTES
        MediaCategory.AUDIO -> MAX_AUDIO_BYTES
        MediaCategory.VIDEO -> MAX_VIDEO_BYTES
        MediaCategory.OTHER -> MAX_OTHER_BYTES
    }

    fun limitMessageFor(category: MediaCategory): String = when (category) {
        MediaCategory.IMAGE -> "Image exceeds maximum allowed size of 20 MB"
        MediaCategory.AUDIO -> "Audio exceeds maximum allowed size of 25 MB"
        MediaCategory.VIDEO -> "Video exceeds maximum allowed size of 100 MB"
        MediaCategory.OTHER -> "File exceeds maximum allowed size of 10 MB"
    }
}
