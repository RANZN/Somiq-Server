package com.ranjan.chat.domain.usecase

import com.ranjan.chat.domain.model.ChatMediaUploadResponse
import com.ranjan.chat.domain.repository.ChatMediaStore
import com.ranjan.chat.domain.repository.ConversationRepository
import com.ranjan.core.exception.ValidationException
import com.ranjan.core.storage.MediaFetchResult
import java.io.InputStream

class UploadEncryptedChatMediaUseCase(
    private val conversationRepository: ConversationRepository,
    private val chatMediaStore: ChatMediaStore
) {
    companion object {
        const val MAX_ENCRYPTED_MEDIA_BYTES = 100L * 1024 * 1024 // 100 MB
    }

    suspend fun execute(
        conversationId: String,
        uploaderId: String,
        inputStream: InputStream
    ): Result<ChatMediaUploadResponse> = runUseCase {
        conversationRepository.requireParticipantConversation(conversationId, uploaderId)
        val (mediaId, sizeBytes) = chatMediaStore
            .saveEncryptedBlob(conversationId, inputStream, MAX_ENCRYPTED_MEDIA_BYTES)
            .getOrThrow()
        ChatMediaUploadResponse(
            mediaId = mediaId,
            mediaUrl = "/v1/conversations/$conversationId/media/$mediaId",
            sizeBytes = sizeBytes
        )
    }
}

class DownloadEncryptedChatMediaUseCase(
    private val conversationRepository: ConversationRepository,
    private val chatMediaStore: ChatMediaStore
) {
    suspend fun execute(
        conversationId: String,
        requesterId: String,
        mediaId: String
    ): Result<MediaFetchResult> = runUseCase {
        if (mediaId.isBlank()) {
            throw ValidationException("Media id is required")
        }
        conversationRepository.requireParticipantConversation(conversationId, requesterId)
        chatMediaStore.fetchEncryptedBlob(conversationId, mediaId).getOrThrow()
    }
}
