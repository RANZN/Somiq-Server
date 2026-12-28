package com.ranjan.chat.domain.repository

import com.ranjan.core.storage.MediaFetchResult
import java.io.InputStream

interface ChatMediaStore {
    suspend fun saveEncryptedBlob(
        conversationId: String,
        inputStream: InputStream,
        maxBytes: Long
    ): Result<Pair<String, Long>>

    suspend fun fetchEncryptedBlob(
        conversationId: String,
        mediaId: String
    ): Result<MediaFetchResult>
}
