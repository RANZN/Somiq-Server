package com.ranjan.chat.domain.usecase

import com.ranjan.chat.domain.repository.ConversationRepository
import com.ranjan.chat.domain.service.ChatEventPublisher

class SendTypingUseCase(
    private val conversationRepository: ConversationRepository,
    private val eventPublisher: ChatEventPublisher
) {
    suspend fun execute(
        conversationId: String,
        userId: String,
        isTyping: Boolean
    ): Result<Unit> = runUseCase {
        val conversation = conversationRepository.requireParticipantConversation(conversationId, userId)
        eventPublisher.publishTyping(conversationId, userId, isTyping, conversation.participantIds)
    }
}
