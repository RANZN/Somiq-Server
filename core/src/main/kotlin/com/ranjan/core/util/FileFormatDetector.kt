package com.ranjan.core.util

/** Detects media file extensions from leading magic bytes. */
object FileFormatDetector {

    fun detectExtension(bytes: ByteArray): String = detectExtensionOrNull(bytes) ?: "jpg"

    fun detectExtensionOrNull(bytes: ByteArray): String? {
        if (bytes.size <= 8) return null

        // PNG signature
        if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte()) {
            return "png"
        }
        // JPEG signature
        if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
            return "jpg"
        }
        // GIF signature
        if (bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte()) {
            return "gif"
        }
        // RIFF containers: WebP or WAV
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
        ) {
            val formType = String(bytes.sliceArray(8 until 12), Charsets.US_ASCII)
            when (formType) {
                "WEBP" -> return "webp"
                "WAVE" -> return "wav"
            }
        }
        // OGG signature
        if (bytes[0] == 'O'.code.toByte() && bytes[1] == 'g'.code.toByte() &&
            bytes[2] == 'g'.code.toByte() && bytes[3] == 'S'.code.toByte()
        ) {
            return "ogg"
        }
        // FLAC signature
        if (bytes[0] == 'f'.code.toByte() && bytes[1] == 'L'.code.toByte() &&
            bytes[2] == 'a'.code.toByte() && bytes[3] == 'C'.code.toByte()
        ) {
            return "flac"
        }
        // MP3 (ID3 tag or MPEG frame sync)
        if ((bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) ||
            (bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xE0) == 0xE0)
        ) {
            return "mp3"
        }
        // WebM / Matroska EBML header
        if (bytes[0] == 0x1A.toByte() && bytes[1] == 0x45.toByte() &&
            bytes[2] == 0xDF.toByte() && bytes[3] == 0xA3.toByte()
        ) {
            return "webm"
        }
        // ISO Base Media File Format: ftyp (MP4, M4A, MOV)
        if (bytes.size >= 12) {
            val box = String(bytes.sliceArray(4 until 8), Charsets.US_ASCII)
            if (box == "ftyp") {
                val brand = String(bytes.sliceArray(8 until 12), Charsets.US_ASCII)
                return when {
                    brand.startsWith("qt") -> "mov"
                    brand.startsWith("M4A") -> "m4a"
                    else -> "mp4"
                }
            }
            val legacyFtyp = String(bytes.sliceArray(4 until 12), Charsets.US_ASCII)
            if (legacyFtyp.contains("ftyp")) {
                return "mp4"
            }
        }
        return null
    }
}
