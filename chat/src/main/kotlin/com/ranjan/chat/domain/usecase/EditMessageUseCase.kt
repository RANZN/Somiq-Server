package com.ranjan.chat.domain.usecase

import com.ranjan.chat.domain.model.ChatEncryptionDefaults
import com.ranjan.chat.domain.model.EncryptedKeyEnvelope
import com.ranjan.chat.domain.model.Message
import com.ranjan.chat.domain.repository.ConversationRepository
import com.ranjan.chat.domain.repository.EditMessageParams
import com.ranjan.chat.domain.repository.MessageRepository
import com.ranjan.chat.domain.service.ChatEventPublisher
import com.ranjan.core.exception.ValidationException

class EditMessageUseCase(
    private val conversationRepository: ConversationRepository,
    private val messageRepository: MessageRepository,
    private val eventPublisher: ChatEventPublisher
) {
    suspend fun execute(
        conversationId: String,
        messageId: String,
        userId: String,
        content: String,
        isEncrypted: Boolean = false,
        encryptionAlgorithm: String? = null,
        senderDeviceId: String? = null,
        senderPublicKey: String? = null,
        ciphertext: String? = null,
        nonce: String? = null,
        recipientKeys: List<EncryptedKeyEnvelope> = emptyList()
    ): Result<Message> = runUseCase {
        if (messageId.isBlank()) {
            throw ValidationException("Message id is required")
        }

        val trimmedContent = content.trim()
        if (isEncrypted) {
            if (ciphertext.isNullOrBlank()) {
                throw ValidationException("Encrypted message edit requires ciphertext")
            }
            if (nonce.isNullOrBlank()) {
                throw ValidationException("Encrypted message edit requires nonce")
            }
            if (recipientKeys.isEmpty() && senderPublicKey.isNullOrBlank()) {
                throw ValidationException("Encrypted message edit requires recipientKeys or senderPublicKey")
            }
        } else if (trimmedContent.isEmpty()) {
            throw ValidationException("Message content cannot be blank")
        }

        val conversation = conversationRepository.requireParticipantConversation(conversationId, userId)
        val updated = messageRepository.editMessage(
            EditMessageParams(
                conversationId = conversationId,
                messageId = messageId,
                userId = userId,
                content = if (isEncrypted) "" else trimmedContent,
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
                recipientKeys = if (isEncrypted) recipientKeys else emptyList()
            )
        ).getOrThrow()

        eventPublisher.publishMessageEdited(updated, conversation.participantIds)
        updated
    }
}
