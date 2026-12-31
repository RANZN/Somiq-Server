package com.ranjan.chat.data.repository

import com.ranjan.chat.domain.repository.ChatMediaStore
import com.ranjan.core.exception.PayloadTooLargeException
import com.ranjan.core.exception.ResourceNotFoundException
import com.ranjan.core.exception.ValidationException
import com.ranjan.core.storage.MediaFetchResult
import com.ranjan.core.storage.MediaPaths
import com.ranjan.core.storage.MediaStorageService
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.InputStream

class StorageBackedChatMediaStore(
    private val mediaStorageService: MediaStorageService
) : ChatMediaStore {

    companion object {
        const val PRIVATE_CHAT_PREFIX = "private-chat"
        const val ENCRYPTED_EXTENSION = "enc"
    }

    private class CountingLimitedInputStream(
        delegate: InputStream,
        private val maxBytes: Long
    ) : FilterInputStream(delegate) {
        var totalBytes: Long = 0L
            private set

        override fun read(): Int {
            val value = super.read()
            if (value != -1) {
                incrementAndCheck(1)
            }
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val read = super.read(b, off, len)
            if (read > 0) {
                incrementAndCheck(read.toLong())
            }
            return read
        }

        private fun incrementAndCheck(delta: Long) {
            totalBytes += delta
            if (totalBytes > maxBytes) {
                throw PayloadTooLargeException("Encrypted media exceeds maximum allowed size of 100 MB")
            }
        }
    }

    override suspend fun saveEncryptedBlob(
        conversationId: String,
        inputStream: InputStream,
        maxBytes: Long
    ): Result<Pair<String, Long>> = runSafely {
        val countingStream = CountingLimitedInputStream(inputStream, maxBytes)
        val subDir = "$PRIVATE_CHAT_PREFIX/${sanitizeSegment(conversationId)}"
        val fileName = mediaStorageService.saveStream(countingStream, ENCRYPTED_EXTENSION, subDir)
        fileName to countingStream.totalBytes
    }

    override suspend fun fetchEncryptedBlob(
        conversationId: String,
        mediaId: String
    ): Result<MediaFetchResult> = runSafely {
        val cleanConvId = sanitizeSegment(conversationId)
        val cleanMediaId = sanitizeSegment(mediaId)
        val objectKey = MediaPaths.objectKey("$PRIVATE_CHAT_PREFIX/$cleanConvId", cleanMediaId)
        try {
            mediaStorageService.fetchObject(objectKey)
        } catch (_: FileNotFoundException) {
            throw ResourceNotFoundException("Encrypted media not found")
        }
    }

    private fun sanitizeSegment(segment: String): String {
        val trimmed = segment.trim()
        if (trimmed.isEmpty() || trimmed == "." || trimmed == ".." || trimmed.contains('/') || trimmed.contains('\\')) {
            throw ValidationException("Invalid media identifier")
        }
        return trimmed
    }
}
