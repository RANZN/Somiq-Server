package com.ranjan.chat.domain.usecase

import com.ranjan.chat.domain.repository.ConversationRepository
import com.ranjan.chat.domain.repository.MessageRepository
import com.ranjan.chat.domain.service.ChatEventPublisher
import com.ranjan.core.exception.ValidationException

class MarkAsReadUseCase(
    private val conversationRepository: ConversationRepository,
    private val messageRepository: MessageRepository,
    private val eventPublisher: ChatEventPublisher
) {
    suspend fun execute(
        conversationId: String,
        userId: String,
        messageId: String
    ): Result<Unit> = runUseCase {
        if (messageId.isBlank()) {
            throw ValidationException("Message id is required")
        }

        val conversation = conversationRepository.requireParticipantConversation(conversationId, userId)
        messageRepository.markAsRead(conversationId, userId, messageId).getOrThrow()
        eventPublisher.publishReadReceipt(conversationId, userId, messageId, conversation.participantIds)
    }
}
