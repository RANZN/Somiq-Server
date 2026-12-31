package com.ranjan.chat.domain.usecase

import com.ranjan.chat.domain.model.ChatEncryptionDefaults
import com.ranjan.chat.domain.model.EncryptedKeyEnvelope
import com.ranjan.chat.domain.model.Message
import com.ranjan.chat.domain.model.MessageType
import com.ranjan.chat.domain.repository.ConversationRepository
import com.ranjan.chat.domain.repository.MessageRepository
import com.ranjan.chat.domain.repository.SaveMessageParams
import com.ranjan.chat.domain.service.ChatEventPublisher
import com.ranjan.core.exception.ValidationException
import java.util.UUID

class SendMessageUseCase(
    private val conversationRepository: ConversationRepository,
    private val messageRepository: MessageRepository,
    private val eventPublisher: ChatEventPublisher
) {
    companion object {
        const val MAX_VIDEO_BYTES = 100L * 1024 * 1024 // 100 MB
    }

    suspend fun execute(
        conversationId: String,
        senderId: String,
        content: String,
        type: MessageType,
        replyToMessageId: String? = null,
        clientMessageId: String? = null,
        mediaUrl: String? = null,
        thumbnailUrl: String? = null,
        mimeType: String? = null,
        fileSizeBytes: Long? = null,
        durationMs: Long? = null,
        isEncrypted: Boolean = false,
        encryptionAlgorithm: String? = null,
        senderDeviceId: String? = null,
        senderPublicKey: String? = null,
        ciphertext: String? = null,
        nonce: String? = null,
        recipientKeys: List<EncryptedKeyEnvelope> = emptyList(),
        mediaNonce: String? = null,
        mediaSha256: String? = null
    ): Result<Message> = runUseCase {
        val trimmedContent = content.trim()
        val normalizedMediaUrl = mediaUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: trimmedContent.takeIf {
                !isEncrypted && type != MessageType.TEXT &&
                    (it.startsWith("/uploads/") || it.startsWith("/v1/conversations/") || it.startsWith("http://") || it.startsWith("https://"))
            }

        if (isEncrypted) {
            if (ciphertext.isNullOrBlank()) {
                throw ValidationException("Encrypted message requires ciphertext")
            }
            if (nonce.isNullOrBlank()) {
                throw ValidationException("Encrypted message requires nonce")
            }
            if (recipientKeys.isEmpty() && senderPublicKey.isNullOrBlank()) {
                throw ValidationException("Encrypted message requires recipientKeys or senderPublicKey")
            }
        } else {
            if (type == MessageType.TEXT && trimmedContent.isEmpty()) {
                throw ValidationException("Message content cannot be blank")
            }
            if (type != MessageType.TEXT && trimmedContent.isEmpty() && normalizedMediaUrl == null) {
                throw ValidationException("Media URL or content is required for ${type.name.lowercase()} messages")
            }
        }

        if (fileSizeBytes != null && fileSizeBytes <= 0L) {
            throw ValidationException("File size must be positive")
        }
        if (type == MessageType.VIDEO && fileSizeBytes != null && fileSizeBytes > MAX_VIDEO_BYTES) {
            throw ValidationException("Video must not exceed 100 MB")
        }
        if (durationMs != null && durationMs < 0L) {
            throw ValidationException("Duration cannot be negative")
        }

        val normalizedReplyId = replyToMessageId?.trim()?.takeIf { it.isNotEmpty() }
        val conversation = conversationRepository.requireParticipantConversation(conversationId, senderId)
        val messageId = UUID.randomUUID().toString()
        val message = messageRepository.saveMessage(
            SaveMessageParams(
                id = messageId,
                conversationId = conversationId,
                senderId = senderId,
                content = if (isEncrypted) "" else trimmedContent,
                type = type,
                replyToMessageId = normalizedReplyId,
                mediaUrl = normalizedMediaUrl,
                thumbnailUrl = thumbnailUrl?.trim()?.takeIf { it.isNotEmpty() },
                mimeType = mimeType?.trim()?.takeIf { it.isNotEmpty() },
                fileSizeBytes = fileSizeBytes,
                durationMs = durationMs,
                isEncrypted = isEncrypted,
                encryptionAlgorithm = if (isEncrypted) {
                    encryptionAlgorithm?.trim()?.takeIf { it.isNotEmpty() }
                        ?: ChatEncryptionDefaults.ALGORITHM_X25519_AES_GCM
                } else {
                    null
                },
                senderDeviceId = senderDeviceId?.trim()?.takeIf { it.isNotEmpty() },
                senderPublicKey = senderPublicKey?.trim()?.takeIf { it.isNotEmpty() },
                ciphertext = ciphertext?.trim()?.takeIf { it.isNotEmpty() },
                nonce = nonce?.trim()?.takeIf { it.isNotEmpty() },
                recipientKeys = if (isEncrypted) recipientKeys else emptyList(),
                mediaNonce = mediaNonce?.trim()?.takeIf { it.isNotEmpty() },
                mediaSha256 = mediaSha256?.trim()?.takeIf { it.isNotEmpty() }
            )
        ).getOrThrow()

        eventPublisher.publishNewMessage(message, conversation.participantIds, clientMessageId)
        message
    }
}
