package com.ranjan.chat.domain.usecase

import com.ranjan.chat.domain.model.Conversation
import com.ranjan.chat.domain.repository.ConversationRepository

class GetConversationUseCase(
    private val conversationRepository: ConversationRepository
) {
    suspend fun execute(conversationId: String, requesterId: String): Result<Conversation> = runUseCase {
        conversationRepository.requireParticipantConversation(conversationId, requesterId)
    }
}
